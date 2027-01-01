package com.hambalapps.chameleon.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import com.hambalapps.chameleon.Config

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsManager(private val context: Context) {
    companion object {
        val IS_ADVANCED_MODE = booleanPreferencesKey("is_advanced_mode")
        val ENABLE_DEBUG_LOGGING = booleanPreferencesKey("enable_debug_logging")
        val BYPASS_IRAN = booleanPreferencesKey("bypass_iran")
        val SECURE_DNS = stringPreferencesKey("secure_dns")
        val TUN_STACK = stringPreferencesKey("tun_stack")
        val ENABLE_FRAGMENT = booleanPreferencesKey("enable_fragment")
        val FRAGMENT_LENGTH = stringPreferencesKey("fragment_length")
        val FRAGMENT_INTERVAL = stringPreferencesKey("fragment_interval")
        val ENABLE_MUX = booleanPreferencesKey("enable_mux")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val SUBSCRIPTION_URL = stringPreferencesKey("subscription_url")
        val SUBSCRIPTION_SERVERS = stringPreferencesKey("subscription_servers")
        val SUBSCRIPTION_LIST = stringPreferencesKey("subscription_list")
        val ACTIVE_SUB_ID = stringPreferencesKey("active_sub_id")
        val SHOW_LIVE_NOTIFICATION = booleanPreferencesKey("show_live_notification")
        val SPLIT_TUNNELING_ENABLED = booleanPreferencesKey("split_tunneling_enabled")
        val SPLIT_TUNNELING_MODE = stringPreferencesKey("split_tunneling_mode")
        val SPLIT_TUNNELING_APPS = stringSetPreferencesKey("split_tunneling_apps")
        val MANUAL_SERVERS = stringPreferencesKey("manual_servers")
        val SPECIAL_THEME = stringPreferencesKey("special_theme")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED_MODE = booleanPreferencesKey("amoled_mode")
        val CARD_STYLE = stringPreferencesKey("card_style")
        val BYPASS_LAN = booleanPreferencesKey("bypass_lan")
        val AUTO_UPDATE_SUBS = booleanPreferencesKey("auto_update_subs")
        val AUTO_UPDATE_INTERVAL = stringPreferencesKey("auto_update_interval")
        val VPN_MTU = intPreferencesKey("vpn_mtu")
        val AUTO_UPDATE_INTERVAL_HOURS = intPreferencesKey("auto_update_interval_hours")
        val LAST_SUBS_UPDATE_TIME = longPreferencesKey("last_subs_update_time")
        val AUTO_CONNECT_SUBS = stringSetPreferencesKey("auto_connect_subs")
        val SHOW_LOGS_TAB = booleanPreferencesKey("show_logs_tab")
        val VPN_MODE = stringPreferencesKey("vpn_mode")
        val WARP_PRIVATE_KEY = stringPreferencesKey("warp_private_key")
        val WARP_PUBLIC_KEY = stringPreferencesKey("warp_public_key")
        val WARP_IP_ADDRESS = stringPreferencesKey("warp_ip_address")
        val WARP_CLIENT_ID = stringPreferencesKey("warp_client_id")
        val VPN_MODE_TUNNEL_GAMES = booleanPreferencesKey("vpn_mode_tunnel_games")
        val DELAY_TEST_URL = stringPreferencesKey("delay_test_url")
        val WARP_DETOUR_MODE = stringPreferencesKey("warp_detour_mode")
        val WARP_PROTOCOL = stringPreferencesKey("warp_protocol")
        val MASQUE_PRIVATE_KEY = stringPreferencesKey("masque_private_key")
        val MASQUE_PUBLIC_KEY = stringPreferencesKey("masque_public_key")
        val MASQUE_IPV4 = stringPreferencesKey("masque_ipv4")
        val MASQUE_IPV6 = stringPreferencesKey("masque_ipv6")
        val MASQUE_ENDPOINT = stringPreferencesKey("masque_endpoint")
        val MASQUE_VHTTP = stringPreferencesKey("masque_vhttp")
        val MASQUE_SNI = stringPreferencesKey("masque_sni")
        val WARP_PORT = stringPreferencesKey("warp_port")
        val WARP_PEER_IP = stringPreferencesKey("warp_peer_ip")
        val DOMAIN_ROUTING_RULES = stringPreferencesKey("domain_routing_rules")
        val SHARE_VPN_LAN = booleanPreferencesKey("share_vpn_lan")
        val SHARE_VPN_PORT = stringPreferencesKey("share_vpn_port")
        val PROXY_CHAINS = stringPreferencesKey("proxy_chains")
        val CAMOUFLAGE_SETTINGS = stringPreferencesKey("camouflage_settings")
        val GLOBAL_CAMOUFLAGE_ENABLED = booleanPreferencesKey("global_camouflage_enabled")
        val GLOBAL_CAMOUFLAGE_PRESET = stringPreferencesKey("global_camouflage_preset")
        val GLOBAL_CAMOUFLAGE_SNI = stringPreferencesKey("global_camouflage_sni")
        val GLOBAL_CAMOUFLAGE_HOST = stringPreferencesKey("global_camouflage_host")
        val GLOBAL_CAMOUFLAGE_CUSTOM_IPS = stringPreferencesKey("global_camouflage_custom_ips")
        val GLOBAL_CAMOUFLAGE_TIMEOUT = stringPreferencesKey("global_camouflage_timeout")
        val GLOBAL_CAMOUFLAGE_PINNED_IP = stringPreferencesKey("global_camouflage_pinned_ip")
        val GLOBAL_CAMOUFLAGE_CLEAN_POOL = stringPreferencesKey("global_camouflage_clean_pool")
        val ROOT_MODE = booleanPreferencesKey("root_mode")
        val GLOBAL_PROXY_MODE = booleanPreferencesKey("global_proxy_mode")
        val AUTO_PRIVATE_DNS_MITIGATION = booleanPreferencesKey("auto_private_dns_mitigation")
        val PRIVATE_DNS_STRICT_ONLY = booleanPreferencesKey("private_dns_strict_only")
        val FAVORITE_SERVERS = stringSetPreferencesKey("favorite_servers")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val DASHBOARD_CARDS = stringPreferencesKey("dashboard_cards")
        val DASHBOARD_CARD_SIZES = stringPreferencesKey("dashboard_card_sizes")
        val APP_ICON = stringPreferencesKey("app_icon")
        val IP_VERSION = stringPreferencesKey("ip_version")
        val BLOCK_QUIC = booleanPreferencesKey("block_quic")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_UPDATE_CHECK_TIME = longPreferencesKey("last_update_check_time")
        val SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")
        
        private val defaultThemeKey = if (Config.IS_SPECIAL) "cherry_blossom" else "dynamic"

        val defaultSettings = UserSettings(
            appLanguage = "system",
            appIcon = "neon",
            isAdvancedMode = false,
            enableDebugLogging = false,
            bypassIran = true,
            secureDns = "https://8.8.8.8/dns-query",
            tunStack = "system",
            enableFragment = true,
            fragmentLength = "10-20",
            fragmentInterval = "10",
            enableMux = false,
            vpnMtu = 1500,
            autoUpdateIntervalHours = 1,
            activeProfile = "",
            subscriptionUrl = "",
            subscriptionServers = "",
            subscriptionList = "",
            activeSubId = "",
            showLiveNotification = false,
            splitTunnelingEnabled = false,
            splitTunnelingMode = "bypass",
            splitTunnelingApps = emptySet(),
            manualServers = "",
            specialTheme = defaultThemeKey,
            themeMode = "system",
            amoledMode = true,
            cardStyle = "vibrant",
            bypassLan = true,
            autoUpdateSubs = true,
            autoUpdateInterval = "daily",
            lastSubsUpdateTime = 0L,
            autoConnectSubs = emptySet(),
            showLogsTab = true,
            vpnMode = "standard",
            warpPrivateKey = "",
            warpPublicKey = "",
            warpIpAddress = "",
            warpClientId = "",
            vpnModeTunnelGames = false,
            delayTestUrl = "https://cp.cloudflare.com/generate_204",
            warpDetourMode = "proxy",
            warpProtocol = "wireguard",
            masquePrivateKey = "",
            masquePublicKey = "",
            masqueIpv4 = "",
            masqueIpv6 = "",
            masqueEndpoint = "162.159.198.2:443",
            masqueVhttp = "auto",
            masqueSni = "chatgpt.com",
            warpPort = "2408",
            warpPeerIp = "engage.cloudflareclient.com",
            domainRoutingRules = "",
            shareVpnLan = false,
            shareVpnPort = "10808",
            deserializedSubscriptions = emptyList(),
            proxyChains = "",
            camouflageSettings = "",
            rootMode = false,
            globalProxyMode = false,
            autoPrivateDnsMitigation = false,
            privateDnsStrictOnly = false,
            globalCamouflageEnabled = false,
            globalCamouflagePreset = "cloudflare",
            globalCamouflageSni = "speedtest.net",
            globalCamouflageHost = "",
            globalCamouflageCustomIps = "",
            globalCamouflageTimeout = "600",
            globalCamouflagePinnedIp = "",
            favoriteServers = emptySet(),
            ipVersion = "ipv4_only",
            autoCheckUpdates = true,
            lastUpdateCheckTime = 0L,
            skippedUpdateVersion = ""
        )
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val listStr = prefs[SUBSCRIPTION_LIST] ?: ""
        val manualStr = prefs[MANUAL_SERVERS] ?: ""
        
        // Parse subscriptions in the background thread (flow mapping runs on the DataStore IO dispatcher)
        val deserialized = deserializeSubscriptions(listStr).toMutableList()
        if (manualStr.isNotEmpty()) {
            deserialized.add(Subscription(
                id = "manual",
                name = "Manual / Custom Configs",
                url = "local://manual",
                servers = manualStr
            ))
        }

        UserSettings(
            appLanguage = prefs[APP_LANGUAGE] ?: "system",
            appIcon = prefs[APP_ICON] ?: "neon",
            isAdvancedMode = prefs[IS_ADVANCED_MODE] ?: false,
            enableDebugLogging = prefs[ENABLE_DEBUG_LOGGING] ?: false,
            bypassIran = prefs[BYPASS_IRAN] ?: true,
            secureDns = prefs[SECURE_DNS] ?: "https://8.8.8.8/dns-query",
            tunStack = prefs[TUN_STACK] ?: "system",
            enableFragment = prefs[ENABLE_FRAGMENT] ?: true,
            fragmentLength = prefs[FRAGMENT_LENGTH] ?: "10-20",
            fragmentInterval = prefs[FRAGMENT_INTERVAL] ?: "10",
            enableMux = prefs[ENABLE_MUX] ?: false,
            vpnMtu = prefs[VPN_MTU] ?: 1500,
            autoUpdateIntervalHours = prefs[AUTO_UPDATE_INTERVAL_HOURS] ?: 1,
            activeProfile = prefs[ACTIVE_PROFILE] ?: "",
            subscriptionUrl = prefs[SUBSCRIPTION_URL] ?: "",
            subscriptionServers = prefs[SUBSCRIPTION_SERVERS] ?: "",
            subscriptionList = listStr,
            activeSubId = prefs[ACTIVE_SUB_ID] ?: "",
            showLiveNotification = prefs[SHOW_LIVE_NOTIFICATION] ?: false,
            splitTunnelingEnabled = prefs[SPLIT_TUNNELING_ENABLED] ?: false,
            splitTunnelingMode = prefs[SPLIT_TUNNELING_MODE] ?: "bypass",
            splitTunnelingApps = prefs[SPLIT_TUNNELING_APPS] ?: emptySet(),
            manualServers = manualStr,
            specialTheme = prefs[SPECIAL_THEME] ?: defaultThemeKey,
            themeMode = prefs[THEME_MODE] ?: "system",
            amoledMode = prefs[AMOLED_MODE] ?: true,
            cardStyle = prefs[CARD_STYLE] ?: "vibrant",
            bypassLan = prefs[BYPASS_LAN] ?: true,
            autoUpdateSubs = prefs[AUTO_UPDATE_SUBS] ?: true,
            autoUpdateInterval = prefs[AUTO_UPDATE_INTERVAL] ?: "daily",
            lastSubsUpdateTime = prefs[LAST_SUBS_UPDATE_TIME] ?: 0L,
            autoConnectSubs = prefs[AUTO_CONNECT_SUBS] ?: emptySet(),
            showLogsTab = prefs[SHOW_LOGS_TAB] ?: true,
            vpnMode = prefs[VPN_MODE] ?: "standard",
            warpPrivateKey = prefs[WARP_PRIVATE_KEY] ?: "",
            warpPublicKey = prefs[WARP_PUBLIC_KEY] ?: "",
            warpIpAddress = prefs[WARP_IP_ADDRESS] ?: "",
            warpClientId = prefs[WARP_CLIENT_ID] ?: "",
            vpnModeTunnelGames = prefs[VPN_MODE_TUNNEL_GAMES] ?: false,
            delayTestUrl = prefs[DELAY_TEST_URL] ?: "https://cp.cloudflare.com/generate_204",
            warpDetourMode = prefs[WARP_DETOUR_MODE] ?: "proxy",
            warpProtocol = prefs[WARP_PROTOCOL] ?: "wireguard",
            masquePrivateKey = prefs[MASQUE_PRIVATE_KEY] ?: "",
            masquePublicKey = prefs[MASQUE_PUBLIC_KEY] ?: "",
            masqueIpv4 = prefs[MASQUE_IPV4] ?: "",
            masqueIpv6 = prefs[MASQUE_IPV6] ?: "",
            masqueEndpoint = prefs[MASQUE_ENDPOINT] ?: "162.159.198.2:443",
            masqueVhttp = prefs[MASQUE_VHTTP] ?: "auto",
            masqueSni = prefs[MASQUE_SNI] ?: "chatgpt.com",
            warpPort = prefs[WARP_PORT] ?: "2408",
            warpPeerIp = prefs[WARP_PEER_IP] ?: "engage.cloudflareclient.com",
            domainRoutingRules = prefs[DOMAIN_ROUTING_RULES] ?: "",
            shareVpnLan = prefs[SHARE_VPN_LAN] ?: false,
            shareVpnPort = prefs[SHARE_VPN_PORT] ?: "10808",
            deserializedSubscriptions = deserialized,
            proxyChains = prefs[PROXY_CHAINS] ?: "",
            camouflageSettings = prefs[CAMOUFLAGE_SETTINGS] ?: "",
            globalCamouflageEnabled = prefs[GLOBAL_CAMOUFLAGE_ENABLED] ?: false,
            globalCamouflagePreset = prefs[GLOBAL_CAMOUFLAGE_PRESET] ?: "cloudflare",
            globalCamouflageSni = prefs[GLOBAL_CAMOUFLAGE_SNI] ?: "speedtest.net",
            globalCamouflageHost = prefs[GLOBAL_CAMOUFLAGE_HOST] ?: "",
            globalCamouflageCustomIps = prefs[GLOBAL_CAMOUFLAGE_CUSTOM_IPS] ?: "",
            globalCamouflageTimeout = prefs[GLOBAL_CAMOUFLAGE_TIMEOUT] ?: "600",
            globalCamouflagePinnedIp = prefs[GLOBAL_CAMOUFLAGE_PINNED_IP] ?: "",
            rootMode = prefs[ROOT_MODE] ?: false,
            globalProxyMode = prefs[GLOBAL_PROXY_MODE] ?: false,
            autoPrivateDnsMitigation = prefs[AUTO_PRIVATE_DNS_MITIGATION] ?: false,
            privateDnsStrictOnly = prefs[PRIVATE_DNS_STRICT_ONLY] ?: false,
            favoriteServers = prefs[FAVORITE_SERVERS] ?: emptySet(),
            ipVersion = prefs[IP_VERSION] ?: "ipv4_only",
            blockQuic = prefs[BLOCK_QUIC] ?: false,
            autoCheckUpdates = prefs[AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckTime = prefs[LAST_UPDATE_CHECK_TIME] ?: 0L,
            skippedUpdateVersion = prefs[SKIPPED_UPDATE_VERSION] ?: ""
        )
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    val isAdvancedMode: Flow<Boolean> = context.dataStore.data.map { it[IS_ADVANCED_MODE] ?: false }.distinctUntilChanged()
    val enableDebugLogging: Flow<Boolean> = context.dataStore.data.map { it[ENABLE_DEBUG_LOGGING] ?: false }.distinctUntilChanged()
    val bypassIran: Flow<Boolean> = context.dataStore.data.map { it[BYPASS_IRAN] ?: true }.distinctUntilChanged()
    val secureDns: Flow<String> = context.dataStore.data.map { it[SECURE_DNS] ?: "https://8.8.8.8/dns-query" }.distinctUntilChanged()
    val tunStack: Flow<String> = context.dataStore.data.map { it[TUN_STACK] ?: "system" }.distinctUntilChanged()
    val ipVersion: Flow<String> = context.dataStore.data.map { it[IP_VERSION] ?: "ipv4_only" }.distinctUntilChanged()
    val enableFragment: Flow<Boolean> = context.dataStore.data.map { it[ENABLE_FRAGMENT] ?: true }.distinctUntilChanged()
    val fragmentLength: Flow<String> = context.dataStore.data.map { it[FRAGMENT_LENGTH] ?: "10-20" }.distinctUntilChanged()
    val fragmentInterval: Flow<String> = context.dataStore.data.map { it[FRAGMENT_INTERVAL] ?: "10" }.distinctUntilChanged()
    val enableMux: Flow<Boolean> = context.dataStore.data.map { it[ENABLE_MUX] ?: false }.distinctUntilChanged()
    val blockQuic: Flow<Boolean> = context.dataStore.data.map { it[BLOCK_QUIC] ?: false }.distinctUntilChanged()
    val vpnMtu: Flow<Int> = context.dataStore.data.map { it[VPN_MTU] ?: 1500 }.distinctUntilChanged()
    val autoUpdateIntervalHours: Flow<Int> = context.dataStore.data.map { it[AUTO_UPDATE_INTERVAL_HOURS] ?: 1 }.distinctUntilChanged()
    val activeProfile: Flow<String> = context.dataStore.data.map { it[ACTIVE_PROFILE] ?: "" }.distinctUntilChanged()
    val subscriptionUrl: Flow<String> = context.dataStore.data.map { it[SUBSCRIPTION_URL] ?: "" }.distinctUntilChanged()
    val subscriptionServers: Flow<String> = context.dataStore.data.map { it[SUBSCRIPTION_SERVERS] ?: "" }.distinctUntilChanged()
    val subscriptionList: Flow<String> = context.dataStore.data.map { it[SUBSCRIPTION_LIST] ?: "" }.distinctUntilChanged()
    val activeSubId: Flow<String> = context.dataStore.data.map { it[ACTIVE_SUB_ID] ?: "" }.distinctUntilChanged()
    val showLiveNotification: Flow<Boolean> = context.dataStore.data.map { it[SHOW_LIVE_NOTIFICATION] ?: false }.distinctUntilChanged()
    val splitTunnelingEnabled: Flow<Boolean> = context.dataStore.data.map { it[SPLIT_TUNNELING_ENABLED] ?: false }.distinctUntilChanged()
    val splitTunnelingMode: Flow<String> = context.dataStore.data.map { it[SPLIT_TUNNELING_MODE] ?: "bypass" }.distinctUntilChanged()
    val splitTunnelingApps: Flow<Set<String>> = context.dataStore.data.map { it[SPLIT_TUNNELING_APPS] ?: emptySet() }.distinctUntilChanged()
    val manualServers: Flow<String> = context.dataStore.data.map { it[MANUAL_SERVERS] ?: "" }.distinctUntilChanged()
    val specialTheme: Flow<String> = context.dataStore.data.map { it[SPECIAL_THEME] ?: defaultThemeKey }.distinctUntilChanged()
    val appIcon: Flow<String> = context.dataStore.data.map { it[APP_ICON] ?: "neon" }.distinctUntilChanged()
    val themeMode: Flow<String> = context.dataStore.data.map { it[THEME_MODE] ?: "system" }.distinctUntilChanged()
    val amoledMode: Flow<Boolean> = context.dataStore.data.map { it[AMOLED_MODE] ?: true }.distinctUntilChanged()
    val cardStyle: Flow<String> = context.dataStore.data.map { it[CARD_STYLE] ?: "vibrant" }.distinctUntilChanged()
    val bypassLan: Flow<Boolean> = context.dataStore.data.map { it[BYPASS_LAN] ?: true }.distinctUntilChanged()
    val autoUpdateSubs: Flow<Boolean> = context.dataStore.data.map { it[AUTO_UPDATE_SUBS] ?: true }.distinctUntilChanged()
    val autoUpdateInterval: Flow<String> = context.dataStore.data.map { it[AUTO_UPDATE_INTERVAL] ?: "daily" }.distinctUntilChanged()
    val lastSubsUpdateTime: Flow<Long> = context.dataStore.data.map { it[LAST_SUBS_UPDATE_TIME] ?: 0L }.distinctUntilChanged()
    val vpnMode: Flow<String> = context.dataStore.data.map { it[VPN_MODE] ?: "standard" }.distinctUntilChanged()
    val warpPrivateKey: Flow<String> = context.dataStore.data.map { it[WARP_PRIVATE_KEY] ?: "" }.distinctUntilChanged()
    val warpPublicKey: Flow<String> = context.dataStore.data.map { it[WARP_PUBLIC_KEY] ?: "" }.distinctUntilChanged()
    val warpIpAddress: Flow<String> = context.dataStore.data.map { it[WARP_IP_ADDRESS] ?: "" }.distinctUntilChanged()
    val warpClientId: Flow<String> = context.dataStore.data.map { it[WARP_CLIENT_ID] ?: "" }.distinctUntilChanged()
    val vpnModeTunnelGames: Flow<Boolean> = context.dataStore.data.map { it[VPN_MODE_TUNNEL_GAMES] ?: false }.distinctUntilChanged()
    val delayTestUrl: Flow<String> = context.dataStore.data.map { it[DELAY_TEST_URL] ?: "https://cp.cloudflare.com/generate_204" }.distinctUntilChanged()
    val warpDetourMode: Flow<String> = context.dataStore.data.map { it[WARP_DETOUR_MODE] ?: "proxy" }.distinctUntilChanged()
    val warpPort: Flow<String> = context.dataStore.data.map { it[WARP_PORT] ?: "2408" }.distinctUntilChanged()
    val warpPeerIp: Flow<String> = context.dataStore.data.map { it[WARP_PEER_IP] ?: "engage.cloudflareclient.com" }.distinctUntilChanged()
    val domainRoutingRules: Flow<String> = context.dataStore.data.map { it[DOMAIN_ROUTING_RULES] ?: "" }.distinctUntilChanged()
    val proxyChains: Flow<String> = context.dataStore.data.map { it[PROXY_CHAINS] ?: "" }.distinctUntilChanged()
    val camouflageSettings: Flow<String> = context.dataStore.data.map { it[CAMOUFLAGE_SETTINGS] ?: "" }.distinctUntilChanged()
    val rootMode: Flow<Boolean> = context.dataStore.data.map { it[ROOT_MODE] ?: false }.distinctUntilChanged()
    val globalProxyMode: Flow<Boolean> = context.dataStore.data.map { it[GLOBAL_PROXY_MODE] ?: false }.distinctUntilChanged()
    val autoPrivateDnsMitigation: Flow<Boolean> = context.dataStore.data.map { it[AUTO_PRIVATE_DNS_MITIGATION] ?: false }.distinctUntilChanged()
    val privateDnsStrictOnly: Flow<Boolean> = context.dataStore.data.map { it[PRIVATE_DNS_STRICT_ONLY] ?: false }.distinctUntilChanged()
    val favoriteServers: Flow<Set<String>> = context.dataStore.data.map { it[FAVORITE_SERVERS] ?: emptySet() }.distinctUntilChanged()

    suspend fun setProxyChains(value: String) { context.dataStore.edit { it[PROXY_CHAINS] = value } }
    suspend fun toggleFavorite(serverLink: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[FAVORITE_SERVERS] ?: emptySet()
            if (current.contains(serverLink)) {
                prefs[FAVORITE_SERVERS] = current - serverLink
            } else {
                prefs[FAVORITE_SERVERS] = current + serverLink
            }
        }
    }
    suspend fun setCamouflageSettings(value: String) { context.dataStore.edit { it[CAMOUFLAGE_SETTINGS] = value } }
    suspend fun setRootMode(value: Boolean) { context.dataStore.edit { it[ROOT_MODE] = value } }
    suspend fun setGlobalProxyMode(value: Boolean) { context.dataStore.edit { it[GLOBAL_PROXY_MODE] = value } }
    suspend fun setAutoPrivateDnsMitigation(value: Boolean) { context.dataStore.edit { it[AUTO_PRIVATE_DNS_MITIGATION] = value } }
    suspend fun setPrivateDnsStrictOnly(value: Boolean) { context.dataStore.edit { it[PRIVATE_DNS_STRICT_ONLY] = value } }

    suspend fun setAdvancedMode(value: Boolean) { context.dataStore.edit { it[IS_ADVANCED_MODE] = value } }
    suspend fun setEnableDebugLogging(value: Boolean) { context.dataStore.edit { it[ENABLE_DEBUG_LOGGING] = value } }
    suspend fun setBypassIran(value: Boolean) { context.dataStore.edit { it[BYPASS_IRAN] = value } }
    suspend fun setSecureDns(value: String) { context.dataStore.edit { it[SECURE_DNS] = value } }
    suspend fun setTunStack(value: String) { context.dataStore.edit { it[TUN_STACK] = value } }
    suspend fun setIpVersion(value: String) { context.dataStore.edit { it[IP_VERSION] = value } }
    suspend fun setEnableFragment(value: Boolean) { context.dataStore.edit { it[ENABLE_FRAGMENT] = value } }
    suspend fun setFragmentLength(value: String) { context.dataStore.edit { it[FRAGMENT_LENGTH] = value } }
    suspend fun setFragmentInterval(value: String) { context.dataStore.edit { it[FRAGMENT_INTERVAL] = value } }
    suspend fun setEnableMux(value: Boolean) { context.dataStore.edit { it[ENABLE_MUX] = value } }
    suspend fun setBlockQuic(value: Boolean) { context.dataStore.edit { it[BLOCK_QUIC] = value } }
    suspend fun setVpnMtu(value: Int) { context.dataStore.edit { it[VPN_MTU] = value } }
    suspend fun setAutoUpdateIntervalHours(value: Int) { context.dataStore.edit { it[AUTO_UPDATE_INTERVAL_HOURS] = value } }
    suspend fun setActiveProfile(value: String) { context.dataStore.edit { it[ACTIVE_PROFILE] = value } }
    suspend fun setSubscriptionUrl(value: String) { context.dataStore.edit { it[SUBSCRIPTION_URL] = value } }
    suspend fun setSubscriptionServers(value: String) { context.dataStore.edit { it[SUBSCRIPTION_SERVERS] = value } }
    suspend fun setSubscriptionList(value: String) { context.dataStore.edit { it[SUBSCRIPTION_LIST] = value } }
    suspend fun setActiveSubId(value: String) { context.dataStore.edit { it[ACTIVE_SUB_ID] = value } }
    suspend fun setShowLiveNotification(value: Boolean) { context.dataStore.edit { it[SHOW_LIVE_NOTIFICATION] = value } }
    suspend fun setSplitTunnelingEnabled(value: Boolean) { context.dataStore.edit { it[SPLIT_TUNNELING_ENABLED] = value } }
    suspend fun setSplitTunnelingMode(value: String) { context.dataStore.edit { it[SPLIT_TUNNELING_MODE] = value } }
    suspend fun setSplitTunnelingApps(value: Set<String>) { context.dataStore.edit { it[SPLIT_TUNNELING_APPS] = value } }
    suspend fun setManualServers(value: String) { context.dataStore.edit { it[MANUAL_SERVERS] = value } }
    suspend fun setSpecialTheme(value: String) { context.dataStore.edit { it[SPECIAL_THEME] = value } }
    suspend fun setAppIcon(value: String) { context.dataStore.edit { it[APP_ICON] = value } }
    val appLanguage: Flow<String> = context.dataStore.data.map { it[APP_LANGUAGE] ?: "system" }.distinctUntilChanged()
    suspend fun setAppLanguage(value: String) {
        context.getSharedPreferences("locale_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("app_language", value)
            .apply()
        context.dataStore.edit { it[APP_LANGUAGE] = value }
    }

    val dashboardCards: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[DASHBOARD_CARDS] ?: "connect_button,selected_server,auto_connect,traffic,current_ip"
        raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }.flowOn(Dispatchers.Default).distinctUntilChanged()
    suspend fun setDashboardCards(cards: List<String>) {
        context.dataStore.edit { it[DASHBOARD_CARDS] = cards.joinToString(",") }
    }

    val dashboardCardSizes: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[DASHBOARD_CARD_SIZES] ?: "connect_button:2x3;selected_server:1x1;auto_connect:1x1;traffic:1x1;current_ip:1x1"
        if (raw.isEmpty()) emptyMap()
        else raw.split(";").mapNotNull {
            val parts = it.split(":")
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    suspend fun setCardSize(cardId: String, size: String) {
        context.dataStore.edit { prefs ->
            val raw = prefs[DASHBOARD_CARD_SIZES] ?: ""
            val map = if (raw.isEmpty()) mutableMapOf()
            else raw.split(";").mapNotNull {
                val parts = it.split(":")
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap().toMutableMap()
            map[cardId] = size
            prefs[DASHBOARD_CARD_SIZES] = map.entries.joinToString(";") { "${it.key}:${it.value}" }
        }
    }

    suspend fun setThemeMode(value: String) { context.dataStore.edit { it[THEME_MODE] = value } }
    suspend fun setAmoledMode(value: Boolean) { context.dataStore.edit { it[AMOLED_MODE] = value } }
    suspend fun setCardStyle(value: String) { context.dataStore.edit { it[CARD_STYLE] = value } }
    suspend fun setBypassLan(value: Boolean) { context.dataStore.edit { it[BYPASS_LAN] = value } }
    suspend fun setAutoUpdateSubs(value: Boolean) { context.dataStore.edit { it[AUTO_UPDATE_SUBS] = value } }
    suspend fun setAutoUpdateInterval(value: String) { context.dataStore.edit { it[AUTO_UPDATE_INTERVAL] = value } }
    suspend fun setLastSubsUpdateTime(value: Long) { context.dataStore.edit { it[LAST_SUBS_UPDATE_TIME] = value } }
    suspend fun setShowLogsTab(value: Boolean) { context.dataStore.edit { it[SHOW_LOGS_TAB] = value } }
    suspend fun setVpnMode(value: String) { context.dataStore.edit { it[VPN_MODE] = value } }
    suspend fun setWarpCredentials(privateKey: String, publicKey: String, ipAddress: String, clientId: String) {
        context.dataStore.edit { prefs ->
            prefs[WARP_PRIVATE_KEY] = privateKey
            prefs[WARP_PUBLIC_KEY] = publicKey
            prefs[WARP_IP_ADDRESS] = ipAddress
            prefs[WARP_CLIENT_ID] = clientId
        }
    }
    suspend fun setWarpIpAddress(value: String) { context.dataStore.edit { it[WARP_IP_ADDRESS] = value } }
    suspend fun setWarpClientId(value: String) { context.dataStore.edit { it[WARP_CLIENT_ID] = value } }
    suspend fun clearWarpCredentials() {
        context.dataStore.edit { prefs ->
            prefs[WARP_PRIVATE_KEY] = ""
            prefs[WARP_PUBLIC_KEY] = ""
            prefs[WARP_IP_ADDRESS] = ""
            prefs[WARP_CLIENT_ID] = ""
        }
    }
    suspend fun setVpnModeTunnelGames(value: Boolean) { context.dataStore.edit { it[VPN_MODE_TUNNEL_GAMES] = value } }
    suspend fun setDelayTestUrl(value: String) { context.dataStore.edit { it[DELAY_TEST_URL] = value } }
    val warpProtocol: Flow<String> = context.dataStore.data.map { it[WARP_PROTOCOL] ?: "wireguard" }.distinctUntilChanged()
    val masquePrivateKey: Flow<String> = context.dataStore.data.map { it[MASQUE_PRIVATE_KEY] ?: "" }.distinctUntilChanged()
    val masquePublicKey: Flow<String> = context.dataStore.data.map { it[MASQUE_PUBLIC_KEY] ?: "" }.distinctUntilChanged()
    val masqueIpv4: Flow<String> = context.dataStore.data.map { it[MASQUE_IPV4] ?: "" }.distinctUntilChanged()
    val masqueIpv6: Flow<String> = context.dataStore.data.map { it[MASQUE_IPV6] ?: "" }.distinctUntilChanged()
    val masqueEndpoint: Flow<String> = context.dataStore.data.map { it[MASQUE_ENDPOINT] ?: "162.159.198.2:443" }.distinctUntilChanged()
    val masqueVhttp: Flow<String> = context.dataStore.data.map { it[MASQUE_VHTTP] ?: "auto" }.distinctUntilChanged()
    val masqueSni: Flow<String> = context.dataStore.data.map { it[MASQUE_SNI] ?: "chatgpt.com" }.distinctUntilChanged()

    suspend fun setWarpDetourMode(value: String) { context.dataStore.edit { it[WARP_DETOUR_MODE] = value } }
    suspend fun setWarpProtocol(value: String) { context.dataStore.edit { it[WARP_PROTOCOL] = value } }
    suspend fun setMasqueCredentials(
        privateKey: String,
        publicKey: String,
        ipv4: String,
        ipv6: String,
        endpoint: String
    ) {
        context.dataStore.edit {
            it[MASQUE_PRIVATE_KEY] = privateKey
            it[MASQUE_PUBLIC_KEY] = publicKey
            it[MASQUE_IPV4] = ipv4
            it[MASQUE_IPV6] = ipv6
            it[MASQUE_ENDPOINT] = endpoint
        }
    }
    suspend fun setMasqueVhttp(value: String) { context.dataStore.edit { it[MASQUE_VHTTP] = value } }
    suspend fun setMasqueSni(value: String) { context.dataStore.edit { it[MASQUE_SNI] = value } }
    suspend fun setWarpPort(value: String) { context.dataStore.edit { it[WARP_PORT] = value } }
    suspend fun setWarpPeerIp(value: String) { context.dataStore.edit { it[WARP_PEER_IP] = value } }
    suspend fun setDomainRoutingRules(value: String) { context.dataStore.edit { it[DOMAIN_ROUTING_RULES] = value } }
    suspend fun setShareVpnLan(value: Boolean) { context.dataStore.edit { it[SHARE_VPN_LAN] = value } }
    suspend fun setShareVpnPort(value: String) { context.dataStore.edit { it[SHARE_VPN_PORT] = value } }

    val globalCamouflageEnabled: Flow<Boolean> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_ENABLED] ?: false }.distinctUntilChanged()
    val globalCamouflagePreset: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_PRESET] ?: "cloudflare" }.distinctUntilChanged()
    val globalCamouflageSni: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_SNI] ?: "speedtest.net" }.distinctUntilChanged()
    val globalCamouflageHost: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_HOST] ?: "" }.distinctUntilChanged()
    val globalCamouflageCustomIps: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_CUSTOM_IPS] ?: "" }.distinctUntilChanged()
    val globalCamouflageTimeout: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_TIMEOUT] ?: "600" }.distinctUntilChanged()
    val globalCamouflagePinnedIp: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_PINNED_IP] ?: "" }.distinctUntilChanged()
    val globalCamouflageCleanPool: Flow<String> = context.dataStore.data.map { it[GLOBAL_CAMOUFLAGE_CLEAN_POOL] ?: "" }.distinctUntilChanged()

    suspend fun setGlobalCamouflageEnabled(value: Boolean) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_ENABLED] = value } }
    suspend fun setGlobalCamouflagePreset(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_PRESET] = value } }
    suspend fun setGlobalCamouflageSni(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_SNI] = value } }
    suspend fun setGlobalCamouflageHost(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_HOST] = value } }
    suspend fun setGlobalCamouflageCustomIps(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_CUSTOM_IPS] = value } }
    suspend fun setGlobalCamouflageTimeout(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_TIMEOUT] = value } }
    suspend fun setGlobalCamouflagePinnedIp(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_PINNED_IP] = value } }
    suspend fun setGlobalCamouflageCleanPool(value: String) { context.dataStore.edit { it[GLOBAL_CAMOUFLAGE_CLEAN_POOL] = value } }
    suspend fun setAutoCheckUpdates(value: Boolean) { context.dataStore.edit { it[AUTO_CHECK_UPDATES] = value } }
    suspend fun setLastUpdateCheckTime(value: Long) { context.dataStore.edit { it[LAST_UPDATE_CHECK_TIME] = value } }
    suspend fun setSkippedUpdateVersion(value: String) { context.dataStore.edit { it[SKIPPED_UPDATE_VERSION] = value } }

    val autoConnectSubs: Flow<Set<String>> = context.dataStore.data.map { it[AUTO_CONNECT_SUBS] ?: emptySet() }.distinctUntilChanged()

    suspend fun toggleAutoConnectSub(subId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[AUTO_CONNECT_SUBS] ?: emptySet()
            if (current.contains(subId)) {
                prefs[AUTO_CONNECT_SUBS] = current - subId
            } else {
                prefs[AUTO_CONNECT_SUBS] = current + subId
            }
        }
    }
}

