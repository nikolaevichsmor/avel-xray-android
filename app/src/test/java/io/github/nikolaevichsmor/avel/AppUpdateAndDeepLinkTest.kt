package io.github.nikolaevichsmor.avel

import io.github.nikolaevichsmor.avel.model.DeepLinkParser
import io.github.nikolaevichsmor.avel.model.DeepLinkTarget
import io.github.nikolaevichsmor.avel.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class AppUpdateAndDeepLinkTest {

    private val validSha = "a".repeat(64)

    @Test
    fun validatesAllowedUpdateHostsOnly() {
        assertTrue(AppUpdateManager.isAllowedUpdateUrl("https://github.com/nikolaevichsmor/avel-xray-android/releases/latest/download/update.json"))
        assertTrue(AppUpdateManager.isAllowedUpdateUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertTrue(AppUpdateManager.isAllowedUpdateUrl("https://release-assets.githubusercontent.com/bar.apk"))
        assertFalse(AppUpdateManager.isAllowedUpdateUrl("http://github.com/foo"))
        assertFalse(AppUpdateManager.isAllowedUpdateUrl("https://evil.example.org/update.json"))
        assertFalse(AppUpdateManager.isAllowedUpdateUrl("https://github.com.evil.org/update.json"))
    }

    @Test
    fun parsesManifestAndSelectsBestAbi() {
        val json = """
            {
              "versionCode": 7,
              "versionName": "1.0.2",
              "tag": "v1.0.2",
              "minSdk": 24,
              "notes": "Bug fixes.",
              "assets": {
                "arm64-v8a": {
                  "name": "avel-v1.0.2-arm64-v8a.apk",
                  "url": "https://github.com/nikolaevichsmor/avel-xray-android/releases/download/v1.0.2/avel-v1.0.2-arm64-v8a.apk",
                  "sha256": "$validSha",
                  "size": 43000000
                },
                "universal": {
                  "name": "avel-v1.0.2-universal.apk",
                  "url": "https://github.com/nikolaevichsmor/avel-xray-android/releases/download/v1.0.2/avel-v1.0.2-universal.apk",
                  "sha256": "$validSha",
                  "size": 78000000
                }
              }
            }
        """.trimIndent()

        val arm64 = AppUpdateManager.parseUpdateManifest(json, arrayOf("arm64-v8a", "armeabi-v7a"), 6, 34)
        assertNotNull(arm64)
        assertEquals("avel-v1.0.2-arm64-v8a.apk", arm64!!.asset.name)
        assertEquals("1.0.2", arm64.versionName)

        val fallback = AppUpdateManager.parseUpdateManifest(json, arrayOf("x86_64"), 6, 34)
        assertNotNull(fallback)
        assertEquals("avel-v1.0.2-universal.apk", fallback!!.asset.name)

        // Same or older version returns null
        assertNull(AppUpdateManager.parseUpdateManifest(json, arrayOf("arm64-v8a"), 7, 34))
        // Device SDK below minSdk returns null
        assertNull(AppUpdateManager.parseUpdateManifest(json, arrayOf("arm64-v8a"), 6, 23))

        // Disallowed host rejected
        val badHost = json.replace("https://github.com/", "https://evil.example.org/")
        assertNull(AppUpdateManager.parseUpdateManifest(badHost, arrayOf("arm64-v8a"), 6, 34))

        // Invalid SHA-256 rejected
        val badSha = json.replace(validSha, "short")
        assertNull(AppUpdateManager.parseUpdateManifest(badSha, arrayOf("arm64-v8a"), 6, 34))
    }

    @Test
    fun parsesSupportedDeepLinksAndRejectsUnsafeSchemes() {
        val subPath = DeepLinkParser.parse("avel://import/https://example.org/sub/token123")
        assertTrue(subPath is DeepLinkTarget.SubscriptionUrl)
        assertEquals("https://example.org/sub/token123", (subPath as DeepLinkTarget.SubscriptionUrl).url)
        assertEquals("example.org", subPath.host)

        val encodedSub = URLEncoder.encode("https://sub.example.org/s/abc", "UTF-8")
        val subQuery = DeepLinkParser.parse("avel://install-config?url=$encodedSub&name=Work")
        assertTrue(subQuery is DeepLinkTarget.SubscriptionUrl)
        assertEquals("Work", (subQuery as DeepLinkTarget.SubscriptionUrl).title)
        assertEquals("https://sub.example.org/s/abc", subQuery.url)

        val vless = "vless://11111111-1111-1111-1111-111111111111@portal.example.org:443?type=tcp&security=none#MyNode"
        val nodeLink = DeepLinkParser.parse("avel://add/$vless")
        assertTrue(nodeLink is DeepLinkTarget.VlessLink)
        assertEquals("MyNode", (nodeLink as DeepLinkTarget.VlessLink).nodeName)

        assertNull(DeepLinkParser.parse("avel://import/http://example.org/sub/abc"))
        assertNull(DeepLinkParser.parse("avel://import/file:///etc/passwd"))
        assertNull(DeepLinkParser.parse("avel://import/javascript:alert(1)"))
        assertNull(DeepLinkParser.parse("avel://unknown/https://example.org/sub/abc"))
        assertNull(DeepLinkParser.parse("https://example.org/sub/abc"))
    }
}
