package com.hambalapps.chameleon.vpn

import com.hambalapps.chameleon.vpn.privilege.GlobalProxyControllerImpl
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalProxyControllerTest {

    @Test
    fun applyAndClearUseColonZeroThenDelete() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val settings = mutableMapOf<String, String?>()
        val controller = GlobalProxyControllerImpl(exec, store) { settings[it] }

        assertTrue(controller.apply(10808))
        assertTrue(controller.hasStaleManagedState())
        assertEquals(
            listOf(
                listOf("settings", "put", "global", "http_proxy", "127.0.0.1:10808"),
                listOf("settings", "put", "global", "global_http_proxy_exclusion_list", "localhost,127.0.0.1,::1")
            ),
            exec.commands
        )

        exec.commands.clear()
        assertTrue(controller.clearIfManaged())
        assertFalse(controller.hasStaleManagedState())
        assertEquals(listOf("settings", "put", "global", "http_proxy", ":0"), exec.commands.first())
        assertTrue(exec.commands.contains(listOf("settings", "delete", "global", "http_proxy")))
        assertTrue(exec.commands.contains(listOf("settings", "delete", "global", "global_http_proxy_host")))
        assertTrue(exec.commands.contains(listOf("settings", "delete", "global", "global_http_proxy_port")))
        assertTrue(exec.commands.contains(listOf("settings", "delete", "global", "global_http_proxy_exclusion_list")))
    }

    @Test
    fun restoresPreExistingCustomProxy() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val settings = mutableMapOf<String, String?>(
            "http_proxy" to "10.0.0.5:8080",
            "global_http_proxy_exclusion_list" to "corp.internal"
        )
        val controller = GlobalProxyControllerImpl(exec, store) { settings[it] }

        assertTrue(controller.apply(10808))
        exec.commands.clear()

        assertTrue(controller.clearIfManaged())
        assertFalse(controller.hasStaleManagedState())
        assertEquals(
            listOf(
                listOf("settings", "put", "global", "http_proxy", "10.0.0.5:8080"),
                listOf("settings", "put", "global", "global_http_proxy_exclusion_list", "corp.internal")
            ),
            exec.commands
        )
    }

    @Test
    fun retainsDirtyFlagWhenClearFails() = runTest {
        val store = InMemoryStateStore()
        val exec = FakePrivilegeExecutor()
        val controller = GlobalProxyControllerImpl(exec, store) { null }

        assertTrue(controller.apply(10808))
        exec.shouldFail = true
        assertFalse(controller.clearIfManaged())
        assertTrue(controller.hasStaleManagedState())
    }
}
