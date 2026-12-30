package com.hambalapps.chameleon.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun compareVersions_handlesSemVerAndSuffixes() {
        assertTrue(AppUpdater.compareVersions("v1.10.0", "v1.9.1") > 0)
        assertTrue(AppUpdater.compareVersions("v2.0.0", "v1.99.9") > 0)
        assertTrue(AppUpdater.compareVersions("v1.8.6", "v1.10.0") < 0)
        assertTrue(AppUpdater.compareVersions("1.10", "1.10.0") == 0)
        assertEquals(0, AppUpdater.compareVersions("v1.10.0", "1.10.0-special"))
        assertTrue(AppUpdater.compareVersions("v1.10.1-beta", "v1.10.0") > 0)
    }

    @Test
    fun selectBestApkAsset_prefersExactAbiAndIsolatesFlavors() {
        val assets = listOf(
            ReleaseAsset("Chameleon-standard-arm64-v8a-release.apk", "https://example.com/arm64", 85_000_000),
            ReleaseAsset("Chameleon-standard-armeabi-v7a-release.apk", "https://example.com/armv7", 80_000_000),
            ReleaseAsset("Chameleon-standard-x86_64-release.apk", "https://example.com/x64", 91_000_000),
            ReleaseAsset("Chameleon-standard-x86-release.apk", "https://example.com/x86", 83_000_000),
            ReleaseAsset("Chameleon-standard-universal-release.apk", "https://example.com/univ", 317_000_000),
            ReleaseAsset("Chameleon-special-arm64-v8a-release.apk", "https://example.com/spec-arm64", 85_000_000)
        )

        val arm64 = AppUpdater.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"), isSpecial = false)
        assertEquals("Chameleon-standard-arm64-v8a-release.apk", arm64?.name)
        assertEquals("arm64-v8a", arm64?.abiLabel)

        val x86 = AppUpdater.selectBestApkAsset(assets, listOf("x86"), isSpecial = false)
        assertEquals("Chameleon-standard-x86-release.apk", x86?.name)
        assertEquals("x86", x86?.abiLabel)

        val x8664 = AppUpdater.selectBestApkAsset(assets, listOf("x86_64"), isSpecial = false)
        assertEquals("Chameleon-standard-x86_64-release.apk", x8664?.name)
        assertEquals("x86_64", x8664?.abiLabel)

        val fallback = AppUpdater.selectBestApkAsset(assets, listOf("mips64"), isSpecial = false)
        assertEquals("Chameleon-standard-universal-release.apk", fallback?.name)
        assertEquals("universal", fallback?.abiLabel)

        val specialArm64 = AppUpdater.selectBestApkAsset(assets, listOf("arm64-v8a"), isSpecial = true)
        assertEquals("Chameleon-special-arm64-v8a-release.apk", specialArm64?.name)

        val specialMissing = AppUpdater.selectBestApkAsset(
            assets.filterNot { it.name.contains("special") },
            listOf("arm64-v8a"),
            isSpecial = true
        )
        assertNull(specialMissing)
    }

    @Test
    fun parseLatestRelease_returnsInfoOnlyWhenNewerAndFindsChecksums() {
        val json = """
            {
              "tag_name": "v1.11.0",
              "html_url": "https://github.com/Rabkaps/Chameleon/releases/tag/v1.11.0",
              "body": "Built-in updater added.",
              "assets": [
                {
                  "name": "Chameleon-standard-arm64-v8a-release.apk",
                  "browser_download_url": "https://github.com/Rabkaps/Chameleon/releases/download/v1.11.0/Chameleon-standard-arm64-v8a-release.apk",
                  "size": 86000000
                },
                {
                  "name": "SHA256SUMS.txt",
                  "browser_download_url": "https://github.com/Rabkaps/Chameleon/releases/download/v1.11.0/SHA256SUMS.txt",
                  "size": 512
                }
              ]
            }
        """.trimIndent()

        val newer = AppUpdater.parseLatestRelease(json, "v1.10.0", listOf("arm64-v8a"), isSpecial = false)
        assertNotNull(newer)
        assertEquals("v1.11.0", newer?.tagName)
        assertEquals("1.11.0", newer?.versionName)
        assertEquals("Chameleon-standard-arm64-v8a-release.apk", newer?.matchedAsset?.name)
        assertNotNull(newer?.checksumUrl)

        val same = AppUpdater.parseLatestRelease(json, "v1.11.0", listOf("arm64-v8a"), isSpecial = false)
        assertNull(same)

        val older = AppUpdater.parseLatestRelease(json, "v1.12.0", listOf("arm64-v8a"), isSpecial = false)
        assertNull(older)
    }

    @Test
    fun parseSha256Sums_extractsMatchingHash() {
        val hashA = "a".repeat(64)
        val hashB = "B".repeat(64)
        val content = """
            $hashA  Chameleon-standard-arm64-v8a-release.apk
            $hashB *Chameleon-standard-x86_64-release.apk
        """.trimIndent()

        assertEquals(hashA, AppUpdater.parseSha256Sums(content, "Chameleon-standard-arm64-v8a-release.apk"))
        assertEquals(hashB.lowercase(), AppUpdater.parseSha256Sums(content, "Chameleon-standard-x86_64-release.apk"))
        assertNull(AppUpdater.parseSha256Sums(content, "Chameleon-standard-missing.apk"))
    }
}
