package com.hambalapps.chameleon.vpn.privilege

import android.content.Context
import android.content.pm.PackageManager
import android.os.DeadObjectException
import com.hamondev.shevery.api.SheveryApiConstants
import com.hamondev.shevery.api.SheveryPrivilege
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object SheveryBridge : PrivilegeExecutor {

    const val SHEVERY_PACKAGE = "com.hamondev.shevery"
    private const val REQ_CODE_SHEVERY = 4201

    private val _status = MutableStateFlow<SheveryStatus>(SheveryStatus.Disconnected)
    override val status: StateFlow<SheveryStatus> = _status

    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settingsWriteMutex = Mutex()
    private val blockingWriteLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var listenersRegistered = false

    private val binderReceivedListener = SheveryPrivilege.OnBinderReceivedListener {
        bridgeScope.launch {
            appContext?.let { evaluateBinderState(it) }
        }
    }

    private val binderDeadListener = SheveryPrivilege.OnBinderDeadListener {
        val ctx = appContext
        _status.value = if (ctx != null && !isSheveryInstalled(ctx)) {
            SheveryStatus.NotInstalled
        } else {
            SheveryStatus.Disconnected
        }
    }

    private val permissionResultListener =
        SheveryPrivilege.OnPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_CODE_SHEVERY) {
                bridgeScope.launch {
                    val ctx = appContext ?: return@launch
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        evaluateBinderState(ctx)
                    } else {
                        _status.value = SheveryStatus.PermissionRequired
                    }
                }
            }
        }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx

        if (!listenersRegistered) {
            synchronized(this) {
                if (!listenersRegistered) {
                    try {
                        SheveryPrivilege.addPermissionResultListener(permissionResultListener)
                        SheveryPrivilege.addBinderReceivedListenerSticky(binderReceivedListener)
                        SheveryPrivilege.addBinderDeadListener(binderDeadListener)
                        listenersRegistered = true
                    } catch (t: Throwable) {
                        android.util.Log.w("Chameleon", "Failed to register Shevery listeners: ${t.message}")
                    }
                }
            }
        }

        if (!isSheveryInstalled(appCtx)) {
            _status.value = SheveryStatus.NotInstalled
            return
        }

        bridgeScope.launch {
            try {
                SheveryPrivilege.connectAsync(appCtx)
            } catch (t: Throwable) {
                android.util.Log.w("Chameleon", "Shevery connectAsync failed: ${t.message}")
            }
            evaluateBinderState(appCtx)
        }
    }

    fun isSheveryInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHEVERY_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    override fun isReady(): Boolean = _status.value is SheveryStatus.Ready

    suspend fun refreshStatus(context: Context): SheveryStatus = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (!isSheveryInstalled(appCtx)) {
            _status.value = SheveryStatus.NotInstalled
            return@withContext _status.value
        }
        evaluateBinderState(appCtx)
    }

    suspend fun connectAndRefresh(context: Context): SheveryStatus = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (!isSheveryInstalled(appCtx)) {
            _status.value = SheveryStatus.NotInstalled
            return@withContext _status.value
        }
        try {
            SheveryPrivilege.connectFast(appCtx)
        } catch (t: Throwable) {
            android.util.Log.w("Chameleon", "Shevery connectFast failed: ${t.message}")
        }
        evaluateBinderState(appCtx)
    }

    fun requestPermission() {
        try {
            SheveryPrivilege.requestPermission(REQ_CODE_SHEVERY)
        } catch (t: Throwable) {
            android.util.Log.w("Chameleon", "Shevery requestPermission failed: ${t.message}")
            _status.value = SheveryStatus.Disconnected
        }
    }

    private fun evaluateBinderState(context: Context): SheveryStatus {
        if (!isSheveryInstalled(context)) {
            _status.value = SheveryStatus.NotInstalled
            return _status.value
        }
        return try {
            if (!SheveryPrivilege.pingBinder()) {
                _status.value = SheveryStatus.Disconnected
                return _status.value
            }
            if (!SheveryPrivilege.isGranted()) {
                _status.value = SheveryStatus.PermissionRequired
                return _status.value
            }
            if (!SheveryPrivilege.hasCapability(SheveryApiConstants.CAP_SHELL_EXEC)) {
                _status.value = SheveryStatus.MissingShellCapability
                return _status.value
            }
            val uidRes = runExecInternal(arrayOf("id", "-u"))
            val parsedUid = uidRes.stdout.trim().toIntOrNull() ?: 2000
            val ready = SheveryStatus.Ready(parsedUid)
            _status.value = ready
            ready
        } catch (e: DeadObjectException) {
            _status.value = SheveryStatus.Disconnected
            _status.value
        } catch (e: SecurityException) {
            _status.value = SheveryStatus.PermissionRequired
            _status.value
        } catch (t: Throwable) {
            android.util.Log.w("Chameleon", "Failed to evaluate Shevery state: ${t.message}")
            _status.value = SheveryStatus.Disconnected
            _status.value
        }
    }

    private fun isSettingsWrite(args: Array<String>): Boolean {
        return args.size >= 2 && args[0] == "settings" && (args[1] == "put" || args[1] == "delete")
    }

    override suspend fun exec(args: Array<String>, timeoutMs: Long): ExecOutcome = withContext(Dispatchers.IO) {
        if (isSettingsWrite(args)) {
            settingsWriteMutex.withLock {
                synchronized(blockingWriteLock) {
                    runExecInternal(args)
                }
            }
        } else {
            runExecInternal(args)
        }
    }

    override fun execBlocking(args: Array<String>, timeoutMs: Long): ExecOutcome {
        return if (isSettingsWrite(args)) {
            synchronized(blockingWriteLock) {
                runExecInternal(args)
            }
        } else {
            runExecInternal(args)
        }
    }

    private fun runExecInternal(args: Array<String>): ExecOutcome {
        return try {
            if (!SheveryPrivilege.pingBinder()) {
                val ctx = appContext
                _status.value = if (ctx != null && !isSheveryInstalled(ctx)) {
                    SheveryStatus.NotInstalled
                } else {
                    SheveryStatus.Disconnected
                }
                return ExecOutcome(
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    error = "Shevery binder not connected"
                )
            }
            val res = SheveryPrivilege.execFast(args)
            ExecOutcome(
                exitCode = res.exitCode,
                stdout = res.getOutputText() ?: "",
                stderr = res.getErrorText() ?: "",
                timedOut = res.timedOut,
                error = if (res.timedOut) "Command timed out" else null
            )
        } catch (e: DeadObjectException) {
            _status.value = SheveryStatus.Disconnected
            ExecOutcome(exitCode = -1, stdout = "", stderr = "", error = "Shevery binder died")
        } catch (e: SecurityException) {
            _status.value = SheveryStatus.PermissionRequired
            ExecOutcome(exitCode = -1, stdout = "", stderr = "", error = "Shevery permission denied")
        } catch (e: IllegalStateException) {
            _status.value = SheveryStatus.Disconnected
            ExecOutcome(exitCode = -1, stdout = "", stderr = "", error = e.message ?: "Shevery unavailable")
        } catch (t: Throwable) {
            ExecOutcome(exitCode = -1, stdout = "", stderr = "", error = t.message ?: "Shevery exec failed")
        }
    }
}
