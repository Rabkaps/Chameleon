package com.hambalapps.chameleon.vpn.privilege

import android.content.Context
import android.os.Build
import android.provider.Settings

interface AdbStateStore {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String): String
    fun getInt(key: String, default: Int): Int
    fun putSnapshot(entries: Map<String, Any>): Boolean
}

class SharedPrefsAdbStateStore(context: Context) : AdbStateStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    override fun getString(key: String, default: String): String = prefs.getString(key, default) ?: default
    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun putSnapshot(entries: Map<String, Any>): Boolean {
        val editor = prefs.edit()
        for ((key, value) in entries) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
            }
        }
        return editor.commit()
    }

    companion object {
        const val PREFS_NAME = "chameleon_adb_state"
    }
}

data class PrivateDnsState(
    val mode: String?,
    val specifier: String?
)

class PrivateDnsControllerImpl(
    private val executor: PrivilegeExecutor,
    private val store: AdbStateStore,
    private val readGlobalSetting: (String) -> String?,
    private val sdkInt: Int = Build.VERSION.SDK_INT
) {
    companion object {
        const val KEY_MANAGED_ACTIVE = "pdns_managed_active"
        const val KEY_SAVED_MODE = "pdns_saved_mode"
        const val KEY_SAVED_SPECIFIER = "pdns_saved_specifier"
        const val UNSET_SENTINEL = "__UNSET__"
        const val SETTING_MODE = "private_dns_mode"
        const val SETTING_SPECIFIER = "private_dns_specifier"
    }

    fun readCurrentState(): PrivateDnsState {
        return PrivateDnsState(
            mode = readGlobalSetting(SETTING_MODE),
            specifier = readGlobalSetting(SETTING_SPECIFIER)
        )
    }

    fun hasStaleManagedState(): Boolean = store.getBoolean(KEY_MANAGED_ACTIVE, false)

    suspend fun applyIfNeeded(strictOnly: Boolean): Boolean {
        if (sdkInt < Build.VERSION_CODES.P) return true

        val current = readCurrentState()
        // Idempotency across reloads: do NOT overwrite saved snapshot if already managed.
        if (store.getBoolean(KEY_MANAGED_ACTIVE, false)) {
            if (current.mode == "off") return true
            val res = executor.exec(arrayOf("settings", "put", "global", SETTING_MODE, "off"))
            return res.isSuccess
        }

        val currentMode = current.mode
        if (currentMode == "off") return true
        if (strictOnly && currentMode != "hostname") return true
        if (currentMode == null && strictOnly) return true

        store.putSnapshot(
            mapOf(
                KEY_SAVED_MODE to (currentMode ?: UNSET_SENTINEL),
                KEY_SAVED_SPECIFIER to (current.specifier ?: ""),
                KEY_MANAGED_ACTIVE to true
            )
        )

        val res = executor.exec(arrayOf("settings", "put", "global", SETTING_MODE, "off"))
        if (!res.isSuccess) {
            store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false))
            return false
        }
        return true
    }

    suspend fun restoreIfManaged(): Boolean {
        if (!store.getBoolean(KEY_MANAGED_ACTIVE, false)) return true
        return restoreInternal { args -> executor.exec(args) }
    }

    fun restoreIfManagedBlocking(): Boolean {
        if (!store.getBoolean(KEY_MANAGED_ACTIVE, false)) return true
        return restoreBlockingInternal { args -> executor.execBlocking(args) }
    }

    private suspend fun restoreInternal(run: suspend (Array<String>) -> ExecOutcome): Boolean {
        val savedMode = store.getString(KEY_SAVED_MODE, UNSET_SENTINEL)
        val savedSpecifier = store.getString(KEY_SAVED_SPECIFIER, "")

        if (savedMode == "hostname" && savedSpecifier.isNotBlank()) {
            val specRes = run(arrayOf("settings", "put", "global", SETTING_SPECIFIER, savedSpecifier))
            if (!specRes.isSuccess) return false
        }

        val modeRes = if (savedMode == UNSET_SENTINEL || savedMode.isBlank()) {
            run(arrayOf("settings", "delete", "global", SETTING_MODE))
        } else {
            run(arrayOf("settings", "put", "global", SETTING_MODE, savedMode))
        }

        if (modeRes.isSuccess) {
            store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false))
            return true
        }
        return false
    }

    private fun restoreBlockingInternal(run: (Array<String>) -> ExecOutcome): Boolean {
        val savedMode = store.getString(KEY_SAVED_MODE, UNSET_SENTINEL)
        val savedSpecifier = store.getString(KEY_SAVED_SPECIFIER, "")

        if (savedMode == "hostname" && savedSpecifier.isNotBlank()) {
            val specRes = run(arrayOf("settings", "put", "global", SETTING_SPECIFIER, savedSpecifier))
            if (!specRes.isSuccess) return false
        }

        val modeRes = if (savedMode == UNSET_SENTINEL || savedMode.isBlank()) {
            run(arrayOf("settings", "delete", "global", SETTING_MODE))
        } else {
            run(arrayOf("settings", "put", "global", SETTING_MODE, savedMode))
        }

        if (modeRes.isSuccess) {
            store.putSnapshot(mapOf(KEY_MANAGED_ACTIVE to false))
            return true
        }
        return false
    }
}

object PrivateDnsController {
    private fun createImpl(context: Context): PrivateDnsControllerImpl {
        val appCtx = context.applicationContext
        return PrivateDnsControllerImpl(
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

    fun readCurrentState(context: Context): PrivateDnsState = createImpl(context).readCurrentState()

    fun hasStaleManagedState(context: Context): Boolean = createImpl(context).hasStaleManagedState()

    suspend fun applyIfNeeded(context: Context, strictOnly: Boolean): Boolean =
        createImpl(context).applyIfNeeded(strictOnly)

    suspend fun restoreIfManaged(context: Context, blocking: Boolean = false): Boolean {
        val impl = createImpl(context)
        return if (blocking) impl.restoreIfManagedBlocking() else impl.restoreIfManaged()
    }

    fun restoreIfManagedBlocking(context: Context): Boolean =
        createImpl(context).restoreIfManagedBlocking()
}