data class UserSettings(
    val appLanguage: String,
    val appIcon: String,
    val isAdvancedMode: Boolean,
    val enableDebugLogging: Boolean,
    val bypassIran: Boolean,
    val secureDns: String,
    val tunStack: String,
    val enableFragment: Boolean,
    val fragmentLength: String,
    val fragmentInterval: String,
    val enableMux: Boolean,
    val vpnMtu: Int,
    val autoUpdateIntervalHours: Int,
    val activeProfile: String,
    val subscriptionUrl: String,
    val subscriptionServers: String,
    val subscriptionList: String,
    val activeSubId: String,
    val showLiveNotification: Boolean,
    val splitTunnelingEnabled: Boolean,
    val splitTunnelingMode: String,
    val splitTunnelingApps: Set<String>,
    val manualServers: String,
    val specialTheme: String,
    val themeMode: String,
    val amoledMode: Boolean = true,
    val cardStyle: String,
    val bypassLan: Boolean,
    val autoUpdateSubs: Boolean,
    val autoUpdateInterval: String,
    val lastSubsUpdateTime: Long,
    val autoConnectSubs: Set<String>,
    val showLogsTab: Boolean,
    val vpnMode: String,
    val warpPrivateKey: String,
    val warpPublicKey: String,
    val warpIpAddress: String,
    val warpClientId: String,
    val vpnModeTunnelGames: Boolean,
    val delayTestUrl: String,
    val warpDetourMode: String,
    val warpProtocol: String = "wireguard",
    val masquePrivateKey: String = "",
    val masquePublicKey: String = "",
    val masqueIpv4: String = "",
    val masqueIpv6: String = "",
    val masqueEndpoint: String = "162.159.198.2:443",
    val masqueVhttp: String = "auto",
    val masqueSni: String = "chatgpt.com",
    val warpPort: String,
    val warpPeerIp: String,
    val domainRoutingRules: String = "",
    val shareVpnLan: Boolean,
    val shareVpnPort: String,
    val deserializedSubscriptions: List<Subscription>,
    val proxyChains: String,
    val camouflageSettings: String,
    val globalCamouflageEnabled: Boolean,
    val globalCamouflagePreset: String,
    val globalCamouflageSni: String,
    val globalCamouflageHost: String,
    val globalCamouflageCustomIps: String,
    val globalCamouflageTimeout: String,
    val globalCamouflagePinnedIp: String,
    val rootMode: Boolean,
    val globalProxyMode: Boolean = false,
    val autoPrivateDnsMitigation: Boolean = false,
    val privateDnsStrictOnly: Boolean = false,
    val favoriteServers: Set<String>,
    val ipVersion: String = "ipv4_only",
    val blockQuic: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckTime: Long = 0L,
    val skippedUpdateVersion: String = ""
)

