package com.hambalapps.chameleon.ui.main

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hambalapps.chameleon.R
import com.hambalapps.chameleon.data.DomainRoutingRule
import com.hambalapps.chameleon.data.SettingsManager
import com.hambalapps.chameleon.data.deserializeDomainRoutingRules
import com.hambalapps.chameleon.data.serializeDomainRoutingRules
import com.hambalapps.chameleon.vpn.ProxyNameResolver
import com.hambalapps.chameleon.vpn.registerMasqueAccount
import com.hambalapps.chameleon.vpn.registerWarpAccount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.UUID

private val PRESET_LABELS = listOf(
    "gemini" to "Gemini & AI",
    "openai" to "OpenAI",
    "claude" to "Claude",
    "google" to "Google & YT",
    "streaming" to "Streaming"
)

private fun presetLabel(key: String): String =
    PRESET_LABELS.firstOrNull { it.first == key }?.second ?: key

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarpMasqueConfigSheet(
    settingsManager: SettingsManager,
    vpnState: String,
    onDismiss: () -> Unit,
    onReloadVpn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsManager.settings.collectAsState(initial = null)
    var isRegistering by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Routing Rules, 1 = WARP & MASQUE
    var editingRule by remember { mutableStateOf<DomainRoutingRule?>(null) }
    var showRuleEditor by remember { mutableStateOf(false) }
    var manualServersText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        manualServersText = settingsManager.manualServers.first()
    }

    val vpnMode = settings?.vpnMode ?: "global"
    val warpProtocol = settings?.warpProtocol ?: "wireguard"
    val warpDetourMode = settings?.warpDetourMode ?: "proxy"
    val warpPort = settings?.warpPort ?: "2408"
    val masquePrivateKey = settings?.masquePrivateKey ?: ""
    val masquePublicKey = settings?.masquePublicKey ?: ""
    val masqueIpv4 = settings?.masqueIpv4 ?: ""
    val masqueIpv6 = settings?.masqueIpv6 ?: ""
    val masqueEndpoint = settings?.masqueEndpoint ?: "162.159.198.2:443"
    val masqueVhttp = settings?.masqueVhttp ?: "auto"
    val masqueSni = settings?.masqueSni ?: "chatgpt.com"
    val warpPrivateKey = settings?.warpPrivateKey ?: ""
    val warpClientId = settings?.warpClientId ?: ""

    val rules = remember(settings?.domainRoutingRules) {
        deserializeDomainRoutingRules(settings?.domainRoutingRules)
    }

    val allServers = remember(manualServersText, settings?.deserializedSubscriptions) {
        val fromSubs = settings?.deserializedSubscriptions.orEmpty()
            .flatMap { it.servers.split("\n") }
        val fromManual = manualServersText.split("\n")
        (fromManual + fromSubs)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("chain://") }
            .distinct()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    suspend fun saveRules(updated: List<DomainRoutingRule>) {
        settingsManager.setDomainRoutingRules(serializeDomainRoutingRules(updated))
        if (vpnState == "CONNECTED") onReloadVpn()
    }

    suspend fun saveMasqueToManual(
        privKey: String,
        pubKey: String,
        ipv4: String,
        ipv6: String,
        endpoint: String,
        vhttp: String,
        sni: String
    ) {
        val ep = endpoint.ifEmpty { "162.159.198.2:443" }
        val encPriv = URLEncoder.encode(privKey, "UTF-8")
        val encPub = URLEncoder.encode(pubKey, "UTF-8")
        val encIp = URLEncoder.encode(ipv4.ifEmpty { "172.16.0.2" }, "UTF-8")
        val encSni = URLEncoder.encode(sni.ifEmpty { "chatgpt.com" }, "UTF-8")
        val ipv6Param = if (ipv6.isNotEmpty()) "&ipv6=${URLEncoder.encode(ipv6, "UTF-8")}" else ""
        val uri = "masque://$encPriv@$ep?public_key=$encPub&ip=$encIp$ipv6Param&vhttp=$vhttp&sni=$encSni&mtu=1280#WARP-MASQUE"
        val existing = settingsManager.manualServers.first()
        val updated = if (existing.isBlank()) uri else "$existing\n$uri"
        settingsManager.setManualServers(updated)
        manualServersText = updated
        Toast.makeText(context, "Saved WARP-MASQUE server to Manual", Toast.LENGTH_SHORT).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WARP & Domain Routing",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Route specific domains through any server, MASQUE, WARP, Direct, or Block",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isRegistering) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Routing Rules (${rules.count { it.enabled }})") },
                    modifier = Modifier.weight(1f),
                    shape = ExpressiveButtonShape
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("WARP & MASQUE") },
                    modifier = Modifier.weight(1f),
                    shape = ExpressiveButtonShape
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(12.dp))

            if (selectedTab == 0) {
                if (rules.isEmpty()) {
                    Text(
                        text = "No routing rules yet. Add one to route Gemini, OpenAI, Claude, or custom domains to a specific outbound.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rules.forEach { rule ->
                            val targetLabel = when (rule.outboundType) {
                                "warp_masque" -> "MASQUE • ${if (rule.detourMode == "direct") "Direct" else "via VPN"}"
                                "warp_wg" -> "WARP WG • ${if (rule.detourMode == "direct") "Direct" else "via VPN"}"
                                "direct" -> "Direct"
                                "block" -> "Block"
                                "custom_node" -> {
                                    val nodeName = if (rule.customNodeUri.isNotBlank()) {
                                        ProxyNameResolver.getProxyName(rule.customNodeUri, context)
                                    } else {
                                        "No server selected"
                                    }
                                    "$nodeName • ${if (rule.detourMode == "direct") "Direct" else "via VPN"}"
                                }
                                else -> rule.outboundType
                            }
                            val domainSummary = buildList {
                                rule.domainPresets.forEach { add(presetLabel(it)) }
                                if (rule.customDomains.isNotEmpty()) {
                                    add("+${rule.customDomains.size} custom")
                                }
                            }.joinToString(", ").ifEmpty { "No domains" }

                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        editingRule = rule
                                        showRuleEditor = true
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = rule.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = targetLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = domainSummary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Switch(
                                            checked = rule.enabled,
                                            onCheckedChange = { checked ->
                                                scope.launch {
                                                    if (checked && rule.outboundType == "custom_node" && rule.customNodeUri.isBlank()) {
                                                        editingRule = rule.copy(enabled = true)
                                                        showRuleEditor = true
                                                        Toast.makeText(context, "Pick a server for this rule first", Toast.LENGTH_SHORT).show()
                                                        return@launch
                                                    }
                                                    if (checked && rule.outboundType == "warp_masque" &&
                                                        (masquePrivateKey.isEmpty() || masquePublicKey.isEmpty())
                                                    ) {
                                                        isRegistering = true
                                                        val creds = registerMasqueAccount()
                                                        isRegistering = false
                                                        if (creds == null) {
                                                            Toast.makeText(context, "MASQUE registration failed", Toast.LENGTH_SHORT).show()
                                                            return@launch
                                                        }
                                                        settingsManager.setMasqueCredentials(
                                                            creds.privateKey,
                                                            creds.publicKey,
                                                            creds.ipv4,
                                                            creds.ipv6,
                                                            creds.endpoint
                                                        )
                                                    }
                                                    if (checked && rule.outboundType == "warp_wg" &&
                                                        (warpPrivateKey.isEmpty() || warpClientId.isEmpty())
                                                    ) {
                                                        isRegistering = true
                                                        val creds = registerWarpAccount()
                                                        isRegistering = false
                                                        if (creds == null) {
                                                            Toast.makeText(context, "WARP registration failed", Toast.LENGTH_SHORT).show()
                                                            return@launch
                                                        }
                                                        settingsManager.setWarpCredentials(
                                                            creds.privateKey,
                                                            creds.publicKey,
                                                            creds.ipAddress,
                                                            creds.clientId
                                                        )
                                                    }
                                                    val updated = rules.map {
                                                        if (it.id == rule.id) it.copy(enabled = checked) else it
                                                    }
                                                    saveRules(updated)
                                                }
                                            }
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        IconButton(
                                            onClick = {
                                                editingRule = rule
                                                showRuleEditor = true
                                            }
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit rule", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    saveRules(rules.filter { it.id != rule.id })
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete rule", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        editingRule = DomainRoutingRule(
                            id = UUID.randomUUID().toString(),
                            name = "",
                            enabled = true,
                            outboundType = "custom_node",
                            detourMode = "proxy",
                            domainPresets = listOf("gemini")
                        )
                        showRuleEditor = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = ExpressiveButtonShape
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Routing Rule")
                }
            } else {
                // Tab 1: WARP & MASQUE account & transport configuration
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Legacy WARP AI Bypass",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Fallback used only when no Routing Rules are enabled",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = vpnMode == "ai_bypass",
                        onCheckedChange = { checked ->
                            scope.launch {
                                if (checked) {
                                    val s = settingsManager.settings.first()
                                    if (s.warpProtocol == "masque") {
                                        if (s.masquePrivateKey.isEmpty() || s.masquePublicKey.isEmpty()) {
                                            isRegistering = true
                                            val creds = registerMasqueAccount()
                                            isRegistering = false
                                            if (creds != null) {
                                                settingsManager.setMasqueCredentials(
                                                    creds.privateKey,
                                                    creds.publicKey,
                                                    creds.ipv4,
                                                    creds.ipv6,
                                                    creds.endpoint
                                                )
                                                settingsManager.setVpnMode("ai_bypass")
                                                if (vpnState == "CONNECTED") onReloadVpn()
                                            } else {
                                                Toast.makeText(context, "MASQUE registration failed", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            settingsManager.setVpnMode("ai_bypass")
                                            if (vpnState == "CONNECTED") onReloadVpn()
                                        }
                                    } else {
                                        if (s.warpPrivateKey.isEmpty() || s.warpClientId.isEmpty()) {
                                            isRegistering = true
                                            val creds = registerWarpAccount()
                                            isRegistering = false
                                            if (creds != null) {
                                                settingsManager.setWarpCredentials(
                                                    creds.privateKey,
                                                    creds.publicKey,
                                                    creds.ipAddress,
                                                    creds.clientId
                                                )
                                                settingsManager.setVpnMode("ai_bypass")
                                                if (vpnState == "CONNECTED") onReloadVpn()
                                            } else {
                                                Toast.makeText(context, "WARP registration failed", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            settingsManager.setVpnMode("ai_bypass")
                                            if (vpnState == "CONNECTED") onReloadVpn()
                                        }
                                    }
                                } else {
                                    settingsManager.setVpnMode("global")
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                }
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(16.dp))

                Text(text = "Default WARP Protocol", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("wireguard" to "WireGuard", "masque" to "MASQUE").forEach { (protoKey, protoName) ->
                        FilterChip(
                            selected = warpProtocol == protoKey,
                            onClick = {
                                scope.launch {
                                    if (protoKey == "masque" && (masquePrivateKey.isEmpty() || masquePublicKey.isEmpty())) {
                                        isRegistering = true
                                        val creds = registerMasqueAccount()
                                        isRegistering = false
                                        if (creds != null) {
                                            settingsManager.setMasqueCredentials(
                                                creds.privateKey,
                                                creds.publicKey,
                                                creds.ipv4,
                                                creds.ipv6,
                                                creds.endpoint
                                            )
                                            settingsManager.setWarpProtocol("masque")
                                            if (vpnState == "CONNECTED") onReloadVpn()
                                        } else {
                                            Toast.makeText(context, "MASQUE registration failed", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        settingsManager.setWarpProtocol(protoKey)
                                        if (vpnState == "CONNECTED") onReloadVpn()
                                    }
                                }
                            },
                            label = { Text(protoName) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(text = stringResource(R.string.warp_detour_title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("proxy" to "Proxy", "direct" to "Direct").forEach { (optionKey, optionName) ->
                        FilterChip(
                            selected = warpDetourMode == optionKey,
                            onClick = {
                                scope.launch {
                                    settingsManager.setWarpDetourMode(optionKey)
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                }
                            },
                            label = { Text(optionName) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(16.dp))

                Text(text = "MASQUE Transport (vhttp)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "Use HTTP/2 when UDP/QUIC is blocked or throttled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("auto" to "Auto", "h2" to "HTTP/2", "h3" to "HTTP/3").forEach { (vKey, vName) ->
                        FilterChip(
                            selected = masqueVhttp == vKey,
                            onClick = {
                                scope.launch {
                                    settingsManager.setMasqueVhttp(vKey)
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                }
                            },
                            label = { Text(vName) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(text = "MASQUE SNI Preset", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "chatgpt.com" to "chatgpt.com",
                        "www.chess.com" to "chess.com",
                        "consumer-masque.cloudflareclient.com" to "Default"
                    ).forEach { (sniVal, sniLabel) ->
                        FilterChip(
                            selected = masqueSni == sniVal,
                            onClick = {
                                scope.launch {
                                    settingsManager.setMasqueSni(sniVal)
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                }
                            },
                            label = { Text(sniLabel, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = if (masquePrivateKey.isNotEmpty() && masquePublicKey.isNotEmpty()) {
                        "MASQUE account ready: ${masqueIpv4.ifEmpty { "172.16.0.2" }} @ $masqueEndpoint"
                    } else {
                        "No MASQUE account registered yet"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !isRegistering,
                        onClick = {
                            scope.launch {
                                var priv = masquePrivateKey
                                var pub = masquePublicKey
                                var ipv4 = masqueIpv4
                                var ipv6 = masqueIpv6
                                var ep = masqueEndpoint
                                if (priv.isEmpty() || pub.isEmpty()) {
                                    isRegistering = true
                                    val creds = registerMasqueAccount()
                                    isRegistering = false
                                    if (creds == null) {
                                        Toast.makeText(context, "MASQUE registration failed", Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    settingsManager.setMasqueCredentials(
                                        creds.privateKey,
                                        creds.publicKey,
                                        creds.ipv4,
                                        creds.ipv6,
                                        creds.endpoint
                                    )
                                    priv = creds.privateKey
                                    pub = creds.publicKey
                                    ipv4 = creds.ipv4
                                    ipv6 = creds.ipv6
                                    ep = creds.endpoint
                                }
                                saveMasqueToManual(priv, pub, ipv4, ipv6, ep, masqueVhttp, masqueSni)
                            }
                        },
                        modifier = Modifier.weight(1.4f),
                        shape = ExpressiveButtonShape
                    ) {
                        Text("Build & Save MASQUE Server", maxLines = 1)
                    }

                    OutlinedButton(
                        enabled = !isRegistering,
                        onClick = {
                            scope.launch {
                                isRegistering = true
                                val creds = registerMasqueAccount()
                                isRegistering = false
                                if (creds != null) {
                                    settingsManager.setMasqueCredentials(
                                        creds.privateKey,
                                        creds.publicKey,
                                        creds.ipv4,
                                        creds.ipv6,
                                        creds.endpoint
                                    )
                                    Toast.makeText(context, "New MASQUE account registered", Toast.LENGTH_SHORT).show()
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                } else {
                                    Toast.makeText(context, "MASQUE registration failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(0.9f),
                        shape = ExpressiveButtonShape
                    ) {
                        Text("New Account", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(16.dp))

                Text(text = stringResource(R.string.warp_port_title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("2408", "500", "1701", "4500").forEach { portStr ->
                        FilterChip(
                            selected = warpPort == portStr,
                            onClick = {
                                scope.launch {
                                    settingsManager.setWarpPort(portStr)
                                    if (vpnState == "CONNECTED") onReloadVpn()
                                }
                            },
                            label = { Text(portStr) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }
            }
        }
    }

    if (showRuleEditor && editingRule != null) {
        DomainRuleEditorDialog(
            initialRule = editingRule!!,
            availableServers = allServers,
            onDismiss = {
                showRuleEditor = false
                editingRule = null
            },
            onSave = { savedRule ->
                scope.launch {
                    val exists = rules.any { it.id == savedRule.id }
                    val updated = if (exists) {
                        rules.map { if (it.id == savedRule.id) savedRule else it }
                    } else {
                        rules + savedRule
                    }
                    saveRules(updated)
                    showRuleEditor = false
                    editingRule = null
                }
            }
        )
    }
}

@Composable
private fun DomainRuleEditorDialog(
    initialRule: DomainRoutingRule,
    availableServers: List<String>,
    onDismiss: () -> Unit,
    onSave: (DomainRoutingRule) -> Unit
) {
    val context = LocalContext.current
    var name by remember(initialRule.id) { mutableStateOf(initialRule.name) }
    var outboundType by remember(initialRule.id) { mutableStateOf(initialRule.outboundType) }
    var customNodeUri by remember(initialRule.id) { mutableStateOf(initialRule.customNodeUri) }
    var detourMode by remember(initialRule.id) { mutableStateOf(initialRule.detourMode) }
    var selectedPresets by remember(initialRule.id) { mutableStateOf(initialRule.domainPresets.toSet()) }
    var customDomainsText by remember(initialRule.id) { mutableStateOf(initialRule.customDomains.joinToString("\n")) }
    var showServerPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialRule.name.isBlank()) "New Routing Rule" else "Edit Routing Rule") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Rule Name") },
                    placeholder = { Text("e.g. Gemini via US VLESS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Target Outbound", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("custom_node" to "Saved Server", "warp_masque" to "MASQUE", "warp_wg" to "WARP WG").forEach { (k, label) ->
                        FilterChip(
                            selected = outboundType == k,
                            onClick = { outboundType = k },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("direct" to "Direct", "block" to "Block").forEach { (k, label) ->
                        FilterChip(
                            selected = outboundType == k,
                            onClick = { outboundType = k },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            shape = ExpressiveButtonShape
                        )
                    }
                }

                if (outboundType == "custom_node") {
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showServerPicker = true }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Selected Server", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (customNodeUri.isNotBlank()) {
                                    ProxyNameResolver.getProxyName(customNodeUri, context)
                                } else {
                                    "Tap to pick a server"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (outboundType == "custom_node" || outboundType == "warp_masque" || outboundType == "warp_wg") {
                    Text("Connection Path", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("proxy" to "Via Active VPN", "direct" to "Direct").forEach { (k, label) ->
                            FilterChip(
                                selected = detourMode == k,
                                onClick = { detourMode = k },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f),
                                shape = ExpressiveButtonShape
                            )
                        }
                    }
                }

                Text("Domain Presets", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                PRESET_LABELS.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowItems.forEach { (key, label) ->
                            val isSelected = selectedPresets.contains(key)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedPresets = if (isSelected) selectedPresets - key else selectedPresets + key
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.weight(1f),
                                shape = ExpressiveButtonShape
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                OutlinedTextField(
                    value = customDomainsText,
                    onValueChange = { customDomainsText = it },
                    label = { Text("Custom Domains (optional)") },
                    placeholder = { Text("perplexity.ai, x.ai") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val customDomains = customDomainsText
                        .split(",", "\n", " ")
                        .map { it.trim().lowercase().removePrefix(".") }
                        .filter { it.isNotEmpty() }
                        .distinct()
                    if (selectedPresets.isEmpty() && customDomains.isEmpty()) {
                        Toast.makeText(context, "Select at least one preset or custom domain", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (outboundType == "custom_node" && customNodeUri.isBlank()) {
                        Toast.makeText(context, "Select a saved server", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val finalName = name.trim().ifEmpty {
                        selectedPresets.firstOrNull()?.let { presetLabel(it) }
                            ?: customDomains.firstOrNull()
                            ?: "Custom Rule"
                    }
                    onSave(
                        initialRule.copy(
                            name = finalName,
                            outboundType = outboundType,
                            customNodeUri = if (outboundType == "custom_node") customNodeUri else "",
                            detourMode = detourMode,
                            domainPresets = selectedPresets.toList(),
                            customDomains = customDomains
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showServerPicker) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(search, availableServers) {
            if (search.isBlank()) availableServers
            else availableServers.filter {
                ProxyNameResolver.getProxyName(it, context).contains(search, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showServerPicker = false },
            title = { Text("Select Server") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Search servers...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (filtered.isEmpty()) {
                        Text(
                            text = "No matching servers found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                            items(filtered) { uri ->
                                val label = ProxyNameResolver.getProxyName(uri, context)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            customNodeUri = uri
                                            showServerPicker = false
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (uri == customNodeUri) FontWeight.Bold else FontWeight.Normal,
                                        color = if (uri == customNodeUri) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showServerPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}
