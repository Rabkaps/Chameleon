package com.hambalapps.chameleon.vpn.privilege

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class GlobalProxyControllerImpl(
    private val executor: PrivilegeExecutor,
    private val store: AdbStateStore,
    private val readGlobalSetting: (String) -> String?
) {
    companion object {
        const val KEY_MANAGED_ACTIVE = "gproxy_managed_active"
        const val KEY_ACTIVE_PORT = "gproxy_active_port"
        const val KEY_SAVED_HTTP_PROXY = "gproxy_saved_http_proxy"
        const val KEY_SAVED_EXCLUSION = "gproxy_saved_exclusion"
        const val UNSET_SENTINEL = "__UNSET__"
        const val SETTING_HTTP_PROXY = "http_proxy"
        const val SETTING_HOST = "global_http_proxy_host"
        const val SETTING_PORT = "global_http_proxy_port"
        const val SETTING_EXCLUSION = "global_http_proxy_exclusion_list"
        const val DEFAULT_EXCLUSIONS = "localhost,127.0.0.1,::1"
    }

    fun hasStaleManagedState(): Boolean = store.getBoolean(KEY_MANAGED_ACTIVE, false)

    fun getActiveManagedPort(): Int = store.getInt(KEY_ACTIVE_PORT, 0)

    fun getActiveSystemProxy(): String? {
        val value = readGlobalSetting(SETTING_HTTP_PROXY)?.trim()
        return if (value.isNullOrEmpty() || value == ":0") null else value
    }

    suspend fun apply(port: Int): Boolean {
        val wasManaged = store.getBoolean(KEY_MANAGED_ACTIVE, false)
        if (!wasManaged) {
            val savedProxy = readGlobalSetting(SETTING_HTTP_PROXY)
            val savedExclusion = readGlobalSetting(SETTING_EXCLUSION)
            store.putSnapshot(
                mapOf(
                    KEY_SAVED_HTTP_PROXY to (savedProxy ?: UNSET_SENTINEL),
                    KEY_SAVED_EXCLUSION to (savedExclusion ?: UNSET_SENTINEL),
                    KEY_ACTIVE_PORT to port,
                    KEY_MANAGED_ACTIVE to true
                )
            )
        } else {
            store.putSnapshot(mapOf(KEY_ACTIVE_PORT to port))
        }

        val proxyRes = executor.exec(arrayOf("settings", "put", "global", SETTING_HTTP_PROXY, "127.0.0.1:$port"))
        if (!proxyRes.isSuccess) {
            if (!wasManaged) {
                store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false))
            }
            return false
        }

        val exclRes = executor.exec(arrayOf("settings", "put", "global", SETTING_EXCLUSION, DEFAULT_EXCLUSIONS))
        if (!exclRes.isSuccess) {
            // Non-fatal: proxy is set, try to proceed, log caller-side if needed.
        }
        return true
    }

    suspend fun clearIfManaged(forceClear: Boolean = false): Boolean {
        if (!store.getBoolean(KEY_MANAGED_ACTIVE, false) && !forceClear) return true
        return clearInternal(forceClear) { args -> executor.exec(args) }
    }

    fun clearIfManagedBlocking(forceClear: Boolean = false): Boolean {
        if (!store.getBoolean(KEY_MANAGED_ACTIVE, false) && !forceClear) return true
        return clearBlockingInternal(forceClear) { args -> executor.execBlocking(args) }
    }

    private suspend fun clearInternal(
        forceClear: Boolean,
        run: suspend (Array<String>) -> ExecOutcome
    ): Boolean {
        val savedProxy = store.getString(KEY_SAVED_HTTP_PROXY, UNSET_SENTINEL)
        val savedExclusion = store.getString(KEY_SAVED_EXCLUSION, UNSET_SENTINEL)
        val shouldRestoreCustom = !forceClear &&
            savedProxy != UNSET_SENTINEL &&
            savedProxy.isNotBlank() &&
            savedProxy != ":0" &&
            !savedProxy.startsWith("127.0.0.1:")

        if (shouldRestoreCustom) {
            val res = run(arrayOf("settings", "put", "global", SETTING_HTTP_PROXY, savedProxy))
            if (!res.isSuccess) return false
            if (savedExclusion != UNSET_SENTINEL && savedExclusion.isNotBlank()) {
                run(arrayOf("settings", "put", "global", SETTING_EXCLUSION, savedExclusion))
            } else {
                run(arrayOf("settings", "delete", "global", SETTING_EXCLUSION))
            }
            store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false, KEY_ACTIVE_PORT to 0))
            return true
        }

        // Setting :0 first triggers ConnectivityService to broadcast PROXY_CHANGE_ACTION immediately.
        val triggerRes = run(arrayOf("settings", "put", "global", SETTING_HTTP_PROXY, ":0"))
        if (!triggerRes.isSuccess) return false

        run(arrayOf("settings", "delete", "global", SETTING_HTTP_PROXY))
        run(arrayOf("settings", "delete", "global", SETTING_HOST))
        run(arrayOf("settings", "delete", "global", SETTING_PORT))
        run(arrayOf("settings", "delete", "global", SETTING_EXCLUSION))

        store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false, KEY_ACTIVE_PORT to 0))
        return true
    }

    private fun clearBlockingInternal(
        forceClear: Boolean,
        run: (Array<String>) -> ExecOutcome
    ): Boolean {
        val savedProxy = store.getString(KEY_SAVED_HTTP_PROXY, UNSET_SENTINEL)
        val savedExclusion = store.getString(KEY_SAVED_EXCLUSION, UNSET_SENTINEL)
        val shouldRestoreCustom = !forceClear &&
            savedProxy != UNSET_SENTINEL &&
            savedProxy.isNotBlank() &&
            savedProxy != ":0" &&
            !savedProxy.startsWith("127.0.0.1:")

        if (shouldRestoreCustom) {
            val res = run(arrayOf("settings", "put", "global", SETTING_HTTP_PROXY, savedProxy))
            if (!res.isSuccess) return false
            if (savedExclusion != UNSET_SENTINEL && savedExclusion.isNotBlank()) {
                run(arrayOf("settings", "put", "global", SETTING_EXCLUSION, savedExclusion))
            } else {
                run(arrayOf("settings", "delete", "global", SETTING_EXCLUSION))
            }
            store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false, KEY_ACTIVE_PORT to 0))
            return true
        }

        val triggerRes = run(arrayOf("settings", "put", "global", SETTING_HTTP_PROXY, ":0"))
        if (!triggerRes.isSuccess) return false

        run(arrayOf("settings", "delete", "global", SETTING_HTTP_PROXY))
        run(arrayOf("settings", "delete", "global", SETTING_HOST))
        run(arrayOf("settings", "delete", "global", SETTING_PORT))
        run(arrayOf("settings", "delete", "global", SETTING_EXCLUSION))

        store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false, KEY_ACTIVE_PORT to 0))
        return true
    }
}