data class Subscription(
    val id: String,
    val name: String,
    val url: String,
    val servers: String,
    val upload: Long? = null,
    val download: Long? = null,
    val total: Long? = null,
    val expire: Long? = null
)

data class ProxyChain(
    val id: String,
    val name: String,
    val relayLink: String,
    val exitLink: String
)

data class CamouflageConfig(
    val nodeLink: String,
    val enabled: Boolean,
    val preset: String,
    val customSni: String,
    val customHost: String
)

data class DomainRoutingRule(
    val id: String,
    val name: String,
    val enabled: Boolean = false,
    val outboundType: String,          // "custom_node", "warp_masque", "warp_wg", "direct", "block"
    val customNodeUri: String = "",
    val detourMode: String = "proxy",  // "proxy" or "direct"
    val domainPresets: List<String> = emptyList(), // "gemini", "openai", "claude", "google", "streaming"
    val customDomains: List<String> = emptyList()
)

fun defaultDomainRoutingRules(): List<DomainRoutingRule> = listOf(
    DomainRoutingRule(
        id = "premade_gemini",
        name = "Gemini & Google AI",
        enabled = false,
        outboundType = "warp_masque",
        detourMode = "proxy",
        domainPresets = listOf("gemini")
    ),
    DomainRoutingRule(
        id = "premade_ai_chat",
        name = "OpenAI & Claude",
        enabled = false,
        outboundType = "warp_masque",
        detourMode = "proxy",
        domainPresets = listOf("openai", "claude")
    ),
    DomainRoutingRule(
        id = "premade_streaming",
        name = "Streaming (Netflix / Spotify)",
        enabled = false,
        outboundType = "warp_wg",
        detourMode = "proxy",
        domainPresets = listOf("streaming")
    )
)

