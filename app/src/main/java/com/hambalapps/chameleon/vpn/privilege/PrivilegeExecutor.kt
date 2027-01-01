package com.hambalapps.chameleon.vpn.privilege

import kotlinx.coroutines.flow.StateFlow

data class ExecOutcome(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
    val error: String? = null
) {
    val isSuccess: Boolean
        get() = !timedOut && error == null && exitCode == 0
}

sealed class SheveryStatus {
    data object NotInstalled : SheveryStatus()
    data object Disconnected : SheveryStatus()
    data object PermissionRequired : SheveryStatus()
    data object MissingShellCapability : SheveryStatus()
    data class Ready(val uid: Int) : SheveryStatus()
}

interface PrivilegeExecutor {
    val status: StateFlow<SheveryStatus>
    fun isReady(): Boolean
    suspend fun exec(args: Array<String>, timeoutMs: Long = 5000L): ExecOutcome
    fun execBlocking(args: Array<String>, timeoutMs: Long = 5000L): ExecOutcome
}
