package com.hambalapps.chameleon.vpn

import com.hambalapps.chameleon.vpn.privilege.AdbStateStore
import com.hambalapps.chameleon.vpn.privilege.ExecOutcome
import com.hambalapps.chameleon.vpn.privilege.PrivateDnsControllerImpl
import com.hambalapps.chameleon.vpn.privilege.PrivilegeExecutor
import com.hambalapps.chameleon.vpn.privilege.SheveryStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class InMemoryStateStore : AdbStateStore {
    val map = mutableMapOf<String, Any>()
    override fun getBoolean(key: String, default: Boolean): Boolean = map[key] as? Boolean ?: default
    override fun getString(key: String, default: String): String = map[key] as? String ?: default
    override fun getInt(key: String, default: Int): Int = map[key] as? Int ?: default
    override fun putSnapshot(entries: Map<String, Any>): Boolean {
        map.putAll(entries)
        return true
    }
}

internal class FakePrivilegeExecutor(
    var shouldFail: Boolean = false
) : PrivilegeExecutor {
    val commands = mutableListOf<List<String>>()
    override val status: StateFlow<SheveryStatus> = MutableStateFlow(SheveryStatus.Ready(2000))
    override fun isReady(): Boolean = true

    override suspend fun exec(args: Array<String>, timeoutMs: Long): ExecOutcome {
        commands.add(args.toList())
        return if (shouldFail) ExecOutcome(1, "", "denied") else ExecOutcome(0, "", "")
    }

    override fun execBlocking(args: Array<String>, timeoutMs: Long): ExecOutcome {
        commands.add(args.toList())
        return if (shouldFail) ExecOutcome(1, "", "denied") else ExecOutcome(0, "", "")
    }
}

class PrivateDnsControllerTest {

    @Test
    fun snapshotsAndRestoresHostnameMode() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val settings = mutableMapOf(
            "private_dns_mode" to "hostname",
            "private_dns_specifier" to "dns.google"
        )
        val controller = PrivateDnsControllerImpl(exec, store, { settings[it] }, sdkInt = 34)

        assertTrue(controller.applyIfNeeded(strictOnly = false))
        assertTrue(controller.hasStaleManagedState())
        assertEquals(listOf("settings", "put", "global", "private_dns_mode", "off"), exec.commands.last())

        // Simulate reload: mode is now "off" — snapshot must NOT be overwritten
        settings["private_dns_mode"] = "off"
        exec.commands.clear()
        assertTrue(controller.applyIfNeeded(strictOnly = false))
        assertTrue(exec.commands.isEmpty())

        assertTrue(controller.restoreIfManaged())
        assertFalse(controller.hasStaleManagedState())
        assertEquals(
            listOf(
                listOf("settings", "put", "global", "private_dns_specifier", "dns.google"),
                listOf("settings", "put", "global", "private_dns_mode", "hostname")
            ),
            exec.commands
        )
    }

    @Test
    fun skipsOpportunisticWhenStrictOnly() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val controller = PrivateDnsControllerImpl(exec, store, { "opportunistic" }, sdkInt = 34)

        assertTrue(controller.applyIfNeeded(strictOnly = true))
        assertFalse(controller.hasStaleManagedState())
        assertTrue(exec.commands.isEmpty())
    }

    @Test
    fun deletesModeWhenPreviouslyUnset() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val controller = PrivateDnsControllerImpl(exec, store, { null }, sdkInt = 34)

        assertTrue(controller.applyIfNeeded(strictOnly = false))
        exec.commands.clear()
        assertTrue(controller.restoreIfManaged())
        assertEquals(listOf(listOf("settings", "delete", "global", "private_dns_mode")), exec.commands)
    }

    @Test
    fun retainsDirtyFlagWhenRestoreFails() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val controller = PrivateDnsControllerImpl(exec, store, { "opportunistic" }, sdkInt = 34)

        assertTrue(controller.applyIfNeeded(strictOnly = false))
        exec.shouldFail = true
        assertFalse(controller.restoreIfManaged())
        assertTrue(controller.hasStaleManagedState())
    }
}