fun serializeDomainRoutingRules(rules: List<DomainRoutingRule>): String {
    val arr = org.json.JSONArray()
    for (rule in rules) {
        val obj = org.json.JSONObject().apply {
            put("id", rule.id)
            put("name", rule.name)
            put("enabled", rule.enabled)
            put("outboundType", rule.outboundType)
            put("customNodeUri", rule.customNodeUri)
            put("detourMode", rule.detourMode)
            put("domainPresets", org.json.JSONArray(rule.domainPresets))
            put("customDomains", org.json.JSONArray(rule.customDomains))
        }
        arr.put(obj)
    }
    return arr.toString()
}

fun deserializeDomainRoutingRules(raw: String?): List<DomainRoutingRule> {
    if (raw == null || raw.isBlank()) return defaultDomainRoutingRules()
    return try {
        val arr = org.json.JSONArray(raw)
        val result = mutableListOf<DomainRoutingRule>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val presetsArr = obj.optJSONArray("domainPresets")
            val presets = buildList {
                if (presetsArr != null) {
                    for (j in 0 until presetsArr.length()) {
                        val p = presetsArr.optString(j).trim()
                        if (p.isNotEmpty()) add(p)
                    }
                }
            }
            val customArr = obj.optJSONArray("customDomains")
            val customs = buildList {
                if (customArr != null) {
                    for (j in 0 until customArr.length()) {
                        val d = customArr.optString(j).trim()
                        if (d.isNotEmpty()) add(d)
                    }
                }
            }
            result.add(
                DomainRoutingRule(
                    id = obj.optString("id").ifEmpty { "rule_$i" },
                    name = obj.optString("name").ifEmpty { "Rule ${i + 1}" },
                    enabled = obj.optBoolean("enabled", false),
                    outboundType = obj.optString("outboundType").ifEmpty { "warp_masque" },
                    customNodeUri = obj.optString("customNodeUri", ""),
                    detourMode = obj.optString("detourMode").ifEmpty { "proxy" },
                    domainPresets = presets,
                    customDomains = customs
                )
            )
        }
        result
    } catch (e: Exception) {
        defaultDomainRoutingRules()
    }
}

