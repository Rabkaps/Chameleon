package com.hambalapps.chameleon.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class WarpCredentials(
    val privateKey: String,
    val publicKey: String,
    val ipAddress: String,
    val clientId: String
)

data class MasqueCredentials(
    val privateKey: String,   // Base64 SEC1 ECPrivateKey DER (for Go x509.ParseECPrivateKey)
    val publicKey: String,    // Base64 PKIX SubjectPublicKeyInfo DER of Cloudflare peer (for Go x509.ParsePKIXPublicKey)
    val ipv4: String,
    val ipv6: String,
    val endpoint: String      // e.g. "162.159.198.2:443"
)

fun normalizeMasqueEndpoint(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "162.159.198.2:443"
    val host: String
    val port: Int?
    if (trimmed.startsWith("[")) {
        host = trimmed.substringAfter("[").substringBefore("]").ifEmpty { "162.159.198.2" }
        val after = trimmed.substringAfter("]", "")
        port = if (after.startsWith(":")) after.substring(1).toIntOrNull() else null
        val finalPort = if (port != null && port in 1..65535) port else 443
        return "[$host]:$finalPort"
    } else if (trimmed.contains(":")) {
        host = trimmed.substringBeforeLast(":").ifEmpty { "162.159.198.2" }
        port = trimmed.substringAfterLast(":").toIntOrNull()
        val finalPort = if (port != null && port in 1..65535) port else 443
        return "$host:$finalPort"
    } else {
        return "$trimmed:443"
    }
}

private fun bigIntToFixed32(value: BigInteger): ByteArray {
    val raw = value.toByteArray()
    val out = ByteArray(32)
    if (raw.size <= 32) {
        System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
    } else {
        // Strip leading sign byte(s)
        System.arraycopy(raw, raw.size - 32, out, 0, 32)
    }
    return out
}

/**
 * Generates a NIST P-256 (secp256r1) keypair formatted for Go's x509.ParseECPrivateKey (SEC1 DER)
 * and Cloudflare's MASQUE enrollment API (PKIX SubjectPublicKeyInfo DER).
 * Returns Pair(privateKeySec1Base64, publicKeyPkixBase64).
 */
fun generateSec1EcP256KeyPair(): Pair<String, String> {
    val kpg = KeyPairGenerator.getInstance("EC")
    kpg.initialize(ECGenParameterSpec("secp256r1"))
    val kp = kpg.generateKeyPair()

    val ecPriv = kp.private as ECPrivateKey
    val ecPub = kp.public as ECPublicKey

    val sBytes = bigIntToFixed32(ecPriv.s)
    val xBytes = bigIntToFixed32(ecPub.w.affineX)
    val yBytes = bigIntToFixed32(ecPub.w.affineY)

    // Exact 121-byte SEC1 ECPrivateKey DER for prime256v1 (OID 1.2.840.10045.3.1.7)
    val sec1Header = byteArrayOf(0x30, 0x77, 0x02, 0x01, 0x01, 0x04, 0x20)
    val curveOid = byteArrayOf(
        0xa0.toByte(), 0x0a, 0x06, 0x08,
        0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07
    )
    val pubKeyHeader = byteArrayOf(0xa1.toByte(), 0x44, 0x03, 0x42, 0x00, 0x04)

    val der = ByteArray(121)
    var pos = 0
    System.arraycopy(sec1Header, 0, der, pos, sec1Header.size); pos += sec1Header.size
    System.arraycopy(sBytes, 0, der, pos, sBytes.size); pos += sBytes.size
    System.arraycopy(curveOid, 0, der, pos, curveOid.size); pos += curveOid.size
    System.arraycopy(pubKeyHeader, 0, der, pos, pubKeyHeader.size); pos += pubKeyHeader.size
    System.arraycopy(xBytes, 0, der, pos, xBytes.size); pos += xBytes.size
    System.arraycopy(yBytes, 0, der, pos, yBytes.size)

    val privB64 = Base64Compat.encodeToString(der)
    val pubB64 = Base64Compat.encodeToString(kp.public.encoded)
    return Pair(privB64, pubB64)
}

