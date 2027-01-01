package com.hambalapps.chameleon.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import com.hambalapps.chameleon.data.deserializeProxyChains
import com.hambalapps.chameleon.data.deserializeCamouflageSettings
import com.hambalapps.chameleon.data.ProxyChain
import com.hambalapps.chameleon.data.CamouflageConfig
import com.hambalapps.chameleon.data.DomainRoutingRule
import com.hambalapps.chameleon.data.deserializeDomainRoutingRules

data class InjectorSettings(
    val bypassIran: Boolean,
    val secureDns: String,
    val tunStack: String,
    val enableFragment: Boolean,
    val fragmentLength: String,
    val fragmentInterval: String,
    val enableMux: Boolean,
    val bypassLan: Boolean,
    val vpnMode: String = "standard",
    val warpPrivateKey: String = "",
    val warpPublicKey: String = "",
    val warpIpAddress: String = "",
    val warpClientId: String = "",
    val vpnModeTunnelGames: Boolean = false,
    val warpDetourMode: String = "proxy",
    val warpProtocol: String = "wireguard",
    val masquePrivateKey: String = "",
    val masquePublicKey: String = "",
    val masqueIpv4: String = "",
    val masqueIpv6: String = "",
    val masqueEndpoint: String = "162.159.198.2:443",
    val masqueVhttp: String = "auto",
    val masqueSni: String = "chatgpt.com",
    val warpPort: String = "2408",
    val warpPeerIp: String = "engage.cloudflareclient.com",
    val domainRoutingRules: String = "",
    val shareVpnLan: Boolean = false,
    val shareVpnPort: String = "10808",
    val proxyChains: String = "",
    val camouflageSettings: String = "",
    val globalCamouflageEnabled: Boolean = false,
    val globalCamouflagePreset: String = "cloudflare",
    val globalCamouflageSni: String = "speedtest.net",
    val globalCamouflageHost: String = "",
    val globalCamouflageCustomIps: String = "",
    val globalCamouflageTimeout: String = "600",
    val globalCamouflagePinnedIp: String = "",
    val rootMode: Boolean = false,
    val globalProxyMode: Boolean = false,
    val enableDebugLogging: Boolean = false,
    val vpnMtu: Int = 1500,
    val ipVersion: String = "ipv4_only",
    val blockQuic: Boolean = false
)

object ConfigInjector {

    @Volatile
    private var dohWorking = true

    private val gamingDomains = listOf(
        "pubgmobile.com", "pubg.com", "riotgames.com", "playvalorant.com", "leagueoflegends.com",
        "activision.com", "callofduty.com", "epicgames.com", "ea.com", "origin.com",
        "supercell.com", "clashofclans.com", "steampowered.com", "steamcommunity.com",
        "fortnite.com", "sony.com", "playstation.com", "playstation.net", "xbox.com", "xboxlive.com",
        "garena.com", "roblox.com", "blizzard.com", "battle.net", "ubisoft.com", "apexlegends.com",
        "levelinfinite.com", "steamstatic.com", "moonton.com", "mobilelegends.com"
    )

    val DOMAIN_PRESETS: Map<String, List<String>> = mapOf(
        "gemini" to listOf(
            "gemini.google.com", "aistudio.google.com", "generativelanguage.googleapis.com",
            "aistudiocdn.com", "ai.google.dev", "notebooklm.google.com",
            "antigravity.google.com", "aiplatform.googleapis.com", "deepmind.google"
        ),
        "openai" to listOf(
            "openai.com", "chatgpt.com", "oaistatic.com", "oaiusercontent.com", "sora.com"
        ),
        "claude" to listOf(
            "anthropic.com", "claude.ai", "claude.com"
        ),
        "google" to listOf(
            "google.com", "googleapis.com", "gstatic.com", "googleusercontent.com",
            "google.dev", "google.co", "ggpht.com", "ytimg.com", "youtube.com",
            "g.co", "recaptcha.net"
        ),
        "streaming" to listOf(
            "netflix.com", "netflix.net", "nflximg.net", "nflxvideo.net",
            "nflxso.net", "nflxext.com", "spotify.com", "scdn.co"
        )
    )

