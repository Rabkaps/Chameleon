package com.hambalapps.chameleon.vpn.privilege

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.hambalapps.chameleon.data.SettingsManager
import com.hambalapps.chameleon.vpn.getNodeConnectionInfo
import com.hambalapps.chameleon.vpn.CensorshipDiagnosticResult
import com.hambalapps.chameleon.vpn.CensorshipDiagnostics
import com.hambalapps.chameleon.vpn.VpnServiceWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticSeverity {
    OK,
    WARN,
    ERROR,
    REQUIRES_SHEVERY
}

enum class RemediationAction {
    NONE,
    CLEAR_STALE_PROXY,
    RESTORE_PRIVATE_DNS,
    ENABLE_PRIVATE_DNS_MITIGATION,
    CONNECT_SHEVERY
}

data class DiagnosticCheck(
    val id: String,
    val title: String,
    val summary: String,
    val severity: DiagnosticSeverity,
    val rawOutput: String = "",
    val remediation: RemediationAction = RemediationAction.NONE
)

data class DeepDiagnosticReport(
    val timestampMs: Long,
    val sheveryStatus: SheveryStatus,
    val checks: List<DiagnosticCheck>
) {
    fun toPlainTextReport(redactIps: Boolean = false): String {
        val sb = StringBuilder()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        sb.appendLine("Chameleon Network Diagnostics")
        sb.appendLine("Generated: ${fmt.format(Date(timestampMs))}")
        val sheveryLabel = when (val st = sheveryStatus) {
            is SheveryStatus.Ready -> if (st.uid == 0) "Ready (Root UID 0)" else "Ready (ADB UID ${st.uid})"
            SheveryStatus.PermissionRequired -> "Permission Required"
            SheveryStatus.MissingShellCapability -> "Missing CAP_SHELL_EXEC"
            SheveryStatus.Disconnected -> "Disconnected"
            SheveryStatus.NotInstalled -> "Not Installed"
        }
        sb.appendLine("Shevery: $sheveryLabel")
        sb.appendLine()
        for (check in checks) {
            sb.appendLine("[${check.severity}] ${check.title}")
            sb.appendLine("  ${check.summary}")
            if (check.rawOutput.isNotBlank()) {
                val raw = if (redactIps) redactIpAddresses(check.rawOutput) else check.rawOutput
                sb.appendLine("  ---")
                raw.lines().take(40).forEach { line ->
                    sb.appendLine("  $line")
                }
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    private fun redactIpAddresses(text: String): String {
        return text.replace(Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b"""), "<ip>")
    }
}

object DeepNetworkDiagnosticsParsers {

    fun parseInterfacesCheck(
        ipBriefAddr: String,
        ipLink: String,
        configuredMtu: Int,
        ipVersion: String
    ): DiagnosticCheck {
        val raw = buildString {
            if (ipBriefAddr.isNotBlank()) appendLine(ipBriefAddr.trim())
            if (ipLink.isNotBlank()) {
                appendLine("---")
                appendLine(ipLink.trim())
            }
        }.trim()

        val tunNames = mutableListOf<String>()
        var hasPhysicalIpv6 = false

        for (line in ipBriefAddr.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("""\s+"""))
            val iface = parts.getOrNull(0)?.substringBefore("@") ?: continue
            val state = parts.getOrNull(1) ?: ""
            if (iface.startsWith("tun")) {
                tunNames.add(iface)
            } else if (iface != "lo" && state.equals("UP", ignoreCase = true)) {
                val rest = parts.drop(2).joinToString(" ")
                val hasGlobalV6 = Regex("""\b[23][0-9a-fA-F]{0,3}:""").containsMatchIn(rest)
                if (hasGlobalV6) hasPhysicalIpv6 = true
            }
        }

        // Parse MTU from `ip link` lines like: `3: wlan0: <...> mtu 1500 qdisc ...`
        val mtuMap = mutableMapOf<String, Int>()
        val mtuRegex = Regex("""^\d+:\s+([^:@\s]+)[^:]*:.*\bmtu\s+(\d+)""")
        for (line in ipLink.lines()) {
            val match = mtuRegex.find(line.trim()) ?: continue
            val iface = match.groupValues[1]
            val mtu = match.groupValues[2].toIntOrNull() ?: continue
            mtuMap[iface] = mtu
        }

        val issues = mutableListOf<String>()
        var severity = DiagnosticSeverity.OK

        if (tunNames.size > 1) {
            issues.add("Multiple TUN interfaces active (${tunNames.joinToString(", ")})")
            severity = DiagnosticSeverity.WARN
        }

        if (ipVersion == "ipv4_only" && hasPhysicalIpv6) {
            issues.add("Global IPv6 address present on physical interface while IP version is IPv4-only")
            if (severity == DiagnosticSeverity.OK) severity = DiagnosticSeverity.WARN
        }

        val physicalMtu = mtuMap.entries
            .firstOrNull { (k, _) -> k != "lo" && !k.startsWith("tun") && (k.startsWith("rmnet") || k.startsWith("wlan") || k.startsWith("eth")) }
        if (physicalMtu != null && configuredMtu > physicalMtu.value) {
            issues.add("Configured VPN MTU ($configuredMtu) exceeds ${physicalMtu.key} MTU (${physicalMtu.value})")
            if (severity == DiagnosticSeverity.OK) severity = DiagnosticSeverity.WARN
        }

        val summary = if (issues.isEmpty()) {
            val tunPart = if (tunNames.isNotEmpty()) "TUN: ${tunNames.joinToString(", ")}" else "No TUN active"
            val mtuPart = physicalMtu?.let { " • ${it.key} MTU ${it.value}" } ?: ""
            "Interfaces look healthy ($tunPart$mtuPart)"
        } else {
            issues.joinToString("; ")
        }

        return DiagnosticCheck(
            id = "interfaces",
            title = "Active Interfaces & MTU",
            summary = summary,
            severity = severity,
            rawOutput = raw
        )
    }

    fun parseRouteCheck(
        route1111: String,
        route8888: String,
        ipRules: String,
        isConnected: Boolean,
        globalProxyMode: Boolean
    ): DiagnosticCheck {
        val raw = buildString {
            appendLine("$ ip route get 1.1.1.1")
            appendLine(route1111.trim())
            appendLine("$ ip route get 8.8.8.8")
            appendLine(route8888.trim())
            if (ipRules.isNotBlank()) {
                appendLine("$ ip rule show")
                appendLine(ipRules.trim())
            }
        }.trim()

        val devMatch = Regex("""\bdev\s+(\S+)""").find(route1111)
        val egressDev = devMatch?.groupValues?.get(1) ?: "unknown"
        val hasVpnRule = ipRules.contains("uidrange", ignoreCase = true) ||
            ipRules.contains("fwmark", ignoreCase = true) ||
            ipRules.contains("tun", ignoreCase = true)

        val (severity, summary) = when {
            isConnected && !globalProxyMode && egressDev.startsWith("tun") ->
                DiagnosticSeverity.OK to "Traffic to 1.1.1.1 routes via $egressDev"
            isConnected && !globalProxyMode && !hasVpnRule && egressDev != "unknown" ->
                DiagnosticSeverity.WARN to "Connected, but 1.1.1.1 egresses via $egressDev instead of tun*"
            isConnected && globalProxyMode ->
                DiagnosticSeverity.OK to "Global Proxy Mode active; base route egresses via $egressDev"
            egressDev != "unknown" ->
                DiagnosticSeverity.OK to "Default route egresses via $egressDev"
            else ->
                DiagnosticSeverity.WARN to "Could not determine egress interface"
        }

        return DiagnosticCheck(
            id = "routing",
            title = "Routing & Policy Table",
            summary = summary,
            severity = severity,
            rawOutput = raw
        )
    }

    fun parseSocketsCheck(
        ssOutput: String,
        proxyPort: Int,
        commandServerPort: Int = 3000,
        expectListening: Boolean
    ): DiagnosticCheck {
        val proxyListening = Regex(""":$proxyPort\b""").containsMatchIn(ssOutput)
        val cmdListening = Regex(""":$commandServerPort\b""").containsMatchIn(ssOutput)

        val (severity, summary) = when {
            expectListening && proxyListening ->
                DiagnosticSeverity.OK to "Proxy port $proxyPort is listening" +
                    if (cmdListening) " (control port $commandServerPort active)" else ""
            expectListening && !proxyListening ->
                DiagnosticSeverity.ERROR to "Expected proxy port $proxyPort to be listening, but no socket found"
            !expectListening && proxyListening ->
                DiagnosticSeverity.WARN to "Port $proxyPort is already in use by another process"
            else ->
                DiagnosticSeverity.OK to "Port $proxyPort is free"
        }

        return DiagnosticCheck(
            id = "sockets",
            title = "Local Proxy & Control Ports",
            summary = summary,
            severity = severity,
            rawOutput = ssOutput.trim()
        )
    }

    fun parseDnsResolverCheck(
        cmDnsServers: List<String>,
        cmValidated: Boolean,
        dumpsysOutput: String?,
        truncated: Boolean
    ): DiagnosticCheck {
        val raw = buildString {
            appendLine("ConnectivityManager DNS: ${if (cmDnsServers.isEmpty()) "none" else cmDnsServers.joinToString(", ")}")
            appendLine("Network validated: $cmValidated")
            if (!dumpsysOutput.isNullOrBlank()) {
                appendLine("---")
                appendLine(dumpsysOutput.trim().take(6000))
                if (truncated) appendLine("[output truncated due to size cap]")
            }
        }.trim()

        val summary = when {
            cmDnsServers.isEmpty() -> "No active system DNS servers detected"
            !cmValidated -> "DNS active (${cmDnsServers.take(3).joinToString(", ")}) • network not validated"
            else -> "DNS active (${cmDnsServers.take(3).joinToString(", ")}) • validated"
        }

        val severity = when {
            cmDnsServers.isEmpty() -> DiagnosticSeverity.WARN
            !cmValidated -> DiagnosticSeverity.WARN
            else -> DiagnosticSeverity.OK
        }

        return DiagnosticCheck(
            id = "dns_resolver",
            title = "System DNS & Validation",
            summary = summary,
            severity = severity,
            rawOutput = raw
        )
    }
}

object DeepNetworkDiagnostics {

    private const val DUMPSYS_TRUNCATION_THRESHOLD = 240_000

    suspend fun run(context: Context): DeepDiagnosticReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val sheveryStatus = SheveryBridge.refreshStatus(appCtx)
        val hasShevery = sheveryStatus is SheveryStatus.Ready

        val settings = SettingsManager(appCtx).settings.first()
        val vpnState = VpnServiceWrapper.vpnState.value
        val isConnected = vpnState == "CONNECTED"
        val proxyPort = settings.shareVpnPort.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 10808
        val expectProxyListening = isConnected && (settings.globalProxyMode || settings.shareVpnLan)

        val checks = mutableListOf<DiagnosticCheck>()

        // 1. System Proxy & Private DNS Audit (unprivileged via ContentResolver)
        checks.add(runProxyAndPrivateDnsAudit(appCtx, isConnected, settings.autoPrivateDnsMitigation))

        // 2. Active Interfaces & MTU (privileged)
        if (hasShevery) {
            val addrRes = SheveryBridge.exec(arrayOf("ip", "-brief", "addr"))
            val linkRes = SheveryBridge.exec(arrayOf("ip", "link"))
            checks.add(
                DeepNetworkDiagnosticsParsers.parseInterfacesCheck(
                    ipBriefAddr = addrRes.stdout,
                    ipLink = linkRes.stdout,
                    configuredMtu = settings.vpnMtu,
                    ipVersion = settings.ipVersion
                )
            )
        } else {
            checks.add(
                DiagnosticCheck(
                    id = "interfaces",
                    title = "Active Interfaces & MTU",
                    summary = "Requires Shevery (ADB) to inspect OS interfaces and MTU",
                    severity = DiagnosticSeverity.REQUIRES_SHEVERY,
                    remediation = RemediationAction.CONNECT_SHEVERY
                )
            )
        }

        // 3. Routing & Policy Table (privileged)
        if (hasShevery) {
            val r1 = SheveryBridge.exec(arrayOf("ip", "route", "get", "1.1.1.1"))
            val r2 = SheveryBridge.exec(arrayOf("ip", "route", "get", "8.8.8.8"))
            val rules = SheveryBridge.exec(arrayOf("ip", "rule", "show"))
            checks.add(
                DeepNetworkDiagnosticsParsers.parseRouteCheck(
                    route1111 = r1.stdout.ifBlank { r1.stderr },
                    route8888 = r2.stdout.ifBlank { r2.stderr },
                    ipRules = rules.stdout,
                    isConnected = isConnected,
                    globalProxyMode = settings.globalProxyMode
                )
            )
        } else {
            checks.add(
                DiagnosticCheck(
                    id = "routing",
                    title = "Routing & Policy Table",
                    summary = "Requires Shevery (ADB) to inspect ip route and policy rules",
                    severity = DiagnosticSeverity.REQUIRES_SHEVERY,
                    remediation = RemediationAction.CONNECT_SHEVERY
                )
            )
        }

        // 4. System DNS & Validation State (ConnectivityManager + optional dumpsys)
        checks.add(runDnsResolverCheck(appCtx, hasShevery))

        // 5. Local Port & Socket Check (ss -tln with local TCP probe fallback)
        if (hasShevery) {
            val ssRes = SheveryBridge.exec(arrayOf("ss", "-tln"))
            checks.add(
                DeepNetworkDiagnosticsParsers.parseSocketsCheck(
                    ssOutput = ssRes.stdout.ifBlank { ssRes.stderr },
                    proxyPort = proxyPort,
                    expectListening = expectProxyListening
                )
            )
        } else {
            val listening = try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", proxyPort), 250) }
                true
            } catch (_: Exception) {
                false
            }
            val (sev, msg) = when {
                expectProxyListening && listening -> DiagnosticSeverity.OK to "Proxy port $proxyPort is listening"
                expectProxyListening && !listening -> DiagnosticSeverity.ERROR to "Proxy port $proxyPort is not listening"
                !expectProxyListening && listening -> DiagnosticSeverity.WARN to "Port $proxyPort is in use"
                else -> DiagnosticSeverity.OK to "Port $proxyPort is free (connect Shevery for full ss -tln view)"
            }
            checks.add(
                DiagnosticCheck(
                    id = "sockets",
                    title = "Local Proxy & Control Ports",
                    summary = msg,
                    severity = sev
                )
            )
        }

        // 6. Active Server Censorship Probe
        checks.add(runActiveServerProbe(appCtx, settings.activeProfile, settings.proxyChains, hasShevery))

        DeepDiagnosticReport(
            timestampMs = System.currentTimeMillis(),
            sheveryStatus = sheveryStatus,
            checks = checks
        )
    }

    private fun runProxyAndPrivateDnsAudit(
        context: Context,
        isConnected: Boolean,
        autoPrivateDnsMitigation: Boolean
    ): DiagnosticCheck {
        val activeProxy = GlobalProxyController.getActiveSystemProxy(context)
        val staleProxyFlag = GlobalProxyController.hasStaleManagedState(context)
        val pdns = PrivateDnsController.readCurrentState(context)
        val stalePdnsFlag = PrivateDnsController.hasStaleManagedState(context)

        val raw = buildString {
            appendLine("http_proxy: ${activeProxy ?: "(unset)"}")
            appendLine("gproxy_managed_active: $staleProxyFlag")
            appendLine("private_dns_mode: ${pdns.mode ?: "(unset)"}")
            appendLine("private_dns_specifier: ${pdns.specifier ?: "(unset)"}")
            appendLine("pdns_managed_active: $stalePdnsFlag")
        }.trim()

        return when {
            !isConnected && (staleProxyFlag || (activeProxy != null && activeProxy.startsWith("127.0.0.1:"))) ->
                DiagnosticCheck(
                    id = "proxy_pdns_audit",
                    title = "System Proxy & Private DNS",
                    summary = "Stale system HTTP proxy (${activeProxy ?: "flagged"}) detected while disconnected",
                    severity = DiagnosticSeverity.ERROR,
                    rawOutput = raw,
                    remediation = RemediationAction.CLEAR_STALE_PROXY
                )

            !isConnected && stalePdnsFlag ->
                DiagnosticCheck(
                    id = "proxy_pdns_audit",
                    title = "System Proxy & Private DNS",
                    summary = "Private DNS was temporarily disabled by Chameleon and not yet restored",
                    severity = DiagnosticSeverity.WARN,
                    rawOutput = raw,
                    remediation = RemediationAction.RESTORE_PRIVATE_DNS
                )

            pdns.mode == "hostname" && !autoPrivateDnsMitigation ->
                DiagnosticCheck(
                    id = "proxy_pdns_audit",
                    title = "System Proxy & Private DNS",
                    summary = "Strict Private DNS (${pdns.specifier ?: "hostname"}) conflicts with port-853 blocking",
                    severity = DiagnosticSeverity.WARN,
                    rawOutput = raw,
                    remediation = RemediationAction.ENABLE_PRIVATE_DNS_MITIGATION
                )

            else ->
                DiagnosticCheck(
                    id = "proxy_pdns_audit",
                    title = "System Proxy & Private DNS",
                    summary = "Proxy: ${activeProxy ?: "off"} • Private DNS: ${pdns.mode ?: "auto"}",
                    severity = DiagnosticSeverity.OK,
                    rawOutput = raw
                )
        }
    }

    private suspend fun runDnsResolverCheck(
        context: Context,
        hasShevery: Boolean
    ): DiagnosticCheck {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val dnsList = mutableListOf<String>()
        var validated = false

        try {
            if (cm != null) {
                for (network in cm.allNetworks) {
                    val caps = cm.getNetworkCapabilities(network) ?: continue
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        validated = true
                    }
                    val lp = cm.getLinkProperties(network)
                    lp?.dnsServers?.forEach { addr ->
                        addr.hostAddress?.substringBefore("%")?.takeIf { it.isNotBlank() }?.let {
                            if (!dnsList.contains(it)) dnsList.add(it)
                        }
                    }
                }
            }
        } catch (_: Throwable) {}

        var dumpsysOut: String? = null
        var truncated = false
        if (hasShevery) {
            val res = SheveryBridge.exec(arrayOf("dumpsys", "dnsresolver"))
            if (res.stdout.isNotBlank()) {
                dumpsysOut = res.stdout
                truncated = res.stdout.length >= DUMPSYS_TRUNCATION_THRESHOLD
            }
        }

        return DeepNetworkDiagnosticsParsers.parseDnsResolverCheck(
            cmDnsServers = dnsList,
            cmValidated = validated,
            dumpsysOutput = dumpsysOut,
            truncated = truncated
        )
    }

    private suspend fun runActiveServerProbe(
        context: Context,
        activeProfile: String,
        proxyChains: String,
        hasShevery: Boolean
    ): DiagnosticCheck {
        if (activeProfile.isBlank()) {
            return DiagnosticCheck(
                id = "server_probe",
                title = "Active Server Censorship Probe",
                summary = "No server selected",
                severity = DiagnosticSeverity.OK
            )
        }

        val nodeInfo = getNodeConnectionInfo(activeProfile, proxyChains)
            ?: return DiagnosticCheck(
                id = "server_probe",
                title = "Active Server Censorship Probe",
                summary = "Active profile does not expose a direct host/port to probe",
                severity = DiagnosticSeverity.OK
            )

        val result = CensorshipDiagnostics.diagnoseConnection(
            host = nodeInfo.host,
            port = nodeInfo.port,
            sni = nodeInfo.sni,
            context = context
        )

        var routeLine = ""
        if (hasShevery) {
            val routeRes = SheveryBridge.exec(arrayOf("ip", "route", "get", nodeInfo.host))
            if (routeRes.stdout.isNotBlank()) {
                routeLine = "\nRoute: ${routeRes.stdout.trim()}"
            }
        }

        val (severity, summary) = when (result.status) {
            CensorshipDiagnosticResult.OK ->
                DiagnosticSeverity.OK to "${nodeInfo.host}:${nodeInfo.port} reachable (${result.delayMs} ms)"
            CensorshipDiagnosticResult.DNS_POISONED ->
                DiagnosticSeverity.ERROR to "DNS poisoned: ${result.detailMessage}"
            CensorshipDiagnosticResult.DPI_SNI_BLOCKED ->
                DiagnosticSeverity.ERROR to "DPI / TLS SNI block: ${result.detailMessage}"
            CensorshipDiagnosticResult.IP_BLACKBOXED ->
                DiagnosticSeverity.ERROR to "IP blocked / timed out: ${result.detailMessage}"
            CensorshipDiagnosticResult.SERVER_DOWN ->
                DiagnosticSeverity.ERROR to "Server unreachable: ${result.detailMessage}"
            CensorshipDiagnosticResult.LOCAL_OFFLINE ->
                DiagnosticSeverity.WARN to "Local network offline"
            CensorshipDiagnosticResult.UNKNOWN_ERROR ->
                DiagnosticSeverity.WARN to result.detailMessage.ifBlank { "Probe failed" }
        }

        return DiagnosticCheck(
            id = "server_probe",
            title = "Active Server Censorship Probe",
            summary = summary,
            severity = severity,
            rawOutput = "Target: ${nodeInfo.host}:${nodeInfo.port} (SNI: ${nodeInfo.sni})\nStatus: ${result.status}\nDetail: ${result.detailMessage}$routeLine"
        )
    }
}