suspend fun registerMasqueAccount(): MasqueCredentials? = withContext(Dispatchers.IO) {
    try {
        val random = SecureRandom()
        val dummyWgKey = ByteArray(32).also { random.nextBytes(it) }
        val dummyWgPubB64 = Base64Compat.encodeToString(dummyWgKey)
        val serialBytes = ByteArray(8).also { random.nextBytes(it) }
        val serialHex = serialBytes.joinToString("") { "%02x".format(it) }
        val tosFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val tos = tosFormat.format(Date())

        // 1. Register a fresh WARP device
        val regUrl = URL("https://api.cloudflareclient.com/v0a4471/reg")
        val regConn = (regUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("User-Agent", "WARP for Android")
            setRequestProperty("CF-Client-Version", "a-6.35-4471")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Connection", "Keep-Alive")
        }
        val regBody = JSONObject().apply {
            put("key", dummyWgPubB64)
            put("install_id", "")
            put("fcm_token", "")
            put("tos", tos)
            put("model", "PC")
            put("serial_number", serialHex)
            put("os_version", "")
            put("key_type", "curve25519")
            put("tunnel_type", "wireguard")
            put("locale", "en_US")
        }
        regConn.outputStream.use { os ->
            os.write(regBody.toString().toByteArray(Charsets.UTF_8))
        }
        val regCode = regConn.responseCode
        if (regCode != 200 && regCode != 201) {
            return@withContext null
        }
        val regJson = JSONObject(regConn.inputStream.bufferedReader().use { it.readText() })
        val deviceId = regJson.optString("id", "")
        val deviceToken = regJson.optString("token", "")
        if (deviceId.isEmpty() || deviceToken.isEmpty()) {
            return@withContext null
        }

        // 2. Generate EC P-256 keypair (SEC1 private key + PKIX public key)
        val (privSec1B64, pubPkixB64) = generateSec1EcP256KeyPair()

        // 3. Enroll MASQUE key via PATCH
        val enrollUrl = URL("https://api.cloudflareclient.com/v0a4471/reg/$deviceId")
        val enrollConn = (enrollUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            connectTimeout = 15000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("User-Agent", "WARP for Android")
            setRequestProperty("CF-Client-Version", "a-6.35-4471")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Connection", "Keep-Alive")
            setRequestProperty("Authorization", "Bearer $deviceToken")
        }
        val enrollBody = JSONObject().apply {
            put("key", pubPkixB64)
            put("key_type", "secp256r1")
            put("tunnel_type", "masque")
        }
        enrollConn.outputStream.use { os ->
            os.write(enrollBody.toString().toByteArray(Charsets.UTF_8))
        }
        val enrollCode = enrollConn.responseCode
        if (enrollCode != 200 && enrollCode != 201) {
            return@withContext null
        }
        val enrollJson = JSONObject(enrollConn.inputStream.bufferedReader().use { it.readText() })
        val config = enrollJson.optJSONObject("config") ?: return@withContext null
        val peer = config.optJSONArray("peers")?.optJSONObject(0) ?: return@withContext null

        val rawPeerPubKey = peer.optString("public_key", "")
        val peerPubKeyB64 = rawPeerPubKey
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\s".toRegex(), "")
        if (peerPubKeyB64.isEmpty()) {
            return@withContext null
        }

        val endpointObj = peer.optJSONObject("endpoint")
        val rawEndpoint = endpointObj?.optString("v4", "") ?: ""
        val endpoint = normalizeMasqueEndpoint(rawEndpoint)

        val addresses = config.optJSONObject("interface")?.optJSONObject("addresses")
        val ipv4 = addresses?.optString("v4", "")?.substringBefore("/")?.takeIf { it.isNotEmpty() } ?: "172.16.0.2"
        val ipv6 = addresses?.optString("v6", "")?.substringBefore("/") ?: ""

        MasqueCredentials(
            privateKey = privSec1B64,
            publicKey = peerPubKeyB64,
            ipv4 = ipv4,
            ipv6 = ipv6,
            endpoint = endpoint
        )
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

suspend fun registerWarpAccount(): WarpCredentials? = withContext(Dispatchers.IO) {
    try {
        // 1. Generate X25519 KeyPair using Android KeyPairGenerator (API 33+, fallback to BC on older)
        val kpg = try {
            KeyPairGenerator.getInstance("X25519")
        } catch (e: Exception) {
            KeyPairGenerator.getInstance("X25519", "BC")
        }
        val kp = kpg.generateKeyPair()
        
        // Extract raw 32-byte keys from PKCS#8 (48 bytes) and X.509 SubjectPublicKeyInfo (44 bytes) formats
        val privateEncoded = kp.private.encoded
        val publicEncoded = kp.public.encoded
        
        val privateKeyRaw = if (privateEncoded.size >= 32) {
            privateEncoded.takeLast(32).toByteArray()
        } else {
            privateEncoded
        }
        
        val publicKeyRaw = if (publicEncoded.size >= 32) {
            publicEncoded.takeLast(32).toByteArray()
        } else {
            publicEncoded
        }
        
        val privateKeyBase64 = Base64Compat.encodeToString(privateKeyRaw)
        val publicKeyBase64 = Base64Compat.encodeToString(publicKeyRaw)
        
        // 2. Register via Cloudflare API
        val url = URL("https://api.cloudflareclient.com/v0a1925/reg")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.setRequestProperty("User-Agent", "okhttp/3.12.1")
        
        val requestJson = JSONObject().apply {
            put("install_id", "")
            put("tos", "2020-09-01T00:00:00.000+02:00")
            put("key", publicKeyBase64)
            put("fcm_token", "")
            put("referrer", "")
            put("warp_enabled", true)
        }
        
        conn.outputStream.use { os ->
            os.write(requestJson.toString().toByteArray(Charsets.UTF_8))
        }
        
        val responseCode = conn.responseCode
        if (responseCode == 200 || responseCode == 201) {
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val responseJson = JSONObject(responseText)
            
            val config = responseJson.getJSONObject("config")
            val clientId = config.optString("client_id", "")
            val interfaceObj = config.getJSONObject("interface")
            val addresses = interfaceObj.getJSONObject("addresses")
            val v4Address = addresses.optString("v4", "")
            
            val finalIp = if (v4Address.isNotEmpty()) v4Address else "172.16.0.2/32"
            
            WarpCredentials(
                privateKey = privateKeyBase64,
                publicKey = publicKeyBase64,
                ipAddress = finalIp,
                clientId = clientId
            )
        } else {
            null
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

object Base64Compat {
    fun encodeToString(bytes: ByteArray): String {
        return try {
            val encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            if (encoded != null) {
                encoded.trim()
            } else {
                java.util.Base64.getEncoder().encodeToString(bytes).trim()
            }
        } catch (e: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes).trim()
        }
    }
}