fun deserializeSubscriptions(data: String): List<Subscription> {
    if (data.isEmpty()) return emptyList()
    return data.split("\u001e").mapNotNull { record ->
        val fields = record.split("\u001f")
        if (fields.size >= 4) {
            Subscription(
                id = fields[0],
                name = fields[1],
                url = fields[2],
                servers = fields[3],
                upload = if (fields.size > 4 && fields[4].isNotEmpty()) fields[4].toLongOrNull() else null,
                download = if (fields.size > 5 && fields[5].isNotEmpty()) fields[5].toLongOrNull() else null,
                total = if (fields.size > 6 && fields[6].isNotEmpty()) fields[6].toLongOrNull() else null,
                expire = if (fields.size > 7 && fields[7].isNotEmpty()) fields[7].toLongOrNull() else null
            )
        } else null
    }.filter { it.id != "manual" }
}

suspend fun deserializeSubscriptionsAsync(data: String): List<Subscription> =
    withContext(Dispatchers.Default) {
        deserializeSubscriptions(data)
    }

fun serializeSubscriptions(subs: List<Subscription>): String {
    return subs.filter { it.id != "manual" }.joinToString("\u001e") { sub ->
        val safeName = sub.name.replace("\u001e", "").replace("\u001f", "")
        val safeUrl = sub.url.replace("\u001e", "").replace("\u001f", "")
        val safeServers = sub.servers.replace("\u001e", "").replace("\u001f", "")
        val uploadStr = sub.upload?.toString() ?: ""
        val downloadStr = sub.download?.toString() ?: ""
        val totalStr = sub.total?.toString() ?: ""
        val expireStr = sub.expire?.toString() ?: ""
        "${sub.id}\u001f$safeName\u001f$safeUrl\u001f$safeServers\u001f$uploadStr\u001f$downloadStr\u001f$totalStr\u001f$expireStr"
    }
}