    fun resolveRuleDomains(rule: DomainRoutingRule): List<String> {
        return (rule.domainPresets.flatMap { DOMAIN_PRESETS[it].orEmpty() } + rule.customDomains)
            .map { it.trim().lowercase().removePrefix(".") }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private val aiBypassDomains = (
        DOMAIN_PRESETS["google"].orEmpty() +
        DOMAIN_PRESETS["openai"].orEmpty() +
        DOMAIN_PRESETS["claude"].orEmpty() +
        DOMAIN_PRESETS["streaming"].orEmpty() +
        DOMAIN_PRESETS["gemini"].orEmpty() +
        listOf("google", "doubleclick.net", "google-analytics.com", "googletagmanager.com")
    ).distinct()

    val WHITELISTED_FALLBACK_SNIS = listOf(
        "www.apple.com",
        "www.microsoft.com",
        "speedtest.net",
        "www.bing.com",
        "digikala.com",
        "soft98.ir"
    )

    fun isCloudflareDomain(host: String = "", sni: String = "", hostHeader: String = ""): Boolean {
        val targets = listOf(host, sni, hostHeader).filter { it.isNotEmpty() }.map { it.lowercase() }
        if (targets.isEmpty()) return false

        return targets.any { target ->
            target.contains(".workers.dev") || target.contains(".pages.dev") ||
            target.contains(".trycloudflare.com") || target.contains(".argotunnel.com") ||
            target.contains(".cloudflare.com") || target.contains(".cloudflareaccess.com") ||
            target.contains(".cloudflarestorage.com") || target.contains(".cloudflare-dns.com") ||
            target.contains(".cloudflareclient.com") || target.contains(".cf-ipfs.com") ||
            target.contains(".cf-dns.com") || target.contains(".cf-ns.com") ||
            target.contains(".cf-ns.net") || target.contains(".cf-ns.org") ||
            target.contains("novaproxy") || target.contains("bpb-worker") ||
            target.contains("cloudflared") || target.contains("cf-panel") ||
            target.contains("cf-edge")
        }
    }

    private fun tryParseJsonConfig(raw: String, settings: InjectorSettings): JSONObject? {
        try {
            var trimmed = raw.trim()
            if (trimmed.contains("[Interface]") && trimmed.contains("[Peer]")) {
                return null
            }
            if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                val decoded = tryBase64Decode(trimmed)
                if (decoded != null && (decoded.trim().startsWith("{") || decoded.trim().startsWith("["))) {
                    trimmed = decoded.trim()
                }
            }

            if (trimmed.startsWith("{")) {
                val json = JSONObject(trimmed)
                if (json.has("outbounds")) {
                    val outbounds = json.getJSONArray("outbounds")
                    var hasProxyTag = false
                    val proxyTags = mutableListOf<String>()

                    for (i in 0 until outbounds.length()) {
                        val out = outbounds.optJSONObject(i) ?: continue
                        if (!out.has("type") && out.has("protocol")) {
                            out.put("type", out.optString("protocol"))
                        }
                        val tag = out.optString("tag")
                        val type = out.optString("type").lowercase()
                        if (tag == "proxy") {
                            hasProxyTag = true
                        }
                        if (type.isNotEmpty() && type != "direct" && type != "block" && type != "dns") {
                            if (tag.isNotEmpty()) {
                                proxyTags.add(tag)
                            }
                        }
                    }

                    if (!hasProxyTag) {
                        if (proxyTags.isNotEmpty()) {
                            val selector = JSONObject().apply {
                                put("type", "selector")
                                put("tag", "proxy")
                                put("outbounds", JSONArray(proxyTags))
                            }
                            val newOutbounds = JSONArray()
                            newOutbounds.put(selector)
                            for (i in 0 until outbounds.length()) {
                                newOutbounds.put(outbounds.get(i))
                            }
                            json.put("outbounds", newOutbounds)
                        } else if (outbounds.length() > 0) {
                            val first = outbounds.optJSONObject(0)
                            if (first != null) {
                                first.put("tag", "proxy")
                            }
                        }
                    }
                    return json
                } else if (json.has("type") || json.has("server") || json.has("protocol")) {
                    val proxyOutbound = JSONObject(json.toString())
                    if (!proxyOutbound.has("type") && proxyOutbound.has("protocol")) {
                        proxyOutbound.put("type", proxyOutbound.optString("protocol"))
                    }
                    val nodeTag = proxyOutbound.optString("tag").ifEmpty { "proxy" }
                    proxyOutbound.put("tag", nodeTag)
                    val skeleton = buildDefaultSkeleton(settings)
                    val outbounds = JSONArray()
                    outbounds.put(proxyOutbound)
                    skeleton.put("outbounds", outbounds)
                    return skeleton
                } else if (json.has("outbound")) {
                    val out = json.getJSONObject("outbound")
                    val proxyOutbound = JSONObject(out.toString())
                    if (!proxyOutbound.has("type") && proxyOutbound.has("protocol")) {
                        proxyOutbound.put("type", proxyOutbound.optString("protocol"))
                    }
                    proxyOutbound.put("tag", "proxy")
                    val skeleton = buildDefaultSkeleton(settings)
                    val outbounds = JSONArray()
                    outbounds.put(proxyOutbound)
                    skeleton.put("outbounds", outbounds)
                    return skeleton
                } else if (json.has("endpoints")) {
                    val endpoints = json.getJSONArray("endpoints")
                    val skeleton = buildDefaultSkeleton(settings)
                    val epTags = mutableListOf<String>()
                    for (i in 0 until endpoints.length()) {
                        val ep = endpoints.optJSONObject(i) ?: continue
                        val tag = ep.optString("tag")
                        if (tag.isNotEmpty()) epTags.add(tag)
                    }
                    if (epTags.isNotEmpty()) {
                        val selector = JSONObject().apply {
                            put("type", "selector")
                            put("tag", "proxy")
                            put("outbounds", JSONArray(epTags))
                        }
                        val outbounds = JSONArray().apply { put(selector) }
                        skeleton.put("outbounds", outbounds)
                    }
                    skeleton.put("endpoints", endpoints)
                    return skeleton
                } else {
                    return json
                }
            } else if (trimmed.startsWith("[")) {
                val array = JSONArray(trimmed)
                val skeleton = buildDefaultSkeleton(settings)
                skeleton.put("outbounds", array)
                return skeleton
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun injectConfig(context: Context, rawProfile: String, settings: InjectorSettings): String {
        dohWorking = true
        try {
            var profileText = rawProfile.trim()
            val isKnownScheme = profileText.startsWith("{") ||
                profileText.startsWith("[") ||
                profileText.startsWith("chain://") ||
                profileText.startsWith("vless://") ||
                profileText.startsWith("trojan://") ||
                profileText.startsWith("ss://") ||
                profileText.startsWith("socks5://") ||
                profileText.startsWith("socks://") ||
                profileText.startsWith("http://") ||
                profileText.startsWith("https://") ||
                profileText.startsWith("vmess://") ||
                profileText.startsWith("hysteria2://") ||
                profileText.startsWith("hy2://") ||
                profileText.startsWith("tuic://") ||
                profileText.startsWith("wireguard://") ||
                profileText.startsWith("awg://") ||
                profileText.startsWith("amneziawg://") ||
                profileText.startsWith("openvpn://") ||
                profileText.startsWith("ovpn://") ||
                profileText.startsWith("client") ||
                profileText.contains("dev tun") ||
                (profileText.contains("[Interface]") && profileText.contains("[Peer]"))

            if (!isKnownScheme) {
                val decoded = tryBase64Decode(profileText)
                if (decoded != null && decoded.trim().isNotEmpty()) {
                    val candidate = decoded.trim()
                    if (candidate.startsWith("{") || candidate.startsWith("[") || candidate.contains("://") || (candidate.contains("[Interface]") && candidate.contains("[Peer]"))) {
                        profileText = candidate
                    }
                }
            }

            val jsonParsed = tryParseJsonConfig(profileText, settings)
            val configJson = if (jsonParsed != null) {
                jsonParsed
            } else if (profileText.startsWith("chain://")) {
                val chainId = profileText.substringAfter("chain://").substringBefore("#")
                val chains = deserializeProxyChains(settings.proxyChains)
                val chainItem = chains.find { it.id == chainId }
                if (chainItem != null) {
                    buildConfigFromChain(chainItem, settings)
                } else {
                    buildDefaultSkeleton(settings)
                }
            } else if (profileText.startsWith("vless://") ||
                profileText.startsWith("trojan://") ||
                profileText.startsWith("ss://") ||
                profileText.startsWith("socks5://") ||
                profileText.startsWith("socks://") ||
                profileText.startsWith("http://") ||
                profileText.startsWith("https://") ||
                profileText.startsWith("vmess://") ||
                profileText.startsWith("hysteria2://") ||
                profileText.startsWith("hy2://") ||
                profileText.startsWith("tuic://") ||
                profileText.startsWith("wireguard://") ||
                profileText.startsWith("awg://") ||
                profileText.startsWith("amneziawg://") ||
                profileText.startsWith("openvpn://") ||
                profileText.startsWith("ovpn://") ||
                profileText.startsWith("mieru://") ||
                profileText.startsWith("ssr://") ||
                profileText.startsWith("shadowtls://") ||
                profileText.startsWith("snell://") ||
                profileText.startsWith("masque://") ||
                profileText.startsWith("client") ||
                profileText.contains("dev tun") ||
                (profileText.contains("[Interface]") && profileText.contains("[Peer]"))) {
                buildConfigFromUri(profileText, settings)
            } else {
                // Return default empty configuration skeleton
                buildDefaultSkeleton(settings)
            }

            // Override log configuration to output to vpn.log
            val logFile = java.io.File(context.cacheDir, "vpn.log")
            try {
                if (logFile.exists()) logFile.delete()
            } catch (e: Exception) {}
            val logObj = configJson.optJSONObject("log") ?: JSONObject().also { configJson.put("log", it) }
            logObj.put("level", if (settings.enableDebugLogging) "debug" else "info")
            logObj.put("output", logFile.absolutePath)
            logObj.put("timestamp", true)

            // Sanitize invalid port fields in outbounds and inbounds
            sanitizePortFields(configJson)
            sanitizeXhttpTransport(configJson)

            // Strip any NTP block so sing-box relies on Android's synchronized system clock (time.Now())
            configJson.remove("ntp")

            // Strip unsupported extended-only cache_file fields for sing-box-lx
            configJson.optJSONObject("experimental")?.optJSONObject("cache_file")?.let { cf ->
                cf.remove("store_warp_config")
                cf.remove("store_masque_config")
                cf.put("store_dns", true)
            }

            // 1. Pre-resolve proxy server domains to raw IPs to bypass DNS hijacking
            preResolveProxyServers(context, configJson, settings)

            // 2. Inject or update inbounds (TUN interface & LAN Proxy Sharing)
            injectTunInbound(configJson, settings)
            if (settings.bypassIran) {
                ensureRuleSetsExtracted(context)
            }
            injectLocalProxyInbound(configJson, settings)

            // 3. Inject endpoints (for sing-box 1.11+ WireGuard)
            injectEndpoints(context, configJson, settings)

            // 4. Migrate WireGuard outbounds to endpoints
            migrateWireGuardToEndpoints(configJson)

            // 5. Inject direct/block outbounds
            injectOutbounds(context, configJson, settings)

            // 5b. Inject selectable per-domain routing rule outbounds/endpoints
            val customDomainRules = injectDomainRoutingRuleTargets(configJson, settings)

            // 6. Inject or update DNS (Split DNS rules)
            injectDns(context, configJson, settings)

            // 7. Inject or update Routing Rules (Iran bypass + custom domain rules)
            injectRouting(context, configJson, settings, customDomainRules)

            // Validate and log Reality outbound configuration
            validateRealityOutbounds(configJson)

            return configJson.toString(2)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            return buildDefaultSkeleton(settings).toString(2)
        }
    }

    fun getRootRedirectPort(shareVpnPort: String): Int {
        val sharePort = shareVpnPort.toIntOrNull() ?: 10808
        return if (sharePort == 10809) 10810 else 10809
    }

    fun getRootDnsPort(shareVpnPort: String): Int {
        val sharePort = shareVpnPort.toIntOrNull() ?: 10808
        return if (sharePort == 10853) 10854 else 10853
    }

    private fun injectTunInbound(config: JSONObject, settings: InjectorSettings) {
        val inbounds = config.optJSONArray("inbounds") ?: JSONArray().also { config.put("inbounds", it) }

        // Remove existing TUN, redirect, and DNS inbounds if any
        val newInbounds = JSONArray()
        for (i in 0 until inbounds.length()) {
            val inbound = inbounds.optJSONObject(i) ?: continue
            val type = inbound.optString("type")
            val tag = inbound.optString("tag")
            if (type != "tun" && type != "redirect" && tag != "dns-in") {
                newInbounds.put(inbound)
            }
        }

        if (settings.globalProxyMode) {
            config.put("inbounds", newInbounds)
            return
        }

        if (settings.rootMode) {
            val redirectInbound = JSONObject().apply {
                put("type", "redirect")
                put("tag", "redirect-in")
                put("listen", "127.0.0.1")
                put("listen_port", getRootRedirectPort(settings.shareVpnPort))
            }
            val dnsInbound = JSONObject().apply {
                put("type", "direct")
                put("tag", "dns-in")
                put("listen", "127.0.0.1")
                put("listen_port", getRootDnsPort(settings.shareVpnPort))
                put("network", "udp")
                put("override_address", "1.1.1.1")
                put("override_port", 53)
            }
            newInbounds.put(redirectInbound)
            newInbounds.put(dnsInbound)
            config.put("inbounds", newInbounds)
            return
        }

        val tunAddresses = mutableListOf("172.19.0.1/30")
        if (settings.ipVersion != "ipv4_only") {
            tunAddresses.add("fdfe:dcba:9876::1/126")
        }

        val tunInbound = JSONObject().apply {
            put("type", "tun")
            put("tag", "tun-in")
            put("interface_name", "tun0")
            put("stack", if (settings.vpnMode == "gaming") "system" else (settings.run { if (tunStack.isEmpty()) "system" else tunStack }))
            put("mtu", settings.vpnMtu)
            put("auto_route", true)
            put("strict_route", false)
            put("address", JSONArray(tunAddresses))
        }
        newInbounds.put(tunInbound)
        config.put("inbounds", newInbounds)
    }

    private fun injectLocalProxyInbound(config: JSONObject, settings: InjectorSettings) {
        val inbounds = config.optJSONArray("inbounds") ?: JSONArray().also { config.put("inbounds", it) }
        
        // Remove existing mixed inbounds
        val newInbounds = JSONArray()
        for (i in 0 until inbounds.length()) {
            val inbound = inbounds.optJSONObject(i) ?: continue
            if (inbound.optString("tag") != "mixed-in") {
                newInbounds.put(inbound)
            }
        }
        
        if (settings.shareVpnLan || settings.globalProxyMode) {
            val portVal = settings.shareVpnPort.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 10808
            val listenAddr = if (settings.shareVpnLan) "0.0.0.0" else "127.0.0.1"
            val mixedInbound = JSONObject().apply {
                put("type", "mixed")
                put("tag", "mixed-in")
                put("listen", listenAddr)
                put("listen_port", portVal)
            }
            newInbounds.put(mixedInbound)
        }
        config.put("inbounds", newInbounds)
    }

    private fun getSystemDnsServers(context: Context): List<String> {
        val dnsList = mutableListOf<String>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            try {
                val networks = cm.allNetworks
                for (network in networks) {
                    val capabilities = cm.getNetworkCapabilities(network) ?: continue
                    if (capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) {
                        continue // Skip VPN networks
                    }
                    val lp = cm.getLinkProperties(network)
                    lp?.dnsServers?.forEach { dnsAddr ->
                        val dnsHost = dnsAddr.hostAddress
                        if (dnsHost != null) {
                            val cleanHost = dnsHost.substringBefore("%")
                            if (cleanHost.isNotEmpty() && !cleanHost.contains(":")) {
                                dnsList.add(cleanHost)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("Chameleon", "Failed to get system DNS: ${e.message}")
            }
        }
        return dnsList
    }

    private fun getSystemDnsAddress(context: Context, settings: InjectorSettings? = null): String {
        val systemDnsList = getSystemDnsServers(context)
        var directDnsAddr = "178.22.122.100" // Default clean domestic Shecan DNS for unthrottled Iranian mobile data & Wi-Fi
        for (dnsIp in systemDnsList) {
            val trimmed = dnsIp.trim()
            if (trimmed.isNotEmpty() && trimmed != "127.0.0.1" && trimmed != "1.1.1.1" && trimmed != "8.8.8.8" && trimmed != "8.8.4.4" && !trimmed.startsWith("10.10.34.")) {
                directDnsAddr = trimmed
                break
            }
        }
        return directDnsAddr
    }

    private fun createDnsServer(tag: String, address: String, detour: String?): JSONObject {
        val serverObj = JSONObject()
        serverObj.put("tag", tag)
        if (!detour.isNullOrEmpty() && detour != "direct") {
            serverObj.put("detour", detour)
        }

        val trimmed = address.trim()
        if (trimmed == "local") {
            serverObj.put("type", "local")
            return serverObj
        }
        if (trimmed.startsWith("https://")) {
            serverObj.put("type", "https")
            val rawHost = trimmed.substringAfter("https://").substringBefore("/")
            val hostPart = if (rawHost.contains(":")) rawHost.substringBefore(":") else rawHost

            serverObj.put("server", hostPart)
            val path = "/" + trimmed.substringAfter("https://").substringAfter("/", "")
            if (path.length > 1) {
                serverObj.put("path", path)
            }
            val tls = JSONObject().apply {
                put("enabled", true)
                put("insecure", true)
                if (hostPart == "10.202.10.10") {
                    put("server_name", "radar.game")
                } else if (hostPart == "185.51.200.2" || hostPart == "178.22.122.100") {
                    put("server_name", "shecan.ir")
                } else if (hostPart == "8.8.8.8" || hostPart == "8.8.4.4") {
                    put("server_name", "dns.google")
                } else if (hostPart == "1.1.1.1" || hostPart == "1.0.0.1") {
                    put("server_name", "cloudflare-dns.com")
                }
            }
            serverObj.put("tls", tls)
        } else if (trimmed.startsWith("tls://")) {
            serverObj.put("type", "tls")
            serverObj.put("server", trimmed.substringAfter("tls://"))
            val tls = JSONObject().apply {
                put("enabled", true)
                put("insecure", true)
            }
            serverObj.put("tls", tls)
        } else if (trimmed.startsWith("tcp://")) {
            serverObj.put("type", "tcp")
            serverObj.put("server", trimmed.substringAfter("tcp://"))
        } else if (trimmed.startsWith("quic://")) {
            serverObj.put("type", "quic")
            serverObj.put("server", trimmed.substringAfter("quic://"))
            val tls = JSONObject().apply {
                put("enabled", true)
                put("insecure", true)
            }
            serverObj.put("tls", tls)
        } else {
            serverObj.put("type", "udp")
            val serverIp = if (trimmed.contains(":")) trimmed.substringBefore(":") else trimmed
            serverObj.put("server", serverIp)
            if (trimmed.contains(":")) {
                val port = trimmed.substringAfter(":").toIntOrNull()
                if (port != null) {
                    serverObj.put("server_port", port)
                }
            }
        }
        return serverObj
    }

    private fun injectDns(context: Context, config: JSONObject, settings: InjectorSettings) {
        val dns = JSONObject()
        dns.put("reverse_mapping", true)
        dns.put("strategy", settings.ipVersion)
        dns.put("cache_capacity", 4096)
        dns.put("optimistic", JSONObject().apply {
            put("enabled", true)
        })
        val servers = JSONArray()

        // 1. Parsed DNS servers from outbounds (e.g. OpenVPN dhcp-options / AntiZapret)
        val outboundsList = config.optJSONArray("outbounds")
        if (outboundsList != null) {
            for (i in 0 until outboundsList.length()) {
                val outbound = outboundsList.optJSONObject(i) ?: continue
                val tag = outbound.optString("tag")
                val dnsArray = outbound.optJSONArray("_dns_servers")
                if (dnsArray != null) {
                    for (j in 0 until dnsArray.length()) {
                        val dnsIp = dnsArray.optString(j)
                        if (dnsIp.isNotEmpty()) {
                            val vpnDns = createDnsServer("dns-vpn-$tag-$j", dnsIp, tag)
                            servers.put(vpnDns)
                        }
                    }
                    outbound.remove("_dns_servers")
                }
            }
        }

        // 2. Secure DNS Server (routes via the proxy)
        val secureServer = createDnsServer("dns-secure", settings.secureDns, "proxy")

        // 3. Local Bypass DNS Server for Iran domains (routes directly over physical network interface)
        val systemDnsAddr = getSystemDnsAddress(context, settings)
        val directServer = createDnsServer("dns-direct", systemDnsAddr, null)
        val shecanServer = createDnsServer("dns-shecan", "178.22.122.100", null)
        val radarServer = createDnsServer("dns-radar", "10.202.10.10", null)
        val online403Server = createDnsServer("dns-403", "10.202.10.202", null)
        val bootstrapServer = createDnsServer("dns-bootstrap", systemDnsAddr, null)

        if (settings.vpnMode == "gaming" && !settings.vpnModeTunnelGames) {
            servers.put(secureServer)
            servers.put(radarServer)
            servers.put(online403Server)
            if (settings.bypassIran) {
                servers.put(shecanServer)
            }
            servers.put(directServer)
            servers.put(bootstrapServer)
        } else if (settings.bypassIran) {
            servers.put(secureServer)
            servers.put(directServer)
            servers.put(shecanServer)
            servers.put(bootstrapServer)
        } else {
            servers.put(secureServer)
            servers.put(directServer)
            servers.put(bootstrapServer)
        }

        dns.put("servers", servers)
        dns.put("final", "dns-secure")

        val rules = JSONArray()

        // Inject bootstrap rules for proxy server domain and secure DNS DoH domain to route directly
        val proxyHosts = getProxyServerHosts(config)
        val secureDnsHost = extractHostFromUrl(settings.secureDns)
        val directDomains = mutableListOf<String>()

        for (host in proxyHosts) {
            if (host.isNotEmpty() && !isIpAddress(host)) {
                directDomains.add(host)
            }
        }
        if (secureDnsHost != null && secureDnsHost.isNotEmpty() && !isIpAddress(secureDnsHost)) {
            directDomains.add(secureDnsHost)
        }

        if (directDomains.isNotEmpty()) {
            val bootstrapRule = JSONObject().apply {
                put("domain", JSONArray(directDomains))
                put("server", "dns-bootstrap")
            }
            rules.put(bootstrapRule)
        }
        
        if (settings.bypassIran) {
            ensureRuleSetsExtracted(context)
            // Rule: Route Iranian geosite to domestic DNS via rule_set
            val irGeositeRule = JSONObject().apply {
                put("rule_set", JSONArray(listOf("geosite-ir")))
                put("server", "dns-shecan")
            }
            rules.put(irGeositeRule)

            // Rule: Route .ir domains to domestic DNS
            val irSuffixRule = JSONObject().apply {
                put("domain_suffix", JSONArray(listOf(".ir")))
                put("server", "dns-shecan")
            }
            rules.put(irSuffixRule)
        }

        if (settings.vpnMode == "gaming") {
            val gameDnsRule = JSONObject().apply {
                put("domain_suffix", JSONArray(gamingDomains))
                put("server", if (settings.vpnModeTunnelGames) "dns-secure" else "dns-radar")
            }
            rules.put(gameDnsRule)
        }

        dns.put("rules", rules)
        config.put("dns", dns)
    }

    private fun injectDomainRoutingRuleTargets(
        config: JSONObject,
        settings: InjectorSettings
    ): List<JSONObject> {
        val enabledRules = deserializeDomainRoutingRules(settings.domainRoutingRules).filter { it.enabled }
        if (enabledRules.isEmpty()) return emptyList()

        val outbounds = config.optJSONArray("outbounds") ?: JSONArray().also { config.put("outbounds", it) }
        val endpoints = config.optJSONArray("endpoints") ?: JSONArray().also { config.put("endpoints", it) }
        val routeRules = mutableListOf<JSONObject>()

        val dialerTypes = setOf(
            "vless", "vmess", "trojan", "shadowsocks", "shadowsocksr",
            "hysteria2", "tuic", "socks", "http", "shadowtls", "mieru", "snell", "ssh"
        )

        enabledRules.forEachIndexed { idx, rule ->
            val domains = resolveRuleDomains(rule)
            if (domains.isEmpty()) return@forEachIndexed

            val ruleTag = "rule-out-$idx"
            when (rule.outboundType) {
                "direct" -> {
                    routeRules.add(JSONObject().apply {
                        put("domain_suffix", JSONArray(domains))
                        put("outbound", "direct")
                    })
                }
                "block" -> {
                    routeRules.add(JSONObject().apply {
                        put("domain_suffix", JSONArray(domains))
                        put("action", "reject")
                        put("method", "default")
                    })
                }
                "warp_masque" -> {
                    if (settings.masquePrivateKey.isEmpty() || settings.masquePublicKey.isEmpty()) {
                        return@forEachIndexed
                    }
                    val rawEndpoint = settings.masqueEndpoint.ifEmpty { "162.159.198.2:443" }
                    val epHost = if (rawEndpoint.startsWith("[")) {
                        rawEndpoint.substringAfter("[").substringBefore("]")
                    } else {
                        rawEndpoint.substringBeforeLast(":")
                    }.ifEmpty { "162.159.198.2" }
                    val epPort = rawEndpoint.substringAfterLast(":").toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
                    val sni = settings.masqueSni.ifEmpty { "chatgpt.com" }
                    val masqueOut = JSONObject().apply {
                        put("type", "masque")
                        put("tag", ruleTag)
                        put("profile", "cloudflare")
                        put("server", epHost)
                        put("server_port", epPort)
                        put("vhttp", settings.masqueVhttp.ifEmpty { "auto" })
                        put("private_key", settings.masquePrivateKey)
                        put("public_key", settings.masquePublicKey)
                        put("ip", settings.masqueIpv4.ifEmpty { "172.16.0.2" })
                        if (settings.masqueIpv6.isNotEmpty()) put("ipv6", settings.masqueIpv6)
                        put("mtu", 1280)
                        if (rule.detourMode.isNotEmpty() && rule.detourMode != "direct") {
                            put("detour", rule.detourMode)
                        }
                        put("tls", JSONObject().apply {
                            put("enabled", true)
                            put("server_name", sni)
                            if (settings.enableFragment) {
                                put("fragment", true)
                                put("fragment_fallback_delay", "500ms")
                            }
                        })
                    }
                    outbounds.put(masqueOut)
                    routeRules.add(JSONObject().apply {
                        put("domain_suffix", JSONArray(domains))
                        put("outbound", ruleTag)
                    })
                }
                "warp_wg" -> {
                    if (settings.warpPrivateKey.isEmpty()) {
                        return@forEachIndexed
                    }
                    val ipAddress = settings.warpIpAddress.ifEmpty { "172.16.0.2/32" }
                    val formattedIp = when {
                        ipAddress.contains("/") -> ipAddress
                        ipAddress.contains(":") -> "$ipAddress/128"
                        else -> "$ipAddress/32"
                    }
                    val portVal = settings.warpPort.ifEmpty { "2408" }.toIntOrNull() ?: 2408
                    val peerIp = settings.warpPeerIp.ifEmpty { "engage.cloudflareclient.com" }
                    val wgEp = JSONObject().apply {
                        put("type", "wireguard")
                        put("tag", ruleTag)
                        put("system", false)
                        put("mtu", settings.vpnMtu.coerceAtMost(1280))
                        put("address", JSONArray().apply {
                            put(formattedIp)
                            put("fd00:0005:9c40:a1f2:0000:0000:0000:0001/128")
                        })
                        put("private_key", settings.warpPrivateKey)
                        if (rule.detourMode.isNotEmpty() && rule.detourMode != "direct") {
                            put("detour", rule.detourMode)
                        }
                        put("peers", JSONArray().apply {
                            put(JSONObject().apply {
                                put("address", peerIp)
                                put("port", portVal)
                                put("public_key", settings.warpPublicKey.ifEmpty { "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=" })
                                put("allowed_ips", JSONArray().apply {
                                    put("0.0.0.0/0")
                                    put("::/0")
                                })
                            })
                        })
                    }
                    endpoints.put(wgEp)
                    routeRules.add(JSONObject().apply {
                        put("domain_suffix", JSONArray(domains))
                        put("outbound", ruleTag)
                    })
                }
                "custom_node" -> {
                    val uri = rule.customNodeUri.trim()
                    if (uri.isEmpty()) return@forEachIndexed
                    val parsed = try {
                        parseOutboundFromUri(uri, ruleTag)
                    } catch (e: Exception) {
                        return@forEachIndexed
                    }
                    parsed.remove("_original_link")
                    parsed.put("tag", ruleTag)
                    if (rule.detourMode == "proxy") {
                        parsed.put("detour", "proxy")
                    } else {
                        parsed.remove("detour")
                    }
                    val type = parsed.optString("type").lowercase()
                    if (type.isEmpty()) return@forEachIndexed
                    if (type == "wireguard" || type == "amneziawg") {
                        val ep = convertWireGuardOutboundToEndpoint(parsed)
                        endpoints.put(ep)
                    } else {
                        val tls = parsed.optJSONObject("tls")
                        if (tls != null && parsed.isRealityOutbound()) {
                            tls.optJSONObject("reality")?.let { r ->
                                if (r.has("publicKey") && !r.has("public_key")) r.put("public_key", r.optString("publicKey"))
                                if (r.has("shortId") && !r.has("short_id")) r.put("short_id", r.optString("shortId"))
                                r.put("short_id", r.optString("short_id").trim().lowercase())
                                r.remove("support_x25519mlkem768")
                            }
                            tls.remove("alpn")
                            val utls = tls.optJSONObject("utls") ?: JSONObject().also { tls.put("utls", it) }
                            utls.put("enabled", true)
                            if (utls.optString("fingerprint").isEmpty()) utls.put("fingerprint", "chrome")
                        } else if (tls != null && tls.optBoolean("enabled", false) && !tls.has("utls") && type != "masque") {
                            tls.put("utls", JSONObject().apply {
                                put("enabled", true)
                                put("fingerprint", "chrome")
                            })
                        }
                        if (dialerTypes.contains(type)) {
                            if (!parsed.has("connect_timeout")) parsed.put("connect_timeout", "5s")
                            if (!parsed.has("tcp_keep_alive")) parsed.put("tcp_keep_alive", "30s")
                            if (!parsed.has("tcp_keep_alive_interval")) parsed.put("tcp_keep_alive_interval", "10s")
                            if (settings.ipVersion.isNotEmpty()) parsed.put("domain_strategy", settings.ipVersion)
                        }
                        outbounds.put(parsed)
                    }
                    routeRules.add(JSONObject().apply {
                        put("domain_suffix", JSONArray(domains))
                        put("outbound", ruleTag)
                    })
                }
            }
        }
        return routeRules
    }

    private fun injectRouting(
        context: Context,
        config: JSONObject,
        settings: InjectorSettings,
        customDomainRules: List<JSONObject> = emptyList()
    ) {
        val route = config.optJSONObject("route") ?: JSONObject().also { config.put("route", it) }
        val rules = route.optJSONArray("rules") ?: JSONArray().also { route.put("rules", it) }

        // Filter and separate the original user-defined rules
        val originalRules = JSONArray()
        for (i in 0 until rules.length()) {
            val r = rules.optJSONObject(i) ?: continue
            val protocol = r.optString("protocol")
            val geosite = r.optJSONArray("geosite")
            val geoip = r.optJSONArray("geoip")
            val suffix = r.optJSONArray("domain_suffix")
            val ruleSetName = r.optString("rule_set")
            val ruleSetArrayVal = r.optJSONArray("rule_set")

            val isIranRule = run {
                val hasIrGeosite = geosite?.let { arr ->
                    (0 until arr.length()).any { j ->
                        val item = arr.optString(j)
                        item == "ir" || item == "geosite-ir" || item == "geoip-ir"
                    }
                } ?: false
                
                val hasIrGeoip = geoip?.let { arr ->
                    (0 until arr.length()).any { j ->
                        val item = arr.optString(j)
                        item == "ir" || item == "geoip-ir" || item == "geosite-ir"
                    }
                } ?: false
                
                val hasIrSuffix = suffix?.let { arr ->
                    (0 until arr.length()).any { j ->
                        val item = arr.optString(j)
                        item == "ir" || item == ".ir" || item.endsWith(".ir")
                    }
                } ?: false
                
                val hasIrRuleSet = ruleSetArrayVal?.let { arr ->
                    (0 until arr.length()).any { j ->
                        val item = arr.optString(j)
                        item == "geoip-ir" || item == "geosite-ir" || item == "ir"
                    }
                } ?: (ruleSetName != null && (ruleSetName == "geoip-ir" || ruleSetName == "geosite-ir" || ruleSetName == "ir"))

                hasIrGeosite || hasIrGeoip || hasIrSuffix || hasIrRuleSet
            }
            
            if (protocol != "dns" && !isIranRule && r.optString("action") != "sniff") {
                originalRules.put(r)
            }
        }

        val newRules = JSONArray()

        // Detect if this is an AntiZapret connection
        var isAntiZapret = false
        val outbounds = config.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                if (outbound.optBoolean("_is_antizapret", false)) {
                    isAntiZapret = true
                    outbound.remove("_is_antizapret")
                }
            }
        }

        // 1. Sniff Rule (must be at the top to extract hostnames)
        val sniffRule = JSONObject().apply {
            put("action", "sniff")
            put("timeout", "300ms")
            if (settings.vpnMode == "gaming") {
                put("sniffer", JSONArray(listOf("http", "tls")))
                put("network", "tcp")
            } else {
                put("sniffer", JSONArray(listOf("http", "tls", "quic", "dns", "stun")))
            }
        }
        newRules.put(sniffRule)

        // 2. DNS Hijack Rule (must target inbound interfaces only, to prevent hijacking internal outbound DNS client traffic)
        val dnsRule = JSONObject().apply {
            put("inbound", JSONArray(listOf("tun-in", "mixed-in", "socks-in", "http-in", "redirect-in", "dns-in")))
            put("protocol", "dns")
            put("action", "hijack-dns")
        }
        newRules.put(dnsRule)

        if (settings.rootMode) {
            val rootDnsHijackRule = JSONObject().apply {
                put("inbound", JSONArray(listOf("dns-in")))
                put("action", "hijack-dns")
            }
            newRules.put(rootDnsHijackRule)
        }

        // Route AntiZapret fake IP range directly to the proxy (preventing LAN bypass conflicts)
        if (isAntiZapret) {
            val antiZapretRouteRule = JSONObject().apply {
                put("ip_cidr", JSONArray(listOf("10.224.0.0/15")))
                put("outbound", "proxy")
            }
            newRules.put(antiZapretRouteRule)
        }

        // 3. Block Private DNS (DoT) on port 853 to force fallback to standard DNS
        val blockDotRule = JSONObject().apply {
            put("port", JSONArray(listOf(853)))
            put("action", "reject")
            put("method", "default")
        }
        newRules.put(blockDotRule)

        if (settings.blockQuic) {
            val blockQuicRule = JSONObject().apply {
                put("network", "udp")
                put("port", JSONArray(listOf(443)))
                put("action", "reject")
                put("method", "default")
            }
            newRules.put(blockQuicRule)
        }

        // 4. Reject Iranian DPI Censorship IPs (10.10.34.34/31 and 10.10.34.36/32)
        // Prevents leaked/cached censorship blockpage IPs from falsely falling into the 10.0.0.0/8 LAN bypass rule
        val blockIranianCensorshipIpsRule = JSONObject().apply {
            put("ip_cidr", JSONArray(listOf("10.10.34.34/31", "10.10.34.36/32")))
            put("action", "reject")
            put("method", "default")
        }
        newRules.put(blockIranianCensorshipIpsRule)

        // 4. Local Bypass LAN/Private IP Networks
        val localIps = mutableListOf<String>().apply {
            add("127.0.0.0/8")
            add("::1/128")
            if (settings.bypassLan) {
                addAll(listOf(
                    "10.0.0.0/8",
                    "172.16.0.0/12",
                    "192.168.0.0/16",
                    "169.254.0.0/16",
                    "fc00::/7",
                    "fe80::/10"
                ))
            }
        }
        val directIps = mutableListOf<String>()
        val directDomains = mutableListOf<String>()
        val proxyHosts = getProxyServerHosts(config)

        val systemDnsAddr = getSystemDnsAddress(context, settings)
        if (systemDnsAddr.isNotEmpty() && isIpAddress(systemDnsAddr)) {
            directIps.add(systemDnsAddr)
        }

        if (settings.bypassIran || settings.vpnMode == "gaming") {
            listOf("10.202.10.10", "10.202.10.11", "10.202.10.202", "185.51.200.2", "178.22.122.100").forEach { ip ->
                if (!directIps.contains(ip)) {
                    directIps.add(ip)
                }
            }
        }

        for (host in proxyHosts) {
            if (host.isNotEmpty()) {
                if (isIpAddress(host)) {
                    directIps.add(host)
                } else {
                    directDomains.add(host)
                }
            }
        }

        if (directDomains.isNotEmpty()) {
            val bypassBypassRule = JSONObject().apply {
                put("domain", JSONArray(directDomains))
                put("outbound", "direct")
            }
            newRules.put(bypassBypassRule)
        }

        if (directIps.isNotEmpty()) {
            val directIpsCidr = directIps.map { ip ->
                if (ip.contains("/")) ip
                else if (ip.contains(":")) "$ip/128"
                else "$ip/32"
            }
            val bypassIpsRule = JSONObject().apply {
                put("ip_cidr", JSONArray(directIpsCidr))
                put("outbound", "direct")
            }
            newRules.put(bypassIpsRule)
        }

        val privateIpsRule = JSONObject().apply {
            put("ip_cidr", JSONArray(localIps))
            put("outbound", "direct")
        }
        newRules.put(privateIpsRule)

        // 5. Bypass Iran Rules (must be high priority before custom/catch-all proxy rules)
        if (settings.bypassIran) {
            ensureRuleSetsExtracted(context)
            val targetDir = context.filesDir ?: context.cacheDir
            val geositeFile = java.io.File(targetDir, "geosite-ir.srs")
            val geoipFile = java.io.File(targetDir, "geoip-ir.srs")

            // Inject or update local rule sets declaration
            val existingRuleSets = route.optJSONArray("rule_set") ?: JSONArray()
            val mergedRuleSets = JSONArray()
            for (i in 0 until existingRuleSets.length()) {
                val rs = existingRuleSets.optJSONObject(i) ?: continue
                val tag = rs.optString("tag")
                if (tag != "geoip-ir" && tag != "geosite-ir") {
                    mergedRuleSets.put(rs)
                }
            }
            mergedRuleSets.put(JSONObject().apply {
                put("tag", "geoip-ir")
                put("type", "local")
                put("format", "binary")
                put("path", geoipFile.absolutePath)
            })
            mergedRuleSets.put(JSONObject().apply {
                put("tag", "geosite-ir")
                put("type", "local")
                put("format", "binary")
                put("path", geositeFile.absolutePath)
            })
            route.put("rule_set", mergedRuleSets)

            val irGeosite = JSONObject().apply {
                put("rule_set", JSONArray(listOf("geosite-ir")))
                put("outbound", "direct")
            }
            newRules.put(irGeosite)

            val irGeoip = JSONObject().apply {
                put("rule_set", JSONArray(listOf("geoip-ir")))
                put("outbound", "direct")
            }
            newRules.put(irGeoip)

            val irSuffix = JSONObject().apply {
                put("domain_suffix", JSONArray(listOf(".ir")))
                put("outbound", "direct")
            }
            newRules.put(irSuffix)
        }

        // 6. Gaming / Custom Domain Routing / Legacy AI Bypass Outbounds Rules
        if (settings.vpnMode == "gaming") {
            val gameRouteRule = JSONObject().apply {
                put("domain_suffix", JSONArray(gamingDomains))
                put("outbound", if (settings.vpnModeTunnelGames) "proxy" else "direct")
            }
            newRules.put(gameRouteRule)
        }
        for (domainRule in customDomainRules) {
            newRules.put(domainRule)
        }
        if (customDomainRules.isEmpty() && settings.vpnMode == "ai_bypass" && (
                (settings.warpProtocol != "masque" && settings.warpPrivateKey.isNotEmpty()) ||
                (settings.warpProtocol == "masque" && settings.masquePrivateKey.isNotEmpty() && settings.masquePublicKey.isNotEmpty())
            )
        ) {
            val aiRouteRule = JSONObject().apply {
                put("domain_suffix", JSONArray(aiBypassDomains))
                put("outbound", "warp-endpoint")
            }
            newRules.put(aiRouteRule)
        }

        // 7. Append original custom profile rules (lower priority)
        for (i in 0 until originalRules.length()) {
            newRules.put(originalRules.getJSONObject(i))
        }

        // 8. Catch-all rule to route remaining traffic to the proxy endpoint if it was migrated from outbounds to endpoints
        val endpointsList = config.optJSONArray("endpoints")
        var hasProxyEndpoint = false
        if (endpointsList != null) {
            for (i in 0 until endpointsList.length()) {
                if (endpointsList.optJSONObject(i)?.optString("tag") == "proxy") {
                    hasProxyEndpoint = true
                    break
                }
            }
        }
        if (hasProxyEndpoint) {
            val catchAllRule = JSONObject().apply {
                put("outbound", "proxy")
            }
            newRules.put(catchAllRule)
        }

        route.put("rules", newRules)
        route.put("auto_detect_interface", true)
        route.put("override_android_vpn", !settings.rootMode && !settings.globalProxyMode)
        if (settings.ipVersion.isNotEmpty()) {
            route.put("default_domain_resolver", JSONObject().apply {
                put("server", "dns-bootstrap")
                put("strategy", settings.ipVersion)
            })
        } else {
            route.put("default_domain_resolver", "dns-bootstrap")
        }
    }

    private fun injectOutbounds(context: Context, config: JSONObject, settings: InjectorSettings) {
        val outbounds = config.optJSONArray("outbounds") ?: JSONArray().also { config.put("outbounds", it) }

        val cleanOutbounds = JSONArray()
        var hasDirect = false
        var hasBlock = false

        val camConfigs = deserializeCamouflageSettings(settings.camouflageSettings)

        val supportedTypes = setOf(
            "direct", "block", "dns", "vless", "vmess", "trojan", "shadowsocks", 
            "shadowsocksr", "wireguard", "amneziawg", "hysteria2", "tuic", "socks", 
            "http", "shadowtls", "mieru", "snell", "masque", "ssh", "selector", "urltest", "openvpn"
        )

        for (i in 0 until outbounds.length()) {
            val out = outbounds.optJSONObject(i) ?: continue
            val type = out.optString("type").lowercase()
            
            // Ignore anything that's not a supported config type
            if (!supportedTypes.contains(type)) {
                continue
            }
            if (type == "openvpn") {
                continue
            }
            val tag = out.optString("tag")
            if (type == "dns" || tag == "dns-out") {
                continue // Remove deprecated DNS outbounds
            }
            if (type == "direct" || tag == "direct" || out.optString("detour") == "direct") {
                if (type == "direct" || tag == "direct") {
                    hasDirect = true
                }
                out.remove("detour")
            }
            if (type == "block" || tag == "block") {
                hasBlock = true
            }

            // Resolve and apply Stealth Camouflage if configured
            val detour = out.optString("detour")
            val isEntryProxy = (tag == "proxy" || tag == "relay-out") && detour.isEmpty()
            val isCompatibleType = type == "vless" || type == "trojan" || type == "vmess" || type == "shadowsocks" || type == "ss"
            if (isEntryProxy && isCompatibleType && !out.isRealityOutbound()) {
                if (settings.globalCamouflageEnabled) {
                    val globalConfig = CamouflageConfig(
                        nodeLink = "",
                        enabled = true,
                        preset = settings.globalCamouflagePreset,
                        customSni = settings.globalCamouflageSni,
                        customHost = settings.globalCamouflageHost
                    )
                    applyCamouflage(out, globalConfig, settings)
                } else {
                    val originalLink = out.optString("_original_link")
                    if (originalLink.isNotEmpty()) {
                        val configLinkWithoutRemark = originalLink.substringBefore("#")
                        val camConfig = camConfigs.find { it.nodeLink.substringBefore("#") == configLinkWithoutRemark }
                        if (camConfig != null && camConfig.enabled) {
                            applyCamouflage(out, camConfig, settings)
                        }
                    }
                }
            }
            out.remove("_original_link") // Clean up temporary key

            // Detect Cloudflare Workers, Pages, and WebSocket CDN panels
            val tls = out.optJSONObject("tls")
            val serverHost = out.optString("server")
            val serverName = tls?.optString("server_name") ?: ""
            val transport = out.optJSONObject("transport")
            val transType = transport?.optString("type") ?: ""
            val isWs = transType == "ws"
            val hostHeader = transport?.optJSONObject("headers")?.optString("Host") ?: transport?.optString("host") ?: ""
            val isCloudflareWorker = isCloudflareDomain(serverHost, serverName, hostHeader)
            val isCloudflare = isCloudflareWorker || isWs

            // Inject fragmentation into proxy outbound with strict safety checks (skips Cloudflare edge & WS)
            val isProxyOrRelay = (tag == "proxy" || tag == "relay-out")
            val isOpenVpn = type == "openvpn"
            val isWireGuard = type == "wireguard" || type == "amneziawg"
            val hasTls = tls?.optBoolean("enabled", false) ?: (tls != null)
            val flow = out.optString("flow")
            val isVision = flow.contains("vision")
            val isReality = out.isRealityOutbound()

            if (tls != null && isReality) {
                // Normalize JSON fields for Reality in case user imported a raw JSON profile
                val reality = tls.optJSONObject("reality")
                if (reality != null) {
                    if (reality.has("publicKey") && !reality.has("public_key")) {
                        reality.put("public_key", reality.optString("publicKey"))
                    }
                    if (reality.has("shortId") && !reality.has("short_id")) {
                        reality.put("short_id", reality.optString("shortId"))
                    }
                    val sid = reality.optString("short_id").trim().lowercase()
                    reality.put("short_id", sid)
                    val pbk = reality.optString("public_key").trim()
                    if (pbk.isNotEmpty()) {
                        reality.put("public_key", pbk)
                    }
                    reality.remove("support_x25519mlkem768")
                }
                tls.remove("alpn")
                tls.remove("fragment")
                tls.remove("record_fragment")
                tls.remove("fragment_fallback_delay")

                val utls = tls.optJSONObject("utls") ?: JSONObject().also { tls.put("utls", it) }
                utls.put("enabled", true)
                val currentFp = utls.optString("fingerprint")
                if (currentFp.isEmpty()) {
                    utls.put("fingerprint", "chrome")
                }
            } else if (tls != null && hasTls && !tls.has("utls")) {
                // Ensure uTLS is always enabled when TLS is enabled (prevents Go crypto/tls DPI blocks)
                val utls = JSONObject().apply {
                    put("enabled", true)
                    put("fingerprint", "chrome")
                }
                tls.put("utls", utls)
            }

            if (settings.enableFragment && isProxyOrRelay && !isOpenVpn && !isWireGuard && hasTls && !isReality && !isVision && !isCloudflare) {
                injectFragmentToOutbound(out, settings)
            } else if (tls != null) {
                tls.remove("fragment")
                tls.remove("record_fragment")
                tls.remove("fragment_fallback_delay")
            }

            // Inject multiplexing with strict protocol compatibility checks (skips Cloudflare, WS, gRPC, REALITY, Vision, UDP)
            val isGrpc = transType == "grpc"
            val isXhttp = transType == "xhttp"
            val isTcpOrWs = (type == "vless" || type == "vmess" || type == "trojan" || type == "shadowsocks")

            if (settings.enableMux && isProxyOrRelay && isTcpOrWs && !isWs && !isGrpc && !isReality && !isVision && !isXhttp && !isOpenVpn && !isWireGuard && !isCloudflareWorker && settings.vpnMode != "gaming") {
                val mux = JSONObject().apply {
                    put("enabled", true)
                    put("protocol", "h2mux")
                    put("max_connections", 8)
                }
                out.put("multiplex", mux)
            } else {
                out.remove("multiplex")
            }

            val dialerTypes = setOf(
                "vless", "vmess", "trojan", "shadowsocks", "shadowsocksr",
                "hysteria2", "tuic", "socks", "http", "shadowtls", "mieru", "snell", "ssh"
            )
            if ((isProxyOrRelay || tag.startsWith("proxy-")) && dialerTypes.contains(type)) {
                if (!out.has("connect_timeout")) out.put("connect_timeout", "5s")
                if (!out.has("tcp_keep_alive")) out.put("tcp_keep_alive", "30s")
                if (!out.has("tcp_keep_alive_interval")) out.put("tcp_keep_alive_interval", "10s")
                if (settings.ipVersion.isNotEmpty()) {
                    out.put("domain_strategy", settings.ipVersion)
                }
            }
            cleanOutbounds.put(out)
        }

        if (!hasDirect) {
            cleanOutbounds.put(JSONObject().apply {
                put("type", "direct")
                put("tag", "direct")
            })
        }
        if (!hasBlock) {
            cleanOutbounds.put(JSONObject().apply {
                put("type", "block")
                put("tag", "block")
            })
        }

        if (settings.vpnMode == "ai_bypass" && settings.warpProtocol == "masque" &&
            settings.masquePrivateKey.isNotEmpty() && settings.masquePublicKey.isNotEmpty()
        ) {
            val rawEndpoint = settings.masqueEndpoint.ifEmpty { "162.159.198.2:443" }
            val epHost = if (rawEndpoint.startsWith("[")) {
                rawEndpoint.substringAfter("[").substringBefore("]")
            } else {
                rawEndpoint.substringBeforeLast(":")
            }.ifEmpty { "162.159.198.2" }
            val epPort = rawEndpoint.substringAfterLast(":").toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
            val sni = settings.masqueSni.ifEmpty { "chatgpt.com" }

            val masqueOutbound = JSONObject().apply {
                put("type", "masque")
                put("tag", "warp-endpoint")
                put("profile", "cloudflare")
                put("server", epHost)
                put("server_port", epPort)
                put("vhttp", settings.masqueVhttp.ifEmpty { "auto" })
                put("private_key", settings.masquePrivateKey)
                put("public_key", settings.masquePublicKey)
                put("ip", settings.masqueIpv4.ifEmpty { "172.16.0.2" })
                if (settings.masqueIpv6.isNotEmpty()) {
                    put("ipv6", settings.masqueIpv6)
                }
                put("mtu", 1280)
                val detourVal = settings.warpDetourMode
                if (detourVal.isNotEmpty() && detourVal != "direct") {
                    put("detour", detourVal)
                }
                put("tls", JSONObject().apply {
                    put("enabled", true)
                    put("server_name", sni)
                    if (settings.enableFragment) {
                        put("fragment", true)
                        put("fragment_fallback_delay", "500ms")
                    }
                })
            }
            cleanOutbounds.put(masqueOutbound)
        }

        val detourTargets = mutableSetOf<String>()
        for (i in 0 until cleanOutbounds.length()) {
            val out = cleanOutbounds.optJSONObject(i) ?: continue
            val d = out.optString("detour")
            if (d.isNotEmpty()) detourTargets.add(d)
        }
        val endpointsArray = config.optJSONArray("endpoints")
        if (endpointsArray != null) {
            for (i in 0 until endpointsArray.length()) {
                val ep = endpointsArray.optJSONObject(i) ?: continue
                val d = ep.optString("detour")
                if (d.isNotEmpty()) detourTargets.add(d)
            }
        }

        var hasProxyTag = false
        val nonSystemTags = mutableListOf<String>()

        for (i in 0 until cleanOutbounds.length()) {
            val out = cleanOutbounds.optJSONObject(i) ?: continue
            val tag = out.optString("tag")
            val type = out.optString("type").lowercase()
            if (tag == "proxy") {
                hasProxyTag = true
            }
            if (type.isNotEmpty() && type != "direct" && type != "block" && type != "dns") {
                if (tag.isNotEmpty() && !detourTargets.contains(tag)) {
                    nonSystemTags.add(tag)
                }
            }
        }

        if (endpointsArray != null) {
            for (i in 0 until endpointsArray.length()) {
                val ep = endpointsArray.optJSONObject(i) ?: continue
                val epTag = ep.optString("tag")
                if (epTag == "proxy") {
                    hasProxyTag = true
                }
                if (epTag.isNotEmpty() && !detourTargets.contains(epTag)) {
                    nonSystemTags.add(epTag)
                }
            }
        }

        if (!hasProxyTag) {
            var hasWireGuard = (endpointsArray != null && endpointsArray.length() > 0)
            if (!hasWireGuard) {
                for (i in 0 until cleanOutbounds.length()) {
                    val out = cleanOutbounds.optJSONObject(i) ?: continue
                    val t = out.optString("type", out.optString("protocol")).lowercase()
                    if (t == "wireguard" || t == "amneziawg") {
                        hasWireGuard = true
                        break
                    }
                }
            }

            if (nonSystemTags.size == 1 && !hasWireGuard) {
                val singleTag = nonSystemTags[0]
                var updated = false
                for (i in 0 until cleanOutbounds.length()) {
                    val out = cleanOutbounds.optJSONObject(i) ?: continue
                    if (out.optString("tag") == singleTag) {
                        out.put("tag", "proxy")
                        updated = true
                        break
                    }
                }
                config.put("outbounds", cleanOutbounds)
            } else if (nonSystemTags.isNotEmpty()) {
                val selector = JSONObject().apply {
                    put("type", "selector")
                    put("tag", "proxy")
                    put("outbounds", JSONArray(nonSystemTags))
                }
                val finalOutbounds = JSONArray()
                finalOutbounds.put(selector)
                for (i in 0 until cleanOutbounds.length()) {
                    finalOutbounds.put(cleanOutbounds.get(i))
                }
                config.put("outbounds", finalOutbounds)
            } else {
                val fallbackProxy = JSONObject().apply {
                    put("type", "direct")
                    put("tag", "proxy")
                }
                val finalOutbounds = JSONArray()
                finalOutbounds.put(fallbackProxy)
                for (i in 0 until cleanOutbounds.length()) {
                    finalOutbounds.put(cleanOutbounds.get(i))
                }
                config.put("outbounds", finalOutbounds)
            }
        } else {
            config.put("outbounds", cleanOutbounds)
        }
    }

    private fun buildConfigFromChain(chainItem: ProxyChain, settings: InjectorSettings): JSONObject {
        val config = buildDefaultSkeleton(settings)
        val outbounds = config.getJSONArray("outbounds")
        try {
            // Parse exit outbound with tag "proxy"
            val exitOutbound = parseOutboundFromUri(chainItem.exitLink, "proxy")
            // Detour exit outbound to relay outbound
            exitOutbound.put("detour", "relay-out")
            // Parse relay outbound with tag "relay-out"
            val relayOutbound = parseOutboundFromUri(chainItem.relayLink, "relay-out")

            // Prevent uTLS fingerprint collision in nested handshakes (e.g. Reality inside Reality)
            val exitTls = exitOutbound.optJSONObject("tls")
            val relayTls = relayOutbound.optJSONObject("tls")
            if (exitTls != null && relayTls != null) {
                val exitUtls = exitTls.optJSONObject("utls")
                val relayUtls = relayTls.optJSONObject("utls")
                if (exitUtls != null && relayUtls != null) {
                    val exitFp = exitUtls.optString("fingerprint", "chrome")
                    val relayFp = relayUtls.optString("fingerprint", "chrome")
                    if (exitFp == relayFp) {
                        val newFp = if (exitFp == "chrome") "firefox" else "chrome"
                        relayUtls.put("fingerprint", newFp)
                    }
                }
            }

            // Index 0 in buildDefaultSkeleton is "proxy". Replace it with exitOutbound
            outbounds.put(0, exitOutbound)
            // Add the relayOutbound
            outbounds.put(relayOutbound)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return config
    }

    private fun applyCamouflage(outbound: JSONObject, config: CamouflageConfig, settings: InjectorSettings) {
        val type = outbound.optString("type")
        if (type == "openvpn" || type == "wireguard" || type == "hysteria2" || type == "tuic" || outbound.isRealityOutbound()) return
        val originalServer = outbound.optString("server")
        if (originalServer.isEmpty()) return

        // 1. Get clean CDN IP from scanner based on preset and global settings
        val customIpsList = if (config.preset == "custom") {
            settings.globalCamouflageCustomIps.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        val timeoutVal = settings.globalCamouflageTimeout.toIntOrNull() ?: 600

        val cleanIp = CdnIpScanner.getCleanIp(
            preset = config.preset,
            customIps = customIpsList,
            port = 443,
            timeoutMs = timeoutVal,
            pinnedIp = settings.globalCamouflagePinnedIp
        ) ?: originalServer
        outbound.put("server", cleanIp)

        // 2. Setup TLS section
        val tls = outbound.optJSONObject("tls") ?: JSONObject().also { outbound.put("tls", it) }
        tls.put("enabled", true)

        val existingSni = tls.optString("server_name")
        val existingTransport = outbound.optJSONObject("transport")
        val existingHost = existingTransport?.optJSONObject("headers")?.optString("Host") ?: existingTransport?.optString("host") ?: ""
        val isCfPanelOrWorker = isCloudflareDomain(originalServer, existingSni, existingHost)

        val targetSni = if (config.preset == "custom" && config.customSni.isNotEmpty()) {
            config.customSni
        } else if (settings.globalCamouflageEnabled && settings.globalCamouflageSni.isNotEmpty()) {
            settings.globalCamouflageSni
        } else if (existingSni.isNotEmpty() && !existingSni.equals(originalServer, ignoreCase = true)) {
            existingSni // Preserve existing custom SNI if outbound already has one (e.g. Cloudflare Workers / NovaProxy / BPB)
        } else if (isCfPanelOrWorker) {
            if (existingHost.isNotEmpty()) existingHost else originalServer
        } else {
            when (config.preset) {
                "cloudflare" -> "speedtest.net"
                "cloudfront" -> "aws.amazon.com"
                else -> config.customSni.ifEmpty { WHITELISTED_FALLBACK_SNIS.first() }
            }
        }
        tls.put("server_name", targetSni)
        android.util.Log.i("Chameleon", "[CDN Fronting] Overrode server with clean CDN IP: $cleanIp (SNI: $targetSni)")

        // 3. Setup Transport Host Header (WS/HTTPUpgrade/xHTTP)
        val transport = outbound.optJSONObject("transport") ?: JSONObject().apply {
            put("type", "ws") // Default to WS if transport is not defined
        }.also { outbound.put("transport", it) }

        val transType = transport.optString("type")
        val targetHost = if (config.preset == "custom" && config.customHost.isNotEmpty()) {
            config.customHost
        } else {
            originalServer // Original hostname acts as the Host/routing header target
        }

        if (transType == "ws") {
            var headers = transport.optJSONObject("headers")
            if (headers == null) {
                headers = JSONObject()
                transport.put("headers", headers)
            }
            headers.put("Host", targetHost)
        } else if (transType == "httpupgrade" || transType == "http") {
            transport.put("host", targetHost)
            var headers = transport.optJSONObject("headers")
            if (headers == null) {
                headers = JSONObject()
                transport.put("headers", headers)
            }
            headers.put("Host", targetHost)
        } else if (transType == "xhttp") {
            transport.put("host", targetHost)
        }
    }

    private fun injectFragmentToOutbound(outbound: JSONObject, settings: InjectorSettings) {
        if (outbound.optString("type") == "openvpn") return
        val tls = outbound.optJSONObject("tls") ?: JSONObject().also { outbound.put("tls", it) }
        tls.put("enabled", true)
        tls.put("fragment", true)
        tls.put("record_fragment", true)
        val intervalRaw = settings.fragmentInterval.trim()
        val parsedMs = intervalRaw
            .substringBefore("-")
            .trim()
            .filter { it.isDigit() }
            .toIntOrNull()
            ?.coerceIn(1, 1000) ?: 10
        tls.put("fragment_fallback_delay", "${parsedMs}ms")
    }

    private fun injectEndpoints(context: Context, config: JSONObject, settings: InjectorSettings) {
        val endpoints = config.optJSONArray("endpoints") ?: JSONArray()
        val cleanEndpoints = JSONArray()
        
        val supportedTypes = setOf(
            "direct", "block", "dns", "vless", "vmess", "trojan", "shadowsocks", 
            "shadowsocksr", "wireguard", "amneziawg", "hysteria2", "tuic", "socks", 
            "http", "shadowtls", "mieru", "snell", "masque", "ssh", "selector", "urltest", "openvpn"
        )
        
        for (i in 0 until endpoints.length()) {
            val ep = endpoints.optJSONObject(i) ?: continue
            val type = ep.optString("type").lowercase()
            
            // Ignore anything that's not a supported config type
            if (!supportedTypes.contains(type)) {
                continue
            }
            
            val tag = ep.optString("tag")
            if (tag != "warp-endpoint" && tag != "warp-out") {
                cleanEndpoints.put(ep)
            }
        }
        
        if (settings.vpnMode == "ai_bypass" && settings.warpProtocol != "masque" && settings.warpPrivateKey.isNotEmpty()) {
            val warpEndpoint = JSONObject().apply {
                put("type", "wireguard")
                put("tag", "warp-endpoint")
                put("system", false)
                put("mtu", settings.vpnMtu.coerceAtMost(1280))
                
                val ipAddress = settings.warpIpAddress.ifEmpty { "172.16.0.2/32" }
                val formattedIp = when {
                    ipAddress.contains("/") -> ipAddress
                    ipAddress.contains(":") -> "$ipAddress/128"
                    else -> "$ipAddress/32"
                }
                put("address", JSONArray().apply {
                    put(formattedIp)
                    put("fd00:0005:9c40:a1f2:0000:0000:0000:0001/128")
                })
                
                put("private_key", settings.warpPrivateKey)
                
                val detourVal = settings.warpDetourMode
                if (detourVal.isNotEmpty() && detourVal != "direct") {
                    put("detour", detourVal)
                }
                
                val portVal = settings.warpPort.ifEmpty { "2408" }.toIntOrNull() ?: 2408
                val peerIp = settings.warpPeerIp.ifEmpty { "engage.cloudflareclient.com" }
                
                put("peers", JSONArray().apply {
                    put(JSONObject().apply {
                        put("address", peerIp)
                        put("port", portVal)
                        put("public_key", "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=")
                        put("allowed_ips", JSONArray().apply {
                            put("0.0.0.0/0")
                            put("::/0")
                        })
                        put("persistent_keepalive_interval", 30)
                    })
                })
            }
            cleanEndpoints.put(warpEndpoint)
        }
        
        for (i in 0 until cleanEndpoints.length()) {
            val ep = cleanEndpoints.optJSONObject(i) ?: continue
            if (ep.optString("detour") == "direct") {
                ep.remove("detour")
            }
        }
        
        if (cleanEndpoints.length() > 0) {
            config.put("endpoints", cleanEndpoints)
        } else {
            config.remove("endpoints")
        }
    }

    private fun convertWireGuardOutboundToEndpoint(out: JSONObject): JSONObject {
        val rawTag = out.optString("tag")
        val tag = if (rawTag == "proxy" || rawTag.isEmpty()) "warp-endpoint" else rawTag
        val settings = out.optJSONObject("settings")
        val streamSettings = out.optJSONObject("streamSettings")
        val detourFromStream = streamSettings?.optJSONObject("sockopt")?.optString("dialerProxy")
        
        val privateKey = out.optString("private_key").ifEmpty {
            out.optString("privateKey").ifEmpty {
                settings?.optString("secretKey")?.ifEmpty {
                    settings.optString("secret_key")
                } ?: ""
            }
        }
        
        val mtuVal = if (out.has("mtu")) out.opt("mtu") else settings?.opt("mtu")
        val detourVal = out.optString("detour").ifEmpty { detourFromStream ?: "" }

        return JSONObject().apply {
            put("type", "wireguard")
            put("tag", tag)
            put("system", false)
            
            val addrObj = out.opt("address") ?: settings?.opt("address")
            if (addrObj != null) {
                val cleanArray = JSONArray()
                if (addrObj is JSONArray) {
                    for (k in 0 until addrObj.length()) {
                        val a = addrObj.optString(k, "")
                        if (a.isNotEmpty()) {
                            if (a.contains("/")) {
                                cleanArray.put(a)
                            } else {
                                if (a.contains(":")) {
                                    cleanArray.put("$a/128")
                                } else {
                                    cleanArray.put("$a/32")
                                }
                            }
                        }
                    }
                } else {
                    val addrStr = addrObj.toString()
                    addrStr.split(",").forEach { a ->
                        val trimmed = a.trim()
                        if (trimmed.isNotEmpty()) {
                            if (trimmed.contains("/")) {
                                cleanArray.put(trimmed)
                            } else {
                                if (trimmed.contains(":")) {
                                    cleanArray.put("$trimmed/128")
                                } else {
                                    cleanArray.put("$trimmed/32")
                                }
                            }
                        }
                    }
                }
                put("address", cleanArray)
            }
            
            if (privateKey.isNotEmpty()) put("private_key", privateKey)
            if (mtuVal != null) put("mtu", mtuVal)
            if (detourVal.isNotEmpty() && detourVal != "direct") put("detour", detourVal)
            
            val peers = out.optJSONArray("peers") ?: settings?.optJSONArray("peers")
            if (peers != null) {
                val newPeers = JSONArray()
                for (j in 0 until peers.length()) {
                    val peer = peers.optJSONObject(j) ?: continue
                    val newPeer = JSONObject().apply {
                        var pAddr = peer.optString("server").ifEmpty { peer.optString("address") }
                        if (pAddr.isEmpty() && peer.has("endpoint")) {
                            val epStr = peer.optString("endpoint")
                            pAddr = epStr.substringBefore(":")
                            val epPort = epStr.substringAfter(":", "2408").toIntOrNull() ?: 2408
                            put("port", epPort)
                        }
                        if (pAddr.isNotEmpty()) put("address", pAddr)
                        
                        if (peer.has("server_port")) put("port", peer.get("server_port"))
                        else if (peer.has("port")) put("port", peer.get("port"))
                        
                        val pubKey = peer.optString("public_key").ifEmpty { peer.optString("publicKey") }
                        if (pubKey.isNotEmpty()) put("public_key", pubKey)
                        
                        val psk = peer.optString("pre_shared_key").ifEmpty { peer.optString("preshared_key") }
                        if (psk.isNotEmpty()) put("pre_shared_key", psk)
                        
                        if (peer.has("allowed_ips")) put("allowed_ips", peer.get("allowed_ips"))
                        
                        val keepAlive = peer.opt("persistent_keepalive_interval") ?: peer.opt("keepAlive")
                        if (keepAlive != null) put("persistent_keepalive_interval", keepAlive)
                        // Omit reserved to prevent unmarshal crashes
                    }
                    newPeers.put(newPeer)
                }
                put("peers", newPeers)
            }
            
            val amneziaObj = out.optJSONObject("amnezia")
            if (amneziaObj != null) {
                val supportedAwgKeys = listOf(
                    "jc", "jmin", "jmax", "s1", "s2", "s3", "s4",
                    "h1", "h2", "h3", "h4", "i1", "i2", "i3", "i4", "i5",
                    "id", "ip", "ib"
                )
                for (key in supportedAwgKeys) {
                    if (amneziaObj.has(key)) {
                        put(key, amneziaObj.get(key))
                    }
                }
            }
        }
    }

    private fun migrateWireGuardToEndpoints(config: JSONObject) {
        val outbounds = config.optJSONArray("outbounds") ?: return
        val endpoints = config.optJSONArray("endpoints") ?: JSONArray().also { config.put("endpoints", it) }
        
        val supportedAwgKeys = listOf(
            "jc", "jmin", "jmax", "s1", "s2", "s3", "s4",
            "h1", "h2", "h3", "h4", "i1", "i2", "i3", "i4", "i5",
            "id", "ip", "ib"
        )
        // Sanitize any existing endpoints in config (e.g. remove "reserved" from peers, flatten "amnezia")
        for (i in 0 until endpoints.length()) {
            val ep = endpoints.optJSONObject(i) ?: continue
            val epAmnezia = ep.optJSONObject("amnezia")
            if (epAmnezia != null) {
                for (key in supportedAwgKeys) {
                    if (epAmnezia.has(key) && !ep.has(key)) {
                        ep.put(key, epAmnezia.get(key))
                    }
                }
                ep.remove("amnezia")
            }
            val epPeers = ep.optJSONArray("peers") ?: continue
            for (j in 0 until epPeers.length()) {
                val p = epPeers.optJSONObject(j) ?: continue
                p.remove("reserved")
            }
        }
        
        var cleanOutbounds = JSONArray()
        val endpointTagsAdded = mutableListOf<String>()

        for (i in 0 until outbounds.length()) {
            val out = outbounds.optJSONObject(i) ?: continue
            val type = out.optString("type", out.optString("protocol")).lowercase()
            if (type == "wireguard" || type == "amneziawg") {
                val ep = convertWireGuardOutboundToEndpoint(out)
                val tag = ep.getString("tag")
                endpointTagsAdded.add(tag)
                endpoints.put(ep)

                // Append any extra_endpoints (detour dependencies) after converting
                val extraEps = out.optJSONArray("extra_endpoints")
                if (extraEps != null) {
                    for (k in 0 until extraEps.length()) {
                        val rawExtra = extraEps.optJSONObject(k) ?: continue
                        val convertedExtra = convertWireGuardOutboundToEndpoint(rawExtra)
                        endpoints.put(convertedExtra)
                    }
                }
            } else {
                cleanOutbounds.put(out)
            }
        }

        if (endpointTagsAdded.isNotEmpty()) {
            val allDetourTargets = mutableSetOf<String>()
            for (i in 0 until endpoints.length()) {
                val ep = endpoints.optJSONObject(i) ?: continue
                val d = ep.optString("detour")
                if (d.isNotEmpty()) {
                    allDetourTargets.add(d)
                }
            }
            val entryEndpointTags = endpointTagsAdded.filter { !allDetourTargets.contains(it) }.ifEmpty { endpointTagsAdded }

            var proxySelector: JSONObject? = null
            for (i in 0 until cleanOutbounds.length()) {
                val out = cleanOutbounds.optJSONObject(i) ?: continue
                if (out.optString("tag") == "proxy") {
                    proxySelector = out
                    break
                }
            }
            if (proxySelector != null) {
                proxySelector.put("outbounds", JSONArray(entryEndpointTags))
            } else {
                val selector = JSONObject().apply {
                    put("type", "selector")
                    put("tag", "proxy")
                    put("outbounds", JSONArray(entryEndpointTags))
                }
                val newOutbounds = JSONArray()
                newOutbounds.put(selector)
                for (i in 0 until cleanOutbounds.length()) {
                    newOutbounds.put(cleanOutbounds.get(i))
                }
                cleanOutbounds = newOutbounds
            }
        }
        
        config.put("outbounds", cleanOutbounds)
        if (endpoints.length() > 0) {
            config.put("endpoints", endpoints)
        } else {
            config.remove("endpoints")
        }
    }

    private fun buildDefaultSkeleton(settings: InjectorSettings): JSONObject {
        return JSONObject().apply {
            put("log", JSONObject().apply {
                put("level", if (settings.enableDebugLogging) "debug" else "info")
                put("timestamp", true)
            })
            put("outbounds", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "direct")
                    put("tag", "proxy") // Fallback direct outbound labeled as proxy
                })
            })
            put("experimental", JSONObject().apply {
                put("cache_file", JSONObject().apply {
                    put("enabled", true)
                    put("store_dns", true)
                })
            })
        }
    }

    private fun buildConfigFromUri(uriStr: String, settings: InjectorSettings): JSONObject {
        val config = buildDefaultSkeleton(settings)
        val outbounds = config.getJSONArray("outbounds")
        try {
            val lines = uriStr.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size > 1 && !uriStr.contains("[Interface]")) {
                val proxyOutbounds = JSONArray()
                val proxyTags = mutableListOf<String>()
                for (i in lines.indices) {
                    val line = lines[i]
                    if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
                    val tag = "proxy-${i + 1}"
                    try {
                        val outbound = parseOutboundFromUri(line, tag)
                        proxyOutbounds.put(outbound)
                        proxyTags.add(tag)
                    } catch (e: IllegalArgumentException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                if (proxyTags.isNotEmpty()) {
                    val selector = JSONObject().apply {
                        put("type", "selector")
                        put("tag", "proxy")
                        put("outbounds", JSONArray(proxyTags))
                    }
                    outbounds.put(selector)
                    for (k in 0 until proxyOutbounds.length()) {
                        outbounds.put(proxyOutbounds.getJSONObject(k))
                    }
                } else {
                    val outbound = parseOutboundFromUri(lines[0], "proxy")
                    outbounds.put(0, outbound)
                }
            } else {
                val outbound = parseOutboundFromUri(uriStr, "proxy")
                outbounds.put(0, outbound)
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return config
    }

    private fun parseOutboundFromUri(uriStr: String, defaultTag: String): JSONObject {
        val trimmed = uriStr.trim()
        if (trimmed.startsWith("client") || trimmed.contains("dev tun") || trimmed.startsWith("openvpn://") || trimmed.startsWith("ovpn://")) {
            throw IllegalArgumentException("OpenVPN is not supported")
        }
        val outbound = JSONObject()
        try {
            outbound.put("tag", defaultTag)
            outbound.put("_original_link", uriStr)

            val fragmentIdx = trimmed.indexOf("#")
            val name = if (fragmentIdx >= 0) {
                URLDecoder.decode(trimmed.substring(fragmentIdx + 1), "UTF-8")
            } else {
                "proxy"
            }
            
            val rest = if (fragmentIdx >= 0) trimmed.substring(0, fragmentIdx) else trimmed
            val schemeIdx = rest.indexOf("://")
            if (schemeIdx < 0) {
                if (trimmed.contains("[Interface]") && trimmed.contains("[Peer]")) {
                    return parseWireGuardConf(trimmed, defaultTag)
                }
                return outbound
            }
            val scheme = rest.substring(0, schemeIdx).lowercase()
            
            val content = rest.substring(schemeIdx + 3)
            val queryIdx = content.indexOf("?")
            val mainPart = if (queryIdx >= 0) content.substring(0, queryIdx) else content
            val queryPart = if (queryIdx >= 0) content.substring(queryIdx + 1) else ""
            
            val atIdx = mainPart.indexOf("@")
            val userInfoRaw = if (atIdx >= 0) mainPart.substring(0, atIdx) else ""
            val userInfo = try { URLDecoder.decode(userInfoRaw.replace("+", "%2B"), "UTF-8") } catch (e: Exception) { userInfoRaw }
            val serverPart = if (atIdx >= 0) mainPart.substring(atIdx + 1) else mainPart
            
            val colonIdx = serverPart.lastIndexOf(":")
            val host = if (colonIdx >= 0) serverPart.substring(0, colonIdx) else serverPart
            val portStr = if (colonIdx >= 0) serverPart.substring(colonIdx + 1) else "443"
            val port = portStr.toIntOrNull() ?: 443
            
            val queryParams = parseQueryParams(queryPart)

            if (scheme == "vless") {
                outbound.put("type", "vless")
                outbound.put("uuid", userInfo)
                outbound.put("server", host)
                outbound.put("server_port", port)
                outbound.put("packet_encoding", "xudp")

                val encryption = queryParams["encryption"]
                if (encryption != null && encryption.isNotEmpty()) {
                    outbound.put("encryption", encryption)
                }

                val security = queryParams["security"]?.lowercase()
                val isReality = security == "reality"

                // Flow control (only allowed for standard TCP transport in sing-box)
                // headerType=http is a legacy obfuscation that Reality ignores,
                // so we skip flow injection when headerType=http to match original behavior.
                val type = queryParams["type"]
                val headerType = queryParams["headerType"] ?: queryParams["header_type"]
                val isStandardTcp = (type == null || type.equals("tcp", ignoreCase = true)) && headerType != "http"
                if (isStandardTcp) {
                    val flow = queryParams["flow"]
                    if (flow != null && flow.isNotEmpty() && flow != "none") {
                        outbound.put("flow", flow)
                    }
                }

                // TLS
                val isTlsOrReality = security != "none" && (security == "tls" || isReality || queryParams["tls"] == "true" || queryParams["tls"] == "1" || ((port == 443 || port == 8443) && headerType != "http"))
                val isObfuscatedHttp = (type == null || type.equals("tcp", ignoreCase = true)) && headerType == "http" && !isTlsOrReality
                val hasTls = isTlsOrReality && !isObfuscatedHttp
                if (hasTls) {
                    val tls = JSONObject()
                    tls.put("enabled", true)
                    
                    val sni = queryParams["sni"] ?: queryParams["serverName"] ?: queryParams["server_name"] ?: queryParams["host"]
                    if (sni != null && sni.isNotEmpty()) {
                        tls.put("server_name", sni)
                    }

                    val rawFp = queryParams["fp"] ?: queryParams["fingerprint"]
                    val fingerprint = if (!rawFp.isNullOrEmpty()) rawFp else "chrome"

                    val utls = JSONObject()
                    utls.put("enabled", true)
                    utls.put("fingerprint", fingerprint)
                    tls.put("utls", utls)

                    if (isReality) {
                        val reality = JSONObject()
                        reality.put("enabled", true)
                        val pbk = (queryParams["pbk"] ?: queryParams["publicKey"] ?: queryParams["public_key"])?.trim()
                        if (!pbk.isNullOrEmpty()) {
                            reality.put("public_key", pbk)
                        }
                        val sid = (queryParams["sid"] ?: queryParams["shortId"] ?: queryParams["short_id"] ?: "").trim().lowercase()
                        reality.put("short_id", sid)
                        tls.put("reality", reality)
                        tls.remove("alpn")
                    } else {
                        val alpnVal = queryParams["alpn"]
                        if (!alpnVal.isNullOrEmpty()) {
                            val alpnList = alpnVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            if (alpnList.isNotEmpty()) {
                                tls.put("alpn", JSONArray(alpnList))
                            }
                        }
                    }
                    outbound.put("tls", tls)
                }

                // Transport
                injectTransport(outbound, queryParams, host)
            } else if (scheme == "trojan") {
                outbound.put("type", "trojan")
                outbound.put("password", userInfo)
                outbound.put("server", host)
                outbound.put("server_port", port)

                val security = queryParams["security"]?.lowercase()
                val isReality = security == "reality"

                val tls = JSONObject()
                tls.put("enabled", true)
                val sni = queryParams["sni"] ?: queryParams["serverName"] ?: queryParams["server_name"] ?: queryParams["host"]
                if (sni != null && sni.isNotEmpty()) {
                    tls.put("server_name", sni)
                }

                val rawFp = queryParams["fp"] ?: queryParams["fingerprint"]
                val fingerprint = if (!rawFp.isNullOrEmpty()) rawFp else "chrome"

                val utls = JSONObject()
                utls.put("enabled", true)
                utls.put("fingerprint", fingerprint)
                tls.put("utls", utls)

                if (isReality) {
                    val reality = JSONObject()
                    reality.put("enabled", true)
                    val pbk = (queryParams["pbk"] ?: queryParams["publicKey"] ?: queryParams["public_key"])?.trim()
                    if (!pbk.isNullOrEmpty()) {
                        reality.put("public_key", pbk)
                    }
                    val sid = (queryParams["sid"] ?: queryParams["shortId"] ?: queryParams["short_id"] ?: "").trim().lowercase()
                    reality.put("short_id", sid)
                    tls.put("reality", reality)
                    tls.remove("alpn")
                } else {
                    val alpnVal = queryParams["alpn"]
                    if (!alpnVal.isNullOrEmpty()) {
                        val alpnList = alpnVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        if (alpnList.isNotEmpty()) {
                            tls.put("alpn", JSONArray(alpnList))
                        }
                    }
                }
                outbound.put("tls", tls)

                // Transport
                injectTransport(outbound, queryParams, host)
            } else if (scheme == "ss") {
                outbound.put("type", "shadowsocks")
                // Shadowsocks format: ss://base64(method:password)@host:port or ss://base64(method:password@host:port)
                if (userInfo.isEmpty()) {
                    // Modern format base64
                    val decoded = String(Base64.decode(mainPart, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), StandardCharsets.UTF_8)
                    if (decoded.contains("@")) {
                        val parts = decoded.split("@")
                        val creds = parts[0].split(":")
                        outbound.put("method", creds[0])
                        outbound.put("password", creds[1])
                        
                        val serverParts = parts[1].split(":")
                        outbound.put("server", serverParts[0])
                        outbound.put("server_port", serverParts[1].toInt())
                    }
                } else {
                    // Classic format
                    val decodedCreds = if (userInfo.contains(":")) {
                        userInfo
                    } else {
                        String(Base64.decode(userInfo, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), StandardCharsets.UTF_8)
                    }
                    val creds = decodedCreds.split(":")
                    outbound.put("method", creds[0])
                    outbound.put("password", creds[1])
                    outbound.put("server", host)
                    outbound.put("server_port", port)
                }
            } else if (scheme == "socks" || scheme == "socks5") {
                outbound.put("type", "socks")
                outbound.put("server", host)
                outbound.put("server_port", port)
                if (userInfo.isNotEmpty()) {
                    val creds = userInfo.split(":")
                    outbound.put("username", creds[0])
                    if (creds.size > 1) {
                        outbound.put("password", creds[1])
                    }
                }
            } else if (scheme == "http" || scheme == "https") {
                outbound.put("type", "http")
                outbound.put("server", host)
                outbound.put("server_port", port)
                if (userInfo.isNotEmpty()) {
                    val creds = userInfo.split(":")
                    outbound.put("username", creds[0])
                    if (creds.size > 1) {
                        outbound.put("password", creds[1])
                    }
                }
                if (scheme == "https") {
                    val tls = JSONObject().apply {
                        put("enabled", true)
                        queryParams["sni"]?.let { put("server_name", it) } ?: put("server_name", host)
                    }
                    outbound.put("tls", tls)
                }
            } else if (scheme == "vmess") {
                val decoded = tryBase64Decode(mainPart)
                if (decoded != null && decoded.startsWith("{")) {
                    val vmessJson = JSONObject(decoded)
                    val add = vmessJson.optString("add")
                    val portVal = vmessJson.opt("port")
                    val port = when (portVal) {
                        is Number -> portVal.toInt()
                        is String -> portVal.toIntOrNull() ?: 443
                        else -> 443
                    }
                    val id = vmessJson.optString("id")
                    val aidVal = vmessJson.opt("aid")
                    val aid = when (aidVal) {
                        is Number -> aidVal.toInt()
                        is String -> aidVal.toIntOrNull() ?: 0
                        else -> 0
                    }
                    val scy = vmessJson.optString("scy", "auto")
                    val net = vmessJson.optString("net").lowercase()
                    val host = vmessJson.optString("host")
                    val path = vmessJson.optString("path")
                    val tlsVal = vmessJson.optString("tls").lowercase()
                    val sni = vmessJson.optString("sni")

                    outbound.put("type", "vmess")
                    outbound.put("server", add)
                    outbound.put("server_port", port)
                    outbound.put("uuid", id)
                    outbound.put("security", if (scy.isEmpty()) "auto" else scy)
                    outbound.put("alter_id", aid)
                    outbound.put("packet_encoding", "xudp")

                    val hasTls = tlsVal == "tls" || tlsVal == "true" || tlsVal == "1" || sni.isNotEmpty()
                    if (hasTls) {
                        val tls = JSONObject()
                        tls.put("enabled", true)
                        if (sni.isNotEmpty()) {
                            tls.put("server_name", sni)
                        } else if (host.isNotEmpty() && net != "tcp") {
                            tls.put("server_name", host)
                        }

                        val utls = JSONObject()
                        utls.put("enabled", true)
                        utls.put("fingerprint", "chrome")
                        tls.put("utls", utls)

                        val alpnVal = vmessJson.optString("alpn")
                        if (alpnVal.isNotEmpty()) {
                            val alpnList = alpnVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            if (alpnList.isNotEmpty()) {
                                tls.put("alpn", JSONArray(alpnList))
                            }
                        }
                        outbound.put("tls", tls)
                    }

                    if (net == "ws" || net == "grpc" || net == "httpupgrade" || net == "kcp" || net == "mkcp" || net == "h2" || net == "http" || net == "xhttp") {
                        val transport = JSONObject()
                        val transType = if (net == "h2") "http" else net
                        transport.put("type", transType)

                        val fallbackHost = if (host.isNotEmpty()) host else add
                        if (net == "ws") {
                            transport.put("path", if (path.startsWith("/")) path else "/$path")
                            if (fallbackHost.isNotEmpty()) {
                                val headers = JSONObject()
                                headers.put("Host", fallbackHost)
                                transport.put("headers", headers)
                            }
                        } else if (net == "grpc") {
                            transport.put("service_name", path)
                            transport.put("idle_timeout", "15s")
                            transport.put("ping_timeout", "15s")
                        } else if (net == "httpupgrade" || net == "http" || net == "h2") {
                            transport.put("path", if (path.startsWith("/")) path else "/$path")
                            if (fallbackHost.isNotEmpty()) {
                                if (net == "http" || net == "h2") {
                                    val hostArray = JSONArray()
                                    hostArray.put(fallbackHost)
                                    transport.put("host", hostArray)
                                    transport.put("idle_timeout", "15s")
                                    transport.put("ping_timeout", "15s")
                                } else {
                                    transport.put("host", fallbackHost)
                                }
                                val headers = JSONObject()
                                headers.put("Host", fallbackHost)
                                transport.put("headers", headers)
                            }
                        } else if (net == "xhttp") {
                            transport.put("path", if (path.startsWith("/")) path else "/$path")
                            if (fallbackHost.isNotEmpty()) {
                                transport.put("host", fallbackHost)
                            }
                            val modeVal = vmessJson.optString("mode")
                            if (modeVal.isNotEmpty()) {
                                transport.put("mode", modeVal)
                            }
                            val xPaddingBytes = if (vmessJson.has("x_padding_bytes")) {
                                vmessJson.optString("x_padding_bytes")
                            } else if (vmessJson.has("xPaddingBytes")) {
                                vmessJson.optString("xPaddingBytes")
                            } else {
                                ""
                            }
                            if (xPaddingBytes.isNotEmpty()) {
                                transport.put("x_padding_bytes", xPaddingBytes)
                            }
                        }
                        outbound.put("transport", transport)
                    }
                } else {
                    outbound.put("type", "vmess")
                    outbound.put("uuid", userInfo)
                    outbound.put("server", host)
                    outbound.put("server_port", port)
                    outbound.put("security", queryParams["scy"] ?: "auto")
                    outbound.put("alter_id", queryParams["aid"]?.toIntOrNull() ?: 0)
                    outbound.put("packet_encoding", "xudp")

                    val security = queryParams["security"]?.lowercase()
                    val hasTls = security == "tls" || queryParams["tls"] == "true" || queryParams["tls"] == "1"
                    if (hasTls) {
                        val tls = JSONObject()
                        tls.put("enabled", true)
                        queryParams["sni"]?.let { tls.put("server_name", it) }
                        val utls = JSONObject().apply {
                            put("enabled", true)
                            put("fingerprint", queryParams["fp"] ?: "chrome")
                        }
                        tls.put("utls", utls)
                        outbound.put("tls", tls)
                    }
                    injectTransport(outbound, queryParams, host)
                }
            } else if (scheme == "hysteria2" || scheme == "hy2") {
                outbound.put("type", "hysteria2")
                outbound.put("password", userInfo)
                outbound.put("server", host)
                outbound.put("server_port", port)

                val tls = JSONObject()
                tls.put("enabled", true)

                val sni = queryParams["sni"] ?: queryParams["peer"] ?: host
                if (sni.isNotEmpty()) {
                    tls.put("server_name", sni)
                }

                val insecure = queryParams["insecure"] == "1" || queryParams["insecure"] == "true" || queryParams["allowInsecure"] == "1" || queryParams["allowInsecure"] == "true"
                tls.put("insecure", insecure)

                val alpnVal = queryParams["alpn"]
                if (alpnVal != null && alpnVal.isNotEmpty()) {
                    val alpnList = alpnVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    tls.put("alpn", JSONArray(alpnList))
                }

                val pinSha256 = queryParams["pinSHA256"] ?: queryParams["pin_sha256"]
                if (pinSha256 != null && pinSha256.isNotEmpty()) {
                    tls.put("pin_sha256", JSONArray(listOf(pinSha256)))
                }

                outbound.put("tls", tls)

                val upStr = queryParams["up"] ?: queryParams["up_mbps"]
                if (upStr != null && upStr.isNotEmpty()) {
                    val upClean = upStr.filter { it.isDigit() }.toIntOrNull()
                    if (upClean != null) {
                        outbound.put("up_mbps", upClean)
                    }
                }
                val downStr = queryParams["down"] ?: queryParams["down_mbps"]
                if (downStr != null && downStr.isNotEmpty()) {
                    val downClean = downStr.filter { it.isDigit() }.toIntOrNull()
                    if (downClean != null) {
                        outbound.put("down_mbps", downClean)
                    }
                }

                val obfsType = queryParams["obfs"] ?: queryParams["obfs.type"] ?: queryParams["obfs_type"] ?: if (!queryParams["obfs-password"].isNullOrEmpty() || !queryParams["obfs_password"].isNullOrEmpty()) "salamander" else null
                val obfsPassword = queryParams["obfs-password"] ?: queryParams["obfs.password"] ?: queryParams["obfs_password"] ?: ""
                if (obfsType != null && obfsType.isNotEmpty() && obfsType != "none") {
                    val obfsObj = JSONObject()
                    obfsObj.put("type", obfsType)
                    if (obfsPassword.isNotEmpty()) {
                        obfsObj.put("password", obfsPassword)
                    }
                    outbound.put("obfs", obfsObj)
                }
            } else if (scheme == "tuic") {
                outbound.put("type", "tuic")

                if (userInfo.contains(":")) {
                    val parts = userInfo.split(":")
                    outbound.put("uuid", parts[0])
                    outbound.put("password", parts[1])
                } else {
                    outbound.put("uuid", userInfo)
                    queryParams["pass"]?.let { outbound.put("password", it) }
                    queryParams["password"]?.let { outbound.put("password", it) }
                }

                outbound.put("server", host)
                outbound.put("server_port", port)

                val tls = JSONObject()
                tls.put("enabled", true)

                val sni = queryParams["sni"] ?: queryParams["peer"] ?: host
                if (sni.isNotEmpty()) {
                    tls.put("server_name", sni)
                }

                val insecure = queryParams["insecure"] == "1" || queryParams["insecure"] == "true" || queryParams["allowInsecure"] == "1" || queryParams["allowInsecure"] == "true"
                tls.put("insecure", insecure)

                val alpnVal = queryParams["alpn"]
                if (alpnVal != null && alpnVal.isNotEmpty()) {
                    val alpnList = alpnVal.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    tls.put("alpn", JSONArray(alpnList))
                }

                val pinSha256 = queryParams["pinSHA256"] ?: queryParams["pin_sha256"]
                if (pinSha256 != null && pinSha256.isNotEmpty()) {
                    tls.put("pin_sha256", JSONArray(listOf(pinSha256)))
                }

                outbound.put("tls", tls)

                val cc = queryParams["congestion_control"] ?: queryParams["congestionControl"] ?: queryParams["cc"]
                if (cc != null && cc.isNotEmpty()) {
                    outbound.put("congestion_control", cc)
                }

                val urm = queryParams["udp_relay_mode"] ?: queryParams["udpRelayMode"]
                if (urm != null && urm.isNotEmpty()) {
                    outbound.put("udp_relay_mode", urm)
                }

                val zr = queryParams["zero_rtt_handshake"] ?: queryParams["zeroRttHandshake"] ?: queryParams["zero_rtt"] ?: queryParams["zeroRtt"]
                if (zr != null && zr.isNotEmpty()) {
                    val zrBool = zr == "1" || zr == "true"
                    outbound.put("zero_rtt_handshake", zrBool)
                }

                val hb = queryParams["heartbeat"] ?: queryParams["heartbeat_interval"]
                if (hb != null && hb.isNotEmpty()) {
                    val hbStr = if (hb.endsWith("s") || hb.endsWith("ms")) hb else "${hb}s"
                    outbound.put("heartbeat", hbStr)
                }
            } else if (scheme == "masque") {
                outbound.put("type", "masque")
                val useHttp2 = queryParams["use_http2"] == "1" || queryParams["use_http2"] == "true"
                val vhttp = queryParams["vhttp"] ?: if (useHttp2) "h2" else "h3"
                outbound.put("vhttp", vhttp)

                val privateKey = queryParams["private_key"] ?: queryParams["pk"] ?: userInfo
                if (privateKey.isNotEmpty()) outbound.put("private_key", privateKey)
                val publicKey = queryParams["public_key"] ?: queryParams["peer_public_key"] ?: ""
                if (publicKey.isNotEmpty()) outbound.put("public_key", publicKey)
                queryParams["ip"]?.takeIf { it.isNotEmpty() }?.let { outbound.put("ip", it) }
                queryParams["ipv6"]?.takeIf { it.isNotEmpty() }?.let { outbound.put("ipv6", it) }
                queryParams["uri"]?.takeIf { it.isNotEmpty() }?.let { outbound.put("uri", it) }
                queryParams["mtu"]?.toIntOrNull()?.let { outbound.put("mtu", it) }

                val sni = queryParams["sni"] ?: queryParams["server_name"] ?: ""
                val insecure = queryParams["insecure"] == "1" || queryParams["insecure"] == "true"
                if (sni.isNotEmpty() || insecure) {
                    outbound.put("tls", JSONObject().apply {
                        put("enabled", true)
                        if (sni.isNotEmpty()) put("server_name", sni)
                        if (insecure) put("insecure", true)
                    })
                }
                val keepalive = queryParams["keep_alive_period"] ?: queryParams["udp_keepalive_period"] ?: "30s"
                if (keepalive.isNotEmpty()) outbound.put("keep_alive_period", keepalive)
                if (host.isNotEmpty()) outbound.put("server", host)
                outbound.put("server_port", if (port in 1..65535) port else 443)
            } else if (scheme == "wireguard" || scheme == "awg" || scheme == "amneziawg") {
                val isAmnezia = scheme == "awg" || scheme == "amneziawg"
                val configText = queryParams["config"]?.let { tryBase64Decode(it) } ?: ""
                if (configText.isNotEmpty()) {
                    val wgOutbound = parseWireGuardConf(configText, defaultTag)
                    if (isAmnezia) {
                        wgOutbound.put("type", "amneziawg")
                    }
                    wgOutbound.keys().forEach { key ->
                        outbound.put(key, wgOutbound.get(key))
                    }
                } else {
                    outbound.put("type", if (isAmnezia) "amneziawg" else "wireguard")
                    outbound.put("private_key", userInfo)
                    outbound.put("mtu", queryParams["mtu"]?.toIntOrNull() ?: 1400)
                    
                    val addressStr = queryParams["address"] ?: queryParams["ip"] ?: "10.0.0.2/32"
                    val addressArray = JSONArray()
                    addressStr.split(",").forEach { addr ->
                        val trimmedAddr = addr.trim()
                        if (trimmedAddr.isNotEmpty()) {
                            if (trimmedAddr.contains("/")) {
                                addressArray.put(trimmedAddr)
                            } else if (trimmedAddr.contains(":")) {
                                addressArray.put("$trimmedAddr/128")
                            } else {
                                addressArray.put("$trimmedAddr/32")
                            }
                        }
                    }
                    outbound.put("address", addressArray)

                    val peer = JSONObject().apply {
                        put("server", host)
                        put("server_port", port)
                        put("public_key", queryParams["public_key"] ?: queryParams["publickey"] ?: queryParams["pk"] ?: "")
                        queryParams["preshared_key"]?.let { put("pre_shared_key", it) }
                        queryParams["psk"]?.let { put("pre_shared_key", it) }
                        
                        val allowedIps = queryParams["allowed_ips"] ?: "0.0.0.0/0"
                        val allowedIpsArray = JSONArray()
                        allowedIps.split(",").forEach { ip ->
                            val trimmedIp = ip.trim()
                            if (trimmedIp.isNotEmpty()) {
                                if (trimmedIp.contains("/")) {
                                    allowedIpsArray.put(trimmedIp)
                                } else if (trimmedIp.contains(":")) {
                                    allowedIpsArray.put("$trimmedIp/128")
                                } else {
                                    allowedIpsArray.put("$trimmedIp/32")
                                }
                            }
                        }
                        put("allowed_ips", allowedIpsArray)
                        
                        val keepalive = queryParams["keepalive"] ?: queryParams["persistent_keepalive"]
                        keepalive?.toIntOrNull()?.let { put("persistent_keepalive_interval", it) }
                    }
                    outbound.put("peers", JSONArray().apply { put(peer) })

                    val hasAmnezia = queryParams.containsKey("jc") || queryParams.containsKey("jmin") || 
                                     queryParams.containsKey("jmax") || queryParams.containsKey("s1") || 
                                     queryParams.containsKey("s2") || queryParams.containsKey("s3") || 
                                     queryParams.containsKey("s4") || queryParams.containsKey("h1") || 
                                     queryParams.containsKey("h2") || queryParams.containsKey("h3") || 
                                     queryParams.containsKey("h4") || queryParams.containsKey("i1") ||
                                     queryParams.containsKey("i2") || queryParams.containsKey("i3") ||
                                     queryParams.containsKey("i4") || queryParams.containsKey("i5") ||
                                     queryParams.containsKey("j1") || queryParams.containsKey("j2") ||
                                     queryParams.containsKey("j3") || queryParams.containsKey("itime")
                    if (hasAmnezia) {
                        val amnezia = JSONObject().apply {
                            queryParams["jc"]?.toIntOrNull()?.let { put("jc", it) }
                            queryParams["jmin"]?.toIntOrNull()?.let { put("jmin", it) }
                            queryParams["jmax"]?.toIntOrNull()?.let { put("jmax", it) }
                            queryParams["s1"]?.toIntOrNull()?.let { put("s1", it) }
                            queryParams["s2"]?.toIntOrNull()?.let { put("s2", it) }
                            queryParams["s3"]?.toIntOrNull()?.let { put("s3", it) }
                            queryParams["s4"]?.toIntOrNull()?.let { put("s4", it) }
                            queryParams["h1"]?.toLongOrNull()?.let { put("h1", it) }
                            queryParams["h2"]?.toLongOrNull()?.let { put("h2", it) }
                            queryParams["h3"]?.toLongOrNull()?.let { put("h3", it) }
                            queryParams["h4"]?.toLongOrNull()?.let { put("h4", it) }
                            queryParams["i1"]?.let { put("i1", it) }
                            queryParams["i2"]?.let { put("i2", it) }
                            queryParams["i3"]?.let { put("i3", it) }
                            queryParams["i4"]?.let { put("i4", it) }
                            queryParams["i5"]?.let { put("i5", it) }
                            queryParams["j1"]?.let { put("j1", it) }
                            queryParams["j2"]?.let { put("j2", it) }
                            queryParams["j3"]?.let { put("j3", it) }
                            queryParams["itime"]?.toLongOrNull()?.let { put("itime", it) }
                        }
                        outbound.put("amnezia", amnezia)
                    }
                }
            } else if (scheme == "openvpn" || scheme == "ovpn") {
                throw IllegalArgumentException("OpenVPN is not supported")
            } else if (scheme == "mieru") {
                outbound.put("type", "mieru")
                outbound.put("server", host)
                outbound.put("server_port", port)
                if (userInfo.contains(":")) {
                    val parts = userInfo.split(":")
                    outbound.put("username", parts[0])
                    outbound.put("password", parts[1])
                }
                val serverPorts = queryParams["ports"] ?: queryParams["server_ports"]
                if (serverPorts != null && serverPorts.isNotEmpty()) {
                    val portsArray = JSONArray()
                    serverPorts.split(",").forEach { portsArray.put(it.trim()) }
                    outbound.put("server_ports", portsArray)
                }
                outbound.put("transport", queryParams["transport"] ?: "tcp")
                outbound.put("multiplexing", queryParams["multiplexing"] ?: "multiplexing")
                outbound.put("traffic_pattern", queryParams["traffic_pattern"] ?: "heavy")
            } else if (scheme == "ssr") {
                outbound.put("type", "shadowsocksr")
                val decoded = tryBase64Decode(content)
                if (decoded != null && decoded.isNotEmpty()) {
                    val mainPartSsr = decoded.substringBefore("/?")
                    val queryPartSsr = if (decoded.contains("/?")) decoded.substringAfter("/?") else ""
                    val tokens = mainPartSsr.split(":")
                    if (tokens.size >= 6) {
                        outbound.put("server", tokens[0])
                        outbound.put("server_port", tokens[1].toIntOrNull() ?: 8388)
                        outbound.put("protocol", tokens[2])
                        outbound.put("method", tokens[3])
                        outbound.put("obfs", tokens[4])
                        outbound.put("password", tryBase64Decode(tokens[5]) ?: "")
                    }
                    if (queryPartSsr.isNotEmpty()) {
                        val ssrQueryParams = parseQueryParams(queryPartSsr)
                        ssrQueryParams["obfsparam"]?.let { outbound.put("obfs_param", tryBase64Decode(it) ?: "") }
                        ssrQueryParams["protoparam"]?.let { outbound.put("protocol_param", tryBase64Decode(it) ?: "") }
                    }
                }
            } else if (scheme == "shadowtls") {
                outbound.put("type", "shadowtls")
                outbound.put("server", host)
                outbound.put("server_port", port)
                outbound.put("password", userInfo)
                outbound.put("version", queryParams["version"]?.toIntOrNull() ?: 3)
                
                val tls = JSONObject().apply {
                    put("enabled", true)
                    val sni = queryParams["sni"] ?: queryParams["host"] ?: "speedtest.net"
                    put("server_name", sni)
                }
                outbound.put("tls", tls)
            } else if (scheme == "snell") {
                outbound.put("type", "snell")
                outbound.put("server", host)
                outbound.put("server_port", port)
                outbound.put("psk", userInfo)
                outbound.put("version", queryParams["version"]?.toIntOrNull() ?: 4)
                val obfsType = queryParams["obfs"]
                if (obfsType != null && obfsType.isNotEmpty() && obfsType != "none") {
                    outbound.put("obfs_mode", obfsType)
                    outbound.put("obfs_host", queryParams["obfs-host"] ?: queryParams["obfs_host"] ?: "speedtest.net")
                }
            }

        } catch (e: Exception) {
            e.printStackTrace()
        }

        return outbound
    }

    private fun parseWireGuardConf(confText: String, defaultTag: String): JSONObject {
        val outbound = JSONObject()
        outbound.put("type", "wireguard")
        outbound.put("tag", defaultTag)
        outbound.put("_original_link", confText)

        var privateKey = ""
        var addressStr = "10.0.0.2/32"
        var mtu = 1400
        
        var serverHost = ""
        var serverPort = 51820
        var publicKey = ""
        var presharedKey = ""
        var allowedIpsStr = "0.0.0.0/0"
        var keepalive = 0

        // AmneziaWG parameters
        var jc: Int? = null
        var jmin: Int? = null
        var jmax: Int? = null
        var s1: Int? = null
        var s2: Int? = null
        var s3: Int? = null
        var s4: Int? = null
        var h1: Long? = null
        var h2: Long? = null
        var h3: Long? = null
        var h4: Long? = null
        var i1: String? = null
        var i2: String? = null
        var i3: String? = null
        var i4: String? = null
        var i5: String? = null
        var j1: String? = null
        var j2: String? = null
        var j3: String? = null
        var itime: Long? = null

        confText.split("\n").forEach { line ->
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty() || trimmedLine.startsWith("#") || trimmedLine.startsWith(";")) return@forEach
            val parts = trimmedLine.split(Regex("="), 2)
            if (parts.size < 2) return@forEach
            val key = parts[0].trim().lowercase()
            val value = parts[1].trim()

            when (key) {
                "privatekey", "private_key", "private-key", "private key" -> privateKey = value
                "address" -> addressStr = value
                "mtu" -> mtu = value.toIntOrNull() ?: 1400
                "publickey", "public_key", "public-key", "public key" -> publicKey = value
                "presharedkey", "preshared_key", "preshared-key", "preshared key" -> presharedKey = value
                "allowedips", "allowed_ips", "allowed-ips", "allowed ips" -> allowedIpsStr = value
                "persistentkeepalive", "persistent_keepalive", "persistent-keepalive", "persistent keepalive", "persistent_keepalive_interval" -> keepalive = value.toIntOrNull() ?: 0
                "endpoint" -> {
                    val colonIdx = value.lastIndexOf(":")
                    if (colonIdx >= 0) {
                        serverHost = value.substring(0, colonIdx)
                        serverPort = value.substring(colonIdx + 1).toIntOrNull() ?: 51820
                    } else {
                        serverHost = value
                    }
                }
                // AmneziaWG properties
                "jc" -> jc = value.toIntOrNull()
                "jmin" -> jmin = value.toIntOrNull()
                "jmax" -> jmax = value.toIntOrNull()
                "s1" -> s1 = value.toIntOrNull()
                "s2" -> s2 = value.toIntOrNull()
                "s3" -> s3 = value.toIntOrNull()
                "s4" -> s4 = value.toIntOrNull()
                "h1" -> h1 = value.toLongOrNull()
                "h2" -> h2 = value.toLongOrNull()
                "h3" -> h3 = value.toLongOrNull()
                "h4" -> h4 = value.toLongOrNull()
                "i1" -> i1 = value
                "i2" -> i2 = value
                "i3" -> i3 = value
                "i4" -> i4 = value
                "i5" -> i5 = value
                "j1" -> j1 = value
                "j2" -> j2 = value
                "j3" -> j3 = value
                "itime" -> itime = value.toLongOrNull()
            }
        }

        outbound.put("private_key", privateKey)
        outbound.put("mtu", mtu)

        val addressArray = JSONArray()
        addressStr.split(",").forEach { addr ->
            val trimmedAddr = addr.trim()
            if (trimmedAddr.isNotEmpty()) {
                if (trimmedAddr.contains("/")) {
                    addressArray.put(trimmedAddr)
                } else if (trimmedAddr.contains(":")) {
                    addressArray.put("$trimmedAddr/128")
                } else {
                    addressArray.put("$trimmedAddr/32")
                }
            }
        }
        outbound.put("address", addressArray)

        val peer = JSONObject().apply {
            put("server", serverHost)
            put("server_port", serverPort)
            put("public_key", publicKey)
            if (presharedKey.isNotEmpty()) {
                put("pre_shared_key", presharedKey)
            }
            val allowedIpsArray = JSONArray()
            allowedIpsStr.split(",").forEach { ip ->
                val trimmedIp = ip.trim()
                if (trimmedIp.isNotEmpty()) {
                    if (trimmedIp.contains("/")) {
                        allowedIpsArray.put(trimmedIp)
                    } else if (trimmedIp.contains(":")) {
                        allowedIpsArray.put("$trimmedIp/128")
                    } else {
                        allowedIpsArray.put("$trimmedIp/32")
                    }
                }
            }
            put("allowed_ips", allowedIpsArray)
            if (keepalive > 0) {
                put("persistent_keepalive_interval", keepalive)
            }
        }
        outbound.put("peers", JSONArray().apply { put(peer) })

        val hasAmnezia = jc != null || jmin != null || jmax != null || s1 != null || s2 != null || s3 != null || s4 != null || h1 != null || h2 != null || h3 != null || h4 != null || i1 != null || i2 != null || i3 != null || i4 != null || i5 != null || j1 != null || j2 != null || j3 != null || itime != null
        if (hasAmnezia) {
            outbound.put("type", "amneziawg")
            val amnezia = JSONObject().apply {
                jc?.let { put("jc", it) }
                jmin?.let { put("jmin", it) }
                jmax?.let { put("jmax", it) }
                s1?.let { put("s1", it) }
                s2?.let { put("s2", it) }
                s3?.let { put("s3", it) }
                s4?.let { put("s4", it) }
                h1?.let { put("h1", it) }
                h2?.let { put("h2", it) }
                h3?.let { put("h3", it) }
                h4?.let { put("h4", it) }
                i1?.let { put("i1", it) }
                i2?.let { put("i2", it) }
                i3?.let { put("i3", it) }
                i4?.let { put("i4", it) }
                i5?.let { put("i5", it) }
                j1?.let { put("j1", it) }
                j2?.let { put("j2", it) }
                j3?.let { put("j3", it) }
                itime?.let { put("itime", it) }
            }
            outbound.put("amnezia", amnezia)
        } else {
            outbound.put("type", "wireguard")
        }

        return outbound
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        if (query.isEmpty()) return result
        val pairs = query.split("&")
        for (pair in pairs) {
            val idx = pair.indexOf("=")
            if (idx > 0) {
                val key = URLDecoder.decode(pair.substring(0, idx).replace("+", "%2B"), "UTF-8")
                val value = URLDecoder.decode(pair.substring(idx + 1).replace("+", "%2B"), "UTF-8")
                result[key] = value
            }
        }
        return result
    }

    private fun sanitizePortFields(config: JSONObject) {
        // 1. Sanitize outbounds
        val outbounds = config.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                if (outbound.has("port")) {
                    val portVal = outbound.get("port")
                    outbound.remove("port")
                    if (!outbound.has("server_port") || outbound.optInt("server_port") == 0) {
                        outbound.put("server_port", portVal)
                    }
                }
            }
        }

        // 2. Sanitize inbounds
        val inbounds = config.optJSONArray("inbounds")
        if (inbounds != null) {
            for (i in 0 until inbounds.length()) {
                val inbound = inbounds.optJSONObject(i) ?: continue
                if (inbound.has("port")) {
                    val portVal = inbound.get("port")
                    inbound.remove("port")
                    if (!inbound.has("listen_port") || inbound.optInt("listen_port") == 0) {
                        inbound.put("listen_port", portVal)
                    }
                }
            }
        }
    }

    private fun normalizeXhttpObject(obj: JSONObject) {
        val keyMap = mapOf(
            "xPaddingBytes" to "x_padding_bytes",
            "noGRPCHeader" to "no_grpc_header",
            "noSSEHeader" to "no_sse_header",
            "scMaxEachPostBytes" to "sc_max_each_post_bytes",
            "scMinPostsIntervalMs" to "sc_min_posts_interval_ms",
            "scMaxBufferedPosts" to "sc_max_buffered_posts",
            "scStreamUpServerSecs" to "sc_stream_up_server_secs",
            "xPaddingObfsMode" to "x_padding_obfs_mode",
            "xPaddingKey" to "x_padding_key",
            "xPaddingHeader" to "x_padding_header",
            "xPaddingPlacement" to "x_padding_placement",
            "xPaddingMethod" to "x_padding_method",
            "uplinkHTTPMethod" to "uplink_http_method",
            "sessionPlacement" to "session_placement",
            "sessionKey" to "session_key",
            "seqPlacement" to "seq_placement",
            "seqKey" to "seq_key",
            "uplinkDataPlacement" to "uplink_data_placement",
            "uplinkDataKey" to "uplink_data_key",
            "uplinkChunkSize" to "uplink_chunk_size",
            "downloadSettings" to "download"
        )
        for ((camel, snake) in keyMap) {
            if (obj.has(camel)) {
                val value = obj.get(camel)
                obj.remove(camel)
                if (!obj.has(snake)) {
                    obj.put(snake, value)
                }
            }
        }
        val xmuxObj = obj.optJSONObject("xmux")
        if (xmuxObj != null) {
            val xmuxMap = mapOf(
                "maxConcurrency" to "max_concurrency",
                "maxConnections" to "max_connections",
                "cMaxReuseTimes" to "c_max_reuse_times",
                "hMaxRequestTimes" to "h_max_request_times",
                "hMaxReusableSecs" to "h_max_reusable_secs",
                "hKeepAlivePeriod" to "h_keep_alive_period"
            )
            for ((camel, snake) in xmuxMap) {
                if (xmuxObj.has(camel)) {
                    val value = xmuxObj.get(camel)
                    xmuxObj.remove(camel)
                    if (!xmuxObj.has(snake)) {
                        xmuxObj.put(snake, value)
                    }
                }
            }
        }
        val downloadObj = obj.optJSONObject("download")
        if (downloadObj != null) {
            normalizeXhttpObject(downloadObj)
        }
    }

    private fun sanitizeXhttpTransport(config: JSONObject) {
        val outbounds = config.optJSONArray("outbounds") ?: return
        for (i in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(i) ?: continue
            val transport = outbound.optJSONObject("transport") ?: continue
            if (transport.optString("type") == "xhttp") {
                normalizeXhttpObject(transport)
                // Ensure x_padding_bytes is present and valid for sing-box-extended
                if (!transport.has("x_padding_bytes") || transport.optString("x_padding_bytes").isEmpty()) {
                    transport.put("x_padding_bytes", "100-1000")
                }
                
                // Ensure download.x_padding_bytes is also present and valid if download block exists
                val download = transport.optJSONObject("download")
                if (download != null) {
                    if (!download.has("x_padding_bytes") || download.optString("x_padding_bytes").isEmpty()) {
                        download.put("x_padding_bytes", "100-1000")
                    }
                }
            }
        }
    }

    private fun injectTransport(outbound: JSONObject, queryParams: Map<String, String>, defaultHost: String) {
        var type = queryParams["type"]
        val headerType = queryParams["headerType"] ?: queryParams["header_type"]
        
        // Map type=tcp & headerType=http to http transport, and type=h2 to http transport
        val security = queryParams["security"]?.lowercase()
        val isReality = security == "reality"
        val hasTls = security == "tls" || isReality || queryParams["tls"] == "true" || queryParams["tls"] == "1"
        if ((type == null || type == "tcp") && headerType == "http" && !isReality) {
            type = "http"
        } else if (type == "h2") {
            type = "http"
        }
        
        if (type == null) return
        
        if (type == "ws" || type == "grpc" || type == "httpupgrade" || type == "xhttp" || type == "kcp" || type == "mkcp" || type == "http") {
            val transport = JSONObject()
            if (type == "kcp" || type == "mkcp") {
                transport.put("type", "kcp")
            } else {
                transport.put("type", type)
            }
            if (type == "ws") {
                val path = queryParams["path"] ?: "/"
                transport.put("path", path)
                val host = queryParams["host"] ?: queryParams["sni"] ?: defaultHost
                if (host.isNotEmpty()) {
                    val headers = JSONObject()
                    headers.put("Host", host)
                    transport.put("headers", headers)
                }
                val edVal = queryParams["ed"]?.toIntOrNull()
                if (edVal != null) {
                    transport.put("max_early_data", edVal)
                    transport.put("early_data_header_name", "Sec-Raw-Websocket-Protocol")
                }
            } else if (type == "grpc") {
                val serviceName = queryParams["serviceName"] ?: queryParams["service_name"] ?: ""
                transport.put("service_name", serviceName)
                if (!transport.has("idle_timeout")) transport.put("idle_timeout", "15s")
                if (!transport.has("ping_timeout")) transport.put("ping_timeout", "15s")
            } else if (type == "httpupgrade") {
                val path = queryParams["path"] ?: "/"
                transport.put("path", path)
                val host = queryParams["host"] ?: queryParams["sni"] ?: defaultHost
                if (host.isNotEmpty()) {
                    transport.put("host", host)
                    val headers = JSONObject()
                    headers.put("Host", host)
                    transport.put("headers", headers)
                }
            } else if (type == "http") {
                val path = queryParams["path"] ?: "/"
                transport.put("path", path)
                val host = queryParams["host"] ?: queryParams["sni"] ?: defaultHost
                if (host.isNotEmpty()) {
                    val hostArray = JSONArray()
                    hostArray.put(host)
                    transport.put("host", hostArray)
                    val headers = JSONObject()
                    headers.put("Host", host)
                    transport.put("headers", headers)
                }
                val method = queryParams["method"] ?: "GET"
                transport.put("method", method)
                if (!transport.has("idle_timeout")) transport.put("idle_timeout", "15s")
                if (!transport.has("ping_timeout")) transport.put("ping_timeout", "15s")
            } else if (type == "kcp" || type == "mkcp") {
                val seed = queryParams["seed"]
                if (seed != null && seed.isNotEmpty()) {
                    transport.put("seed", seed)
                }
                val hType = queryParams["headerType"] ?: queryParams["header_type"] ?: queryParams["header"]
                if (hType != null && hType.isNotEmpty()) {
                    transport.put("header_type", hType)
                    val headerObj = JSONObject()
                    headerObj.put("type", hType)
                    transport.put("header", headerObj)
                }
            } else if (type == "xhttp") {
                val path = queryParams["path"] ?: "/"
                transport.put("path", path)
                val host = queryParams["host"] ?: queryParams["sni"] ?: defaultHost
                if (host.isNotEmpty()) {
                    transport.put("host", host)
                }
                val mode = queryParams["mode"] ?: "stream-one"
                transport.put("mode", mode)
                val paddingBytes = queryParams["x_padding_bytes"] ?: queryParams["padding"]
                if (!paddingBytes.isNullOrEmpty()) {
                    transport.put("x_padding_bytes", paddingBytes)
                }
                
                val extraStr = queryParams["extra"]
                if (extraStr != null && extraStr.isNotEmpty()) {
                    try {
                        val extraObj = JSONObject(extraStr)
                        val keys = extraObj.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            transport.put(key, extraObj.get(key))
                        }
                    } catch (e: Exception) {
                        // Ignore
                    }
                }
                normalizeXhttpObject(transport)
                if (!transport.has("x_padding_bytes") || transport.optString("x_padding_bytes").isEmpty()) {
                    transport.put("x_padding_bytes", "100-1000")
                }
            }
            outbound.put("transport", transport)
        }
    }

    private fun getProxyServerHosts(config: JSONObject): List<String> {
        val hosts = mutableListOf<String>()
        val outbounds = config.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                val type = outbound.optString("type")
                if (type == "openvpn") {
                    val serversArr = outbound.optJSONArray("servers")
                    if (serversArr != null) {
                        for (j in 0 until serversArr.length()) {
                            val sObj = serversArr.optJSONObject(j)
                            val sHost = sObj?.optString("server") ?: ""
                            if (sHost.isNotEmpty()) {
                                hosts.add(sHost)
                            }
                        }
                    }
                } else if (type == "wireguard" || type == "amneziawg") {
                    val peersArr = outbound.optJSONArray("peers")
                    if (peersArr != null) {
                        for (j in 0 until peersArr.length()) {
                            val pObj = peersArr.optJSONObject(j)
                            val pHost = pObj?.optString("server") ?: ""
                            if (pHost.isNotEmpty()) {
                                hosts.add(pHost)
                            }
                        }
                    }
                } else {
                    val server = outbound.optString("server")
                    if (server.isNotEmpty()) {
                        hosts.add(server)
                    }
                    if (!outbound.isRealityOutbound()) {
                        val tlsObj = outbound.optJSONObject("tls")
                        if (tlsObj != null) {
                            val sni = tlsObj.optString("server_name")
                            if (sni.isNotEmpty() && !hosts.contains(sni)) {
                                hosts.add(sni)
                            }
                        }
                    }
                }
            }
        }
        val endpoints = config.optJSONArray("endpoints")
        if (endpoints != null) {
            for (i in 0 until endpoints.length()) {
                val ep = endpoints.optJSONObject(i) ?: continue
                val peersArr = ep.optJSONArray("peers")
                if (peersArr != null) {
                    for (j in 0 until peersArr.length()) {
                        val pObj = peersArr.optJSONObject(j)
                        val pHost = pObj?.optString("server")?.ifEmpty { pObj.optString("address") } ?: ""
                        if (pHost.isNotEmpty()) {
                            hosts.add(pHost)
                        }
                    }
                }
            }
        }
        return hosts
    }

    private fun getEntrypointProxyServerHosts(config: JSONObject): List<String> {
        val hosts = mutableListOf<String>()
        val outbounds = config.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.optJSONObject(i) ?: continue
                val type = outbound.optString("type")
                val detour = outbound.optString("detour")
                if (detour.isEmpty()) {
                    if (type == "openvpn") {
                        val serversArr = outbound.optJSONArray("servers")
                        if (serversArr != null) {
                            for (j in 0 until serversArr.length()) {
                                val sObj = serversArr.optJSONObject(j)
                                val sHost = sObj?.optString("server") ?: ""
                                if (sHost.isNotEmpty()) {
                                    hosts.add(sHost)
                                }
                            }
                        }
                    } else if (type == "wireguard" || type == "amneziawg") {
                        val peersArr = outbound.optJSONArray("peers")
                        if (peersArr != null) {
                            for (j in 0 until peersArr.length()) {
                                val pObj = peersArr.optJSONObject(j)
                                val pHost = pObj?.optString("server") ?: ""
                                if (pHost.isNotEmpty()) {
                                    hosts.add(pHost)
                                }
                            }
                        }
                    } else {
                        val server = outbound.optString("server")
                        if (server.isNotEmpty()) {
                            hosts.add(server)
                        }
                    }
                }
            }
        }
        val endpoints = config.optJSONArray("endpoints")
        if (endpoints != null) {
            for (i in 0 until endpoints.length()) {
                val ep = endpoints.optJSONObject(i) ?: continue
                val detour = ep.optString("detour")
                if (detour.isEmpty()) {
                    val peersArr = ep.optJSONArray("peers")
                    if (peersArr != null) {
                        for (j in 0 until peersArr.length()) {
                            val pObj = peersArr.optJSONObject(j)
                            val pHost = pObj?.optString("server")?.ifEmpty { pObj.optString("address") } ?: ""
                            if (pHost.isNotEmpty()) {
                                hosts.add(pHost)
                            }
                        }
                    }
                }
            }
        }
        return hosts
    }

    private fun extractHostFromUrl(urlStr: String): String? {
        return try {
            val uri = URI(urlStr)
            uri.host ?: urlStr.substringAfter("://").substringBefore("/")
        } catch (e: Exception) {
            null
        }
    }

    private fun isIpAddress(host: String): Boolean {
        val ipv4Pattern = "^([0-9]{1,3}\\.){3}[0-9]{1,3}$"
        val ipv6Pattern = "^([0-9a-fA-F]{0,4}:){2,7}[0-9a-fA-F]{0,4}$"
        return host.matches(ipv4Pattern.toRegex()) || host.matches(ipv6Pattern.toRegex())
    }

    private fun JSONObject.isRealityOutbound(): Boolean =
        optJSONObject("tls")?.optJSONObject("reality")?.optBoolean("enabled", false) == true ||
        optJSONObject("tls")?.has("reality") == true

    private fun validateRealityOutbounds(config: JSONObject) {
        val outbounds = config.optJSONArray("outbounds") ?: return
        for (i in 0 until outbounds.length()) {
            val out = outbounds.optJSONObject(i) ?: continue
            if (!out.isRealityOutbound()) continue
            val tag = out.optString("tag")
            val server = out.optString("server")
            val port = out.optInt("server_port")
            val tls = out.optJSONObject("tls")
            val sni = tls?.optString("server_name") ?: ""
            val reality = tls?.optJSONObject("reality")
            val pbk = reality?.optString("public_key") ?: ""
            val sid = reality?.optString("short_id") ?: ""
            val fp = tls?.optJSONObject("utls")?.optString("fingerprint") ?: ""

            android.util.Log.i(
                "Chameleon",
                "Reality Configuration Check [$tag]: server=$server:$port, sni=$sni, fp=$fp, sid=$sid, pbk=${if (pbk.isNotEmpty()) "valid(${pbk.length} chars)" else "MISSING"}"
            )
            if (server.isEmpty()) {
                android.util.Log.w("Chameleon", "Reality Outbound [$tag] is missing server address!")
            }
            if (sni.isEmpty()) {
                android.util.Log.w("Chameleon", "Reality Outbound [$tag] is missing tls.server_name (SNI)!")
            }
            if (pbk.isEmpty()) {
                android.util.Log.w("Chameleon", "Reality Outbound [$tag] is missing reality.public_key!")
            }
        }
    }

    private fun preResolveProxyServers(context: Context, config: JSONObject, settings: InjectorSettings) {
        val outbounds = config.optJSONArray("outbounds") ?: return
        for (i in 0 until outbounds.length()) {
            val outbound = outbounds.optJSONObject(i) ?: continue
            if (outbound.isRealityOutbound()) {
                android.util.Log.i("Chameleon", "Skipping pre-resolution for Reality outbound (${outbound.optString("tag")}) to preserve real endpoint")
                continue
            }
            val detour = outbound.optString("detour")
            val tag = outbound.optString("tag")
            val type = outbound.optString("type")
            val isEntryProxy = (tag == "proxy" || tag == "relay-out") && detour.isEmpty()
            if (isEntryProxy) {
                if (type == "openvpn") {
                    val serversArr = outbound.optJSONArray("servers")
                    if (serversArr != null) {
                        for (j in 0 until serversArr.length()) {
                            val sObj = serversArr.optJSONObject(j) ?: continue
                            val server = sObj.optString("server")
                            if (server.isNotEmpty() && !isIpAddress(server)) {
                                android.util.Log.i("Chameleon", "Pre-resolving OpenVPN server domain: $server")
                                val resolvedIp = resolveDomainWithFallbacks(context, server, settings)
                                if (resolvedIp != null) {
                                    android.util.Log.i("Chameleon", "OpenVPN server $server successfully pre-resolved to IP: $resolvedIp")
                                    sObj.put("server", resolvedIp)
                                }
                            }
                        }
                    }
                } else if (type == "wireguard" || type == "amneziawg") {
                    val peersArr = outbound.optJSONArray("peers")
                    if (peersArr != null) {
                        for (j in 0 until peersArr.length()) {
                            val pObj = peersArr.optJSONObject(j) ?: continue
                            val server = pObj.optString("server")
                            if (server.isNotEmpty() && !isIpAddress(server)) {
                                android.util.Log.i("Chameleon", "Pre-resolving WireGuard server domain: $server")
                                val resolvedIp = resolveDomainWithFallbacks(context, server, settings)
                                if (resolvedIp != null) {
                                    android.util.Log.i("Chameleon", "WireGuard server $server successfully pre-resolved to IP: $resolvedIp")
                                    pObj.put("server", resolvedIp)
                                }
                            }
                        }
                    }
                } else {
                    val server = outbound.optString("server")
                    if (server.isNotEmpty() && !isIpAddress(server)) {
                        android.util.Log.i("Chameleon", "Pre-resolving proxy server domain: $server")
                        val resolvedIp = resolveDomainWithFallbacks(context, server, settings)
                        if (resolvedIp != null) {
                            android.util.Log.i("Chameleon", "Proxy server $server successfully pre-resolved to IP: $resolvedIp")
                            
                            // If outbound has TLS enabled, ensure SNI (server_name) is set to original hostname
                            val tls = outbound.optJSONObject("tls")
                            if (tls != null) {
                                if (tls.optBoolean("enabled", false) && !tls.has("server_name")) {
                                    tls.put("server_name", server)
                                }
                            }
                            
                            // Preserve original domain hostname in transport host / Host headers if pre-resolved
                            val transport = outbound.optJSONObject("transport")
                            if (transport != null) {
                                val transType = transport.optString("type")
                                if (transType == "ws") {
                                    var headers = transport.optJSONObject("headers")
                                    if (headers == null) {
                                        headers = JSONObject()
                                        transport.put("headers", headers)
                                    }
                                    if (!headers.has("Host")) {
                                        headers.put("Host", server)
                                    }
                                } else if (transType == "httpupgrade" || transType == "http") {
                                    if (!transport.has("host")) {
                                        if (transType == "http") {
                                            val hostArray = JSONArray()
                                            hostArray.put(server)
                                            transport.put("host", hostArray)
                                        } else {
                                            transport.put("host", server)
                                        }
                                    }
                                    var headers = transport.optJSONObject("headers")
                                    if (headers == null) {
                                        headers = JSONObject()
                                        transport.put("headers", headers)
                                    }
                                    if (!headers.has("Host")) {
                                        headers.put("Host", server)
                                    }
                                } else if (transType == "xhttp") {
                                    if (!transport.has("host")) {
                                        transport.put("host", server)
                                    }
                                }
                            }
                            
                            // Overwrite server domain with the resolved IP
                            outbound.put("server", resolvedIp)
                        } else {
                            android.util.Log.w("Chameleon", "Failed to pre-resolve proxy server: $server. Falling back to default routing.")
                        }
                    }
                }
            }
        }
    }

    private fun resolveDomainViaDoh(domain: String, timeoutMs: Int = 3000): String? {
        if (!dohWorking) return null
        try {
            val url = java.net.URL("https://dns.google/dns-query?name=$domain&type=A")
            val conn = url.openConnection(java.net.Proxy.NO_PROXY) as java.net.HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/dns-json")
            
            if (conn.responseCode == 200) {
                val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(responseText)
                val answers = json.optJSONArray("Answer")
                if (answers != null && answers.length() > 0) {
                    for (i in 0 until answers.length()) {
                        val ans = answers.getJSONObject(i)
                        val type = ans.optInt("type")
                        if (type == 1) { // Type A
                            val data = ans.getString("data")
                            if (isPublicIp(data)) {
                                return data
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            dohWorking = false
            android.util.Log.e("Chameleon", "DoH resolution for $domain failed: ${e.message}")
        }
        return null
    }

    private fun resolveDomainWithFallbacks(context: Context, domain: String, settings: InjectorSettings): String? {
        // Try secure DoH resolution first to bypass local DNS poisoning and UDP DNS hijacking
        val dohIp = resolveDomainViaDoh(domain)
        if (dohIp != null) {
            return dohIp
        }

        val dnsServers = mutableListOf<String>()
        
        if (settings.bypassIran) {
            // For Iran: prioritize clean unpoisoned domestic resolvers and less filtered IPs
            listOf("178.22.122.100", "78.157.42.100", "4.2.2.4", "208.67.222.222", "8.8.8.8", "1.1.1.1").forEach { ip ->
                if (!dnsServers.contains(ip)) {
                    dnsServers.add(ip)
                }
            }
        } else {
            // Outside Iran: prioritize Cloudflare, Google, Quad9
            listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { ip ->
                if (!dnsServers.contains(ip)) {
                    dnsServers.add(ip)
                }
            }
        }

        for (dnsServer in dnsServers) {
            val ip = resolveDomainDirectly(domain, dnsServer)
            if (ip != null) {
                return ip
            }
        }

        // Final fallback: try system DNS (may be hijacked on Iranian mobile networks, but used as last resort)
        try {
            val addresses = java.net.InetAddress.getAllByName(domain)
            for (addr in addresses) {
                val ip = addr.hostAddress
                if (ip != null && isPublicIp(ip)) {
                    android.util.Log.i("Chameleon", "System resolver resolved $domain to $ip")
                    return ip
                }
            }
        } catch (e: Exception) {}

        return null
    }

    private fun resolveDomainDirectly(domain: String, dnsServerIp: String, timeoutMs: Int = 2000): String? {
        // Clean dnsServerIp from protocol prefixes if present (e.g. tcp://)
        val cleanDnsIp = dnsServerIp.substringAfter("tcp://").substringAfter("udp://")
        
        // Try TCP DNS query first to bypass UDP DNS hijacking in Iran
        try {
            val socket = java.net.Socket()
            socket.connect(java.net.InetSocketAddress(cleanDnsIp, 53), timeoutMs)
            socket.soTimeout = timeoutMs

            val baos = java.io.ByteArrayOutputStream()
            val dos = java.io.DataOutputStream(baos)

            // DNS Header
            dos.writeShort(0x1234) // Transaction ID
            dos.writeShort(0x0100) // Flags: Standard Query
            dos.writeShort(1)      // Questions
            dos.writeShort(0)      // Answer RRs
            dos.writeShort(0)      // Authority RRs
            dos.writeShort(0)      // Additional RRs

            // Question: Domain Name
            val parts = domain.split(".")
            for (part in parts) {
                val bytes = part.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                dos.writeByte(bytes.size)
                dos.write(bytes)
            }
            dos.writeByte(0) // End of domain

            dos.writeShort(1) // Type A
            dos.writeShort(1) // Class IN

            val queryData = baos.toByteArray()
            
            // For DNS over TCP, prefix the payload with its 2-byte length!
            val outStream = socket.getOutputStream()
            val dataOut = java.io.DataOutputStream(outStream)
            dataOut.writeShort(queryData.size)
            dataOut.write(queryData)
            dataOut.flush()

            val inStream = socket.getInputStream()
            val dataIn = java.io.DataInputStream(inStream)
            
            // Read 2-byte response length header
            val responseLength = dataIn.readUnsignedShort()
            val response = ByteArray(responseLength)
            dataIn.readFully(response)
            socket.close()

            // Parse Response
            val responseStream = java.io.DataInputStream(java.io.ByteArrayInputStream(response))
            val txId = responseStream.readUnsignedShort()
            val flags = responseStream.readUnsignedShort()
            val questions = responseStream.readUnsignedShort()
            val answers = responseStream.readUnsignedShort()
            val authority = responseStream.readUnsignedShort()
            val additional = responseStream.readUnsignedShort()

            // Skip Question Section
            for (q in 0 until questions) {
                var len = responseStream.readByte().toInt()
                while (len > 0) {
                    responseStream.skipBytes(len)
                    len = responseStream.readByte().toInt()
                }
                responseStream.skipBytes(4)
            }

            // Parse Answers
            for (a in 0 until answers) {
                var b = responseStream.readByte().toInt() and 0xFF
                while (b > 0) {
                    if ((b and 0xC0) == 0xC0) {
                        responseStream.readByte()
                        break
                    } else {
                        responseStream.skipBytes(b)
                        b = responseStream.readByte().toInt() and 0xFF
                    }
                }

                val type = responseStream.readUnsignedShort()
                val clazz = responseStream.readUnsignedShort()
                val ttl = responseStream.readInt()
                val dataLength = responseStream.readUnsignedShort()

                if (type == 1 && dataLength == 4) { // Type A (IPv4)
                    val ipBytes = ByteArray(4)
                    responseStream.readFully(ipBytes)
                    val ip = "${ipBytes[0].toInt() and 0xFF}.${ipBytes[1].toInt() and 0xFF}.${ipBytes[2].toInt() and 0xFF}.${ipBytes[3].toInt() and 0xFF}"
                    if (isPublicIp(ip)) {
                        return ip
                    }
                } else {
                    responseStream.skipBytes(dataLength)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Chameleon", "TCP DNS query to $cleanDnsIp failed: ${e.message}. Falling back to UDP.")
        }

        // Fallback to UDP if TCP fails
        return resolveDomainDirectlyUDP(domain, cleanDnsIp, timeoutMs)
    }

    private fun ensureRuleSetsExtracted(context: Context) {
        try {
            val targetDir = context.filesDir ?: context.cacheDir
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            val geoipFile = java.io.File(targetDir, "geoip-ir.srs")
            val geositeFile = java.io.File(targetDir, "geosite-ir.srs")

            if (!geoipFile.exists() || geoipFile.length() == 0L) {
                if (geoipFile.exists()) geoipFile.delete()
                context.assets.open("geoip-ir.srs").use { input ->
                    geoipFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            if (!geositeFile.exists() || geositeFile.length() == 0L) {
                if (geositeFile.exists()) geositeFile.delete()
                context.assets.open("geosite-ir.srs").use { input ->
                    geositeFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Chameleon", "Error extracting rule-sets: ${e.message}")
        }
    }

    private fun resolveDomainDirectlyUDP(domain: String, dnsServerIp: String, timeoutMs: Int = 2000): String? {
        try {
            val socket = java.net.DatagramSocket()
            socket.soTimeout = timeoutMs
            val address = java.net.InetAddress.getByName(dnsServerIp)

            val baos = java.io.ByteArrayOutputStream()
            val dos = java.io.DataOutputStream(baos)

            // DNS Header
            dos.writeShort(0x1234) // Transaction ID
            dos.writeShort(0x0100) // Flags: Standard Query
            dos.writeShort(1)      // Questions
            dos.writeShort(0)      // Answer RRs
            dos.writeShort(0)      // Authority RRs
            dos.writeShort(0)      // Additional RRs

            // Question: Domain Name
            val parts = domain.split(".")
            for (part in parts) {
                val bytes = part.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                dos.writeByte(bytes.size)
                dos.write(bytes)
            }
            dos.writeByte(0) // End of domain

            dos.writeShort(1) // Type A
            dos.writeShort(1) // Class IN

            val queryData = baos.toByteArray()
            val packet = java.net.DatagramPacket(queryData, queryData.size, address, 53)
            socket.send(packet)

            val buffer = ByteArray(512)
            val responsePacket = java.net.DatagramPacket(buffer, buffer.size)
            socket.receive(responsePacket)
            socket.close()

            // Parse Response
            val response = responsePacket.data
            val length = responsePacket.length
            if (length < 12) return null

            val responseStream = java.io.DataInputStream(java.io.ByteArrayInputStream(response, 0, length))
            val txId = responseStream.readUnsignedShort()
            val flags = responseStream.readUnsignedShort()
            val questions = responseStream.readUnsignedShort()
            val answers = responseStream.readUnsignedShort()
            val authority = responseStream.readUnsignedShort()
            val additional = responseStream.readUnsignedShort()

            // Skip Question Section
            for (q in 0 until questions) {
                // Skip domain labels
                var len = responseStream.readByte().toInt()
                while (len > 0) {
                    responseStream.skipBytes(len)
                    len = responseStream.readByte().toInt()
                }
                responseStream.skipBytes(4) // Skip Type and Class
            }

            // Parse Answers
            for (a in 0 until answers) {
                // Name: skip compressed name pointer or labels
                var b = responseStream.readByte().toInt() and 0xFF
                while (b > 0) {
                    if ((b and 0xC0) == 0xC0) {
                        // Pointer: skip the second byte of the pointer and end
                        responseStream.readByte()
                        break
                    } else {
                        responseStream.skipBytes(b)
                        b = responseStream.readByte().toInt() and 0xFF
                    }
                }

                val type = responseStream.readUnsignedShort()
                val clazz = responseStream.readUnsignedShort()
                val ttl = responseStream.readInt()
                val dataLength = responseStream.readUnsignedShort()

                if (type == 1 && dataLength == 4) { // Type A (IPv4)
                    val ipBytes = ByteArray(4)
                    responseStream.readFully(ipBytes)
                    val ip = "${ipBytes[0].toInt() and 0xFF}.${ipBytes[1].toInt() and 0xFF}.${ipBytes[2].toInt() and 0xFF}.${ipBytes[3].toInt() and 0xFF}"
                    if (isPublicIp(ip)) {
                        return ip
                    }
                } else {
                    responseStream.skipBytes(dataLength)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("Chameleon", "UDP DNS query to $dnsServerIp failed: ${e.message}")
        }
        return null
    }

    private fun isPublicIp(ip: String): Boolean {
        if (!isIpAddress(ip)) return false
        val parts = ip.split(".")
        if (parts.size != 4) return false
        try {
            val p0 = parts[0].toInt()
            val p1 = parts[1].toInt()
            if (p0 == 127) return false
            if (p0 == 10) return false // Blocks 10.0.0.0/8 including 10.10.34.34 & 10.10.34.35
            if (p0 == 172 && p1 in 16..31) return false
            if (p0 == 192 && p1 == 168) return false
            if (p0 == 169 && p1 == 254) return false
            if (p0 == 100 && p1 in 64..127) return false // CGNAT
            if (p0 == 0 || p0 >= 224) return false
            return true
        } catch (e: Exception) {
            return false
        }
    }
}
