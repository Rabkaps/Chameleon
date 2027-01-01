package com.hambalapps.chameleon.vpn

import com.hambalapps.chameleon.vpn.privilege.DeepNetworkDiagnosticsParsers
import com.hambalapps.chameleon.vpn.privilege.DiagnosticSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepNetworkDiagnosticsParserTest {

    @Test
    fun detectsDualTunAndMtuMismatch() {
        val ipAddr = """
            lo               UNKNOWN        127.0.0.1/8 ::1/128
            rmnet_data0      UP             10.20.30.40/24 2001:db8::1/64
            tun0             UNKNOWN        172.19.0.1/30
            tun1             UNKNOWN        10.0.0.2/32
        """.trimIndent()
        val ipLink = """
            1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 qdisc noqueue state UNKNOWN
            2: rmnet_data0: <UP,LOWER_UP> mtu 1420 qdisc fq_codel state UP
            3: tun0: <POINTOPOINT,MULTICAST,NOARP,UP,LOWER_UP> mtu 1500 qdisc pfifo_fast state UNKNOWN
        """.trimIndent()

        val check = DeepNetworkDiagnosticsParsers.parseInterfacesCheck(
            ipBriefAddr = ipAddr,
            ipLink = ipLink,
            configuredMtu = 1500,
            ipVersion = "ipv4_only"
        )
        assertEquals(DiagnosticSeverity.WARN, check.severity)
        assertTrue(check.summary.contains("Multiple TUN"))
        assertTrue(check.summary.contains("IPv6"))
        assertTrue(check.summary.contains("MTU"))
    }

    @Test
    fun reportsOkWhenRoutingViaTun() {
        val check = DeepNetworkDiagnosticsParsers.parseRouteCheck(
            route1111 = "1.1.1.1 dev tun0 table 1024 src 172.19.0.1 uid 10234",
            route8888 = "8.8.8.8 dev tun0 table 1024 src 172.19.0.1 uid 10234",
            ipRules = "12000: from all uidrange 10000-10999 lookup 1024",
            isConnected = true,
            globalProxyMode = false
        )
        assertEquals(DiagnosticSeverity.OK, check.severity)
        assertTrue(check.summary.contains("tun0"))
    }

    @Test
    fun detectsMissingProxySocketWhenExpected() {
        val ss = """
            State  Recv-Q Send-Q Local Address:Port  Peer Address:Port
            LISTEN 0      128    127.0.0.1:3000      0.0.0.0:*
        """.trimIndent()

        val check = DeepNetworkDiagnosticsParsers.parseSocketsCheck(
            ssOutput = ss,
            proxyPort = 10808,
            expectListening = true
        )
        assertEquals(DiagnosticSeverity.ERROR, check.severity)
    }
}