fun deserializeProxyChains(data: String): List<ProxyChain> {
    if (data.isEmpty()) return emptyList()
    return data.split("\u001e").mapNotNull { record ->
        val fields = record.split("\u001f")
        if (fields.size >= 4) {
            ProxyChain(
                id = fields[0],
                name = fields[1],
                relayLink = fields[2],
                exitLink = fields[3]
            )
        } else null
    }
}

suspend fun deserializeProxyChainsAsync(data: String): List<ProxyChain> =
    withContext(Dispatchers.Default) {
        deserializeProxyChains(data)
    }

fun serializeProxyChains(chains: List<ProxyChain>): String {
    return chains.joinToString("\u001e") { chain ->
        val safeName = chain.name.replace("\u001e", "").replace("\u001f", "")
        val safeRelay = chain.relayLink.replace("\u001e", "").replace("\u001f", "")
        val safeExit = chain.exitLink.replace("\u001e", "").replace("\u001f", "")
        "${chain.id}\u001f$safeName\u001f$safeRelay\u001f$safeExit"
    }
}

fun deserializeCamouflageSettings(data: String): List<CamouflageConfig> {
    if (data.isEmpty()) return emptyList()
    return data.split("\u001e").mapNotNull { record ->
        val fields = record.split("\u001f")
        if (fields.size >= 5) {
            CamouflageConfig(
                nodeLink = fields[0],
                enabled = fields[1] == "true",
                preset = fields[2],
                customSni = fields[3],
                customHost = fields[4]
            )
        } else null
    }
}

suspend fun deserializeCamouflageSettingsAsync(data: String): List<CamouflageConfig> =
    withContext(Dispatchers.Default) {
        deserializeCamouflageSettings(data)
    }

fun serializeCamouflageSettings(configs: List<CamouflageConfig>): String {
    return configs.joinToString("\u001e") { config ->
        val safeLink = config.nodeLink.replace("\u001e", "").replace("\u001f", "")
        val safePreset = config.preset.replace("\u001e", "").replace("\u001f", "")
        val safeSni = config.customSni.replace("\u001e", "").replace("\u001f", "")
        val safeHost = config.customHost.replace("\u001e", "").replace("\u001f", "")
        "$safeLink\u001f${config.enabled}\u001f$safePreset\u001f$safeSni\u001f$safeHost"
    }
}
