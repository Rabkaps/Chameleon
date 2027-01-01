package com.hambalapps.chameleon.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock

class ConfigInjectorGlobalProxyTest {

    private fun baseConfig(): String = JSONObject().apply {
        put("outbounds", JSONArray().apply {
            put(JSONObject().apply {
                put("type", "shadowsocks")
                put("tag", "proxy")
                put("server", "1.2.3.4")
                put("server_port", 443)
                put("method", "aes-256-gcm")
                put("password", "secret")
            })
        })
    }.toString()

    private fun findInbound(config: JSONObject, tag: String): JSONObject? {
        val inbounds = config.optJSONArray("inbounds") ?: return null
        for (i in 0 until inbounds.length()) {
            val item = inbounds.optJSONObject(i) ?: continue
            if (item.optString("tag") == tag) return item
        }
        return null
    }

    @Test
    fun globalProxyModeOmitsTunAndInjectsLoopbackMixedIn() {
        val context = mock(Context::class.java)
        val settings = InjectorSettings(
            bypassIran = false,
            secureDns = "https://8.8.8.8/dns-query",
            tunStack = "system",
            enableFragment = false,
            fragmentLength = "10-20",
            fragmentInterval = "10",
            enableMux = false,
            bypassLan = true,
            globalProxyMode = true,
            shareVpnLan = false,
            shareVpnPort = "10888"
        )

        val result = JSONObject(ConfigInjector.injectConfig(context, baseConfig(), settings))
        assertNull("tun-in must be omitted in globalProxyMode", findInbound(result, "tun-in"))

        val mixed = findInbound(result, "mixed-in")
        assertNotNull("mixed-in must be injected in globalProxyMode", mixed)
        assertEquals("mixed", mixed!!.optString("type"))
        assertEquals("127.0.0.1", mixed.optString("listen"))
        assertEquals(10888, mixed.optInt("listen_port"))

        val route = result.optJSONObject("route")
        assertNotNull(route)
        assertFalse(route!!.optBoolean("override_android_vpn"))
    }

    @Test
    fun globalProxyModeWithShareVpnLanBindsAllInterfaces() {
        val context = mock(Context::class.java)
        val settings = InjectorSettings(
            bypassIran = false,
            secureDns = "https://8.8.8.8/dns-query",
            tunStack = "system",
            enableFragment = false,
            fragmentLength = "10-20",
            fragmentInterval = "10",
            enableMux = false,
            bypassLan = true,
            globalProxyMode = true,
            shareVpnLan = true,
            shareVpnPort = "10808"
        )

        val result = JSONObject(ConfigInjector.injectConfig(context, baseConfig(), settings))
        assertNull(findInbound(result, "tun-in"))

        val mixed = findInbound(result, "mixed-in")
        assertNotNull(mixed)
        assertEquals("0.0.0.0", mixed!!.optString("listen"))
        assertEquals(10808, mixed.optInt("listen_port"))
        assertTrue(result.optJSONObject("route") != null)
    }
}