object GlobalProxyController {
    private fun createImpl(context: Context): GlobalProxyControllerImpl {
        val appCtx = context.applicationContext
        return GlobalProxyControllerImpl(
            executor = SheveryBridge,
            store = SharedPrefsAdbStateStore(appCtx),
            readGlobalSetting = { key ->
                try {
                    Settings.Global.getString(appCtx.contentResolver, key)
                } catch (_: Throwable) {
                    null
                }
            }
        )
    }

    fun hasStaleManagedState(context: Context): Boolean = createImpl(context).hasStaleManagedState()

    fun getActiveManagedPort(context: Context): Int = createImpl(context).getActiveManagedPort()

    fun getActiveSystemProxy(context: Context): String? = createImpl(context).getActiveSystemProxy()

    suspend fun waitForProxyPortReady(port: Int, timeoutMs: Long = 3000L): Boolean = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val ready = try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 200)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (ready) return@withContext true
            delay(100)
        }
        false
    }

    suspend fun apply(context: Context, port: Int): Boolean =
        createImpl(context).apply(port)

    suspend fun clearIfManaged(context: Context, forceClear: Boolean = false): Boolean =
        createImpl(context).clearIfManaged(forceClear)

    fun clearIfManagedBlocking(context: Context, forceClear: Boolean = false): Boolean =
        createImpl(context).clearIfManagedBlocking(forceClear)
}
