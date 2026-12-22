package io.github.nikolaevichsmor.avel

import com.google.gson.Gson
import com.google.gson.JsonParser
import io.github.nikolaevichsmor.avel.core.DebugLogBuffer
import io.github.nikolaevichsmor.avel.core.XrayConfigBuilder
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.DomainStrategyMode
import io.github.nikolaevichsmor.avel.model.Ipv6Mode
import io.github.nikolaevichsmor.avel.model.PerAppMode
import io.github.nikolaevichsmor.avel.model.ThemeMode
import io.github.nikolaevichsmor.avel.model.VlessNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderTest {

    private val xhttpNode = VlessNode(
        id = "n1",
        name = "Test XHTTP",
        address = "archive.example.org",
        port = 443,
        uuid = "11111111-1111-1111-1111-111111111111",
        network = "xhttp",
        security = "reality",
        sni = "archive.example.org",
        fingerprint = "firefox",
        publicKey = "testKey",
        shortId = "8b23c25e5500f23f",
        spiderX = "/",
        path = "/api/v1/stream",
        mode = "auto",
        flow = "should-be-dropped-for-xhttp",
        extraJson = """{"xmux":{"maxConnections":"1-2"}}""",
    )

    @Test
    fun nativeTunConfigDisablesAccessLogSocksApiAndGeo() {
        val json = XrayConfigBuilder.buildTunnelConfig(
            node = xhttpNode,
            blockQuic = true,
            mtu = 1280,
        )
        assertFalse(json.contains("HandlerService"))
        assertFalse(json.contains("geoip:"))
        assertFalse(json.contains("geosite:"))
        assertFalse(json.contains("\"protocol\":\"socks\""))
        assertFalse(json.contains("should-be-dropped-for-xhttp"))

        val root = JsonParser.parseString(json).asJsonObject
        val log = root.getAsJsonObject("log")
        assertEquals("none", log.get("access").asString)
        assertEquals("warning", log.get("loglevel").asString)

        val inbound = root.getAsJsonArray("inbounds")[0].asJsonObject
        assertEquals("tun", inbound.get("protocol").asString)
        // Clamped to >= 1400 to avoid MTU < 1400 VPN heuristics.
        assertEquals(1400, inbound.getAsJsonObject("settings").get("MTU").asInt)

        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")
        // Default ipv6Mode = BLOCK: LAN (v4+v6) -> IPv6 ::/0 block -> Block QUIC.
        assertEquals("direct", rules[0].asJsonObject.get("outboundTag").asString)
        assertTrue(rules[0].asJsonObject.getAsJsonArray("ip").toString().contains("192.168.0.0/16"))
        assertTrue(rules[0].asJsonObject.getAsJsonArray("ip").toString().contains("fe80::/10"))
        assertEquals("::/0", rules[1].asJsonObject.getAsJsonArray("ip")[0].asString)
        assertEquals("block", rules[1].asJsonObject.get("outboundTag").asString)
        assertEquals("udp", rules[2].asJsonObject.get("network").asString)
        assertEquals("443", rules[2].asJsonObject.get("port").asString)
        assertEquals("block", rules[2].asJsonObject.get("outboundTag").asString)
    }

    @Test
    fun bypassLanDisabledAndBypassRuStayZeroGeo() {
        val json = XrayConfigBuilder.buildTunnelConfig(
            node = xhttpNode,
            blockQuic = false,
            mtu = 1500,
            bypassLan = false,
            bypassRu = true,
        )
        assertFalse(json.contains("geoip:"))
        assertFalse(json.contains("geosite:"))
        val rules = JsonParser.parseString(json).asJsonObject
            .getAsJsonObject("routing").getAsJsonArray("rules")
        // Default ipv6Mode = BLOCK: ::/0 block -> Bypass RU -> Proxy.
        assertEquals(3, rules.size())
        assertEquals("::/0", rules[0].asJsonObject.getAsJsonArray("ip")[0].asString)
        assertEquals("block", rules[0].asJsonObject.get("outboundTag").asString)
        val ruDomains = rules[1].asJsonObject.getAsJsonArray("domain").toString()
        assertEquals("direct", rules[1].asJsonObject.get("outboundTag").asString)
        assertTrue(ruDomains.contains("domain:ru"))
        assertTrue(ruDomains.contains("domain:xn--p1ai"))
        assertTrue(ruDomains.contains("domain:vk.com"))
        assertEquals("proxy", rules[2].asJsonObject.get("outboundTag").asString)
    }

    @Test
    fun bypassRuComposesWithPerServerCustomRulesAndSkipsMissingNodes() {
        val bad = XrayConfigBuilder.parseRuleEntries("geosite:ru\ngeoip:private\nnot a domain")
        assertEquals(2, bad.geoLines.size)
        assertEquals(listOf("not a domain"), bad.invalidLines)

        val youtubeNode = xhttpNode.copy(
            id = "n2",
            name = "Second Node",
            address = "yt.example.org",
        )
        val rulesList = listOf(
            CustomRouteRule("r1", "ads.example.net", CustomRouteRule.TARGET_BLOCK),
            CustomRouteRule("r2", "bank.example.org", CustomRouteRule.TARGET_DIRECT),
            CustomRouteRule("r3", "youtube.com, googlevideo.com", CustomRouteRule.nodeTarget("n2")),
            CustomRouteRule("r4", "deleted.example.com", CustomRouteRule.nodeTarget("missing_id")),
            CustomRouteRule("r5", "news.example.com", CustomRouteRule.TARGET_PROXY),
            CustomRouteRule("r6", "off.example.com", CustomRouteRule.TARGET_BLOCK, enabled = false),
        )

        val json = XrayConfigBuilder.buildTunnelConfig(
            node = xhttpNode,
            blockQuic = true,
            mtu = 1500,
            bypassLan = true,
            bypassRu = true,
            customRules = rulesList,
            allNodes = listOf(xhttpNode, youtubeNode),
        )
        val root = JsonParser.parseString(json).asJsonObject
        val outbounds = root.getAsJsonArray("outbounds")
        val outboundTags = (0 until outbounds.size()).map { outbounds[it].asJsonObject.get("tag").asString }
        assertEquals(listOf("proxy", "direct", "block", "node_n2"), outboundTags)

        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")
        val tags = (0 until rules.size()).map { rules[it].asJsonObject.get("outboundTag").asString }
        // Block -> LAN -> IPv6 ::/0 Block -> Direct -> QUIC -> Specific server (node_n2) -> Active server -> Bypass RU -> Proxy
        assertEquals(listOf("block", "direct", "block", "direct", "block", "node_n2", "proxy", "direct", "proxy"), tags)
        assertFalse(json.contains("off.example.com"))
        assertFalse(json.contains("missing_id"))
    }

    @Test
    fun effectiveDnsAndLegacyGsonDefaultsWork() {
        assertEquals("1.1.1.1", XrayConfigBuilder.effectiveDnsServer("1.1.1.1", adBlockEnabled = false))
        assertEquals("94.140.14.14", XrayConfigBuilder.effectiveDnsServer("1.1.1.1", adBlockEnabled = true))
        assertEquals("1.1.1.1", XrayConfigBuilder.effectiveDnsServer("bad-ip", adBlockEnabled = false))

        val legacy = Gson().fromJson(
            """{"blockQuic":true,"mtu":1500,"dnsServer":"8.8.8.8","routingMode":"bypass_ru","customBlockRules":"ads.example"}""",
            AppSettings::class.java,
        )
        assertTrue(legacy.isBypassLanEnabled)
        assertTrue(legacy.isBypassRuEnabled)
        assertEquals(PerAppMode.ALL, legacy.effectivePerAppMode)
        assertFalse(legacy.adBlockEnabled)
        val migrated = legacy.effectiveCustomRules()
        assertEquals(1, migrated.size)
        assertEquals(CustomRouteRule.TARGET_BLOCK, migrated[0].target)
        assertEquals("ads.example", migrated[0].pattern)
    }

    @Test
    fun appBasedRulesEmitProcessUidEntriesSeparatelyAndStayLegacySafe() {
        val secondNode = xhttpNode.copy(id = "n2", name = "Albania", address = "al.example.org")
        val rulesList = listOf(
            CustomRouteRule(
                id = "app_yt",
                pattern = "",
                target = CustomRouteRule.nodeTarget("n2"),
                packages = listOf("com.google.android.youtube", "missing.pkg"),
            ),
            CustomRouteRule(
                id = "mixed",
                pattern = "example.org",
                target = CustomRouteRule.TARGET_DIRECT,
                packages = listOf("org.telegram.messenger"),
            ),
        )
        val json = XrayConfigBuilder.buildTunnelConfig(
            node = xhttpNode,
            blockQuic = true,
            mtu = 1500,
            bypassLan = true,
            bypassRu = true,
            customRules = rulesList,
            allNodes = listOf(xhttpNode, secondNode),
            appUids = mapOf(
                "com.google.android.youtube" to 10325,
                "org.telegram.messenger" to 10200,
            ),
        )
        val root = JsonParser.parseString(json).asJsonObject
        val outbounds = root.getAsJsonArray("outbounds")
        val outboundTags = (0 until outbounds.size()).map { outbounds[it].asJsonObject.get("tag").asString }
        assertTrue(outboundTags.contains("node_n2"))

        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")
        // LAN -> IPv6 ::/0 block -> mixed domain (direct) -> mixed process (direct) -> QUIC (block) -> app_yt (node_n2) -> Bypass RU -> proxy
        val tags = (0 until rules.size()).map { rules[it].asJsonObject.get("outboundTag").asString }
        assertEquals(listOf("direct", "block", "direct", "direct", "block", "node_n2", "direct", "proxy"), tags)

        val ytRule = rules[5].asJsonObject
        assertEquals("10325", ytRule.getAsJsonArray("process")[0].asString)
        assertEquals(1, ytRule.getAsJsonArray("process").size())
        assertFalse(ytRule.has("domain"))

        // Legacy CustomRouteRule JSON without packages field deserializes safely.
        val legacyRule = Gson().fromJson(
            """{"id":"r1","pattern":"youtube.com","target":"proxy","enabled":true}""",
            CustomRouteRule::class.java,
        )
        assertTrue(legacyRule.effectivePackages.isEmpty())
    }

    @Test
    fun ipv6BlockDomainStrategySplitDnsAndDebugLogWork() {
        val json = XrayConfigBuilder.buildTunnelConfig(
            node = xhttpNode,
            blockQuic = true,
            mtu = 1500,
            bypassLan = true,
            bypassRu = true,
            ipv6Mode = Ipv6Mode.BLOCK,
            domainStrategy = DomainStrategyMode.IP_IF_NON_MATCH,
            effectiveDns = "76.76.2.2",
            splitRuDns = true,
            debugLogEnabled = true,
        )
        val root = JsonParser.parseString(json).asJsonObject
        assertEquals("debug", root.getAsJsonObject("log").get("loglevel").asString)
        assertEquals("none", root.getAsJsonObject("log").get("access").asString)
        assertEquals("IPIfNonMatch", root.getAsJsonObject("routing").get("domainStrategy").asString)
        assertEquals("76.76.2.2", XrayConfigBuilder.effectiveDnsServer("1.1.1.1", adBlockEnabled = true, adBlockDns = "76.76.2.2"))
        assertEquals("94.140.14.14", XrayConfigBuilder.effectiveDnsServer("1.1.1.1", adBlockEnabled = true, adBlockDns = "bad"))

        val dnsObj = root.getAsJsonObject("dns")
        assertEquals("UseIPv4", dnsObj.get("queryStrategy").asString)
        val servers = dnsObj.getAsJsonArray("servers")
        assertEquals("77.88.8.8", servers[0].asJsonObject.get("address").asString)
        assertEquals("76.76.2.2", servers[1].asString)

        val outbounds = root.getAsJsonArray("outbounds")
        assertTrue((0 until outbounds.size()).any { outbounds[it].asJsonObject.get("tag").asString == "dns-out" })

        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")
        assertTrue(rules[0].asJsonObject.getAsJsonArray("ip").toString().contains("fe80::/10"))
        assertEquals("::/0", rules[1].asJsonObject.getAsJsonArray("ip")[0].asString)
        assertEquals("block", rules[1].asJsonObject.get("outboundTag").asString)
        // DNS hijack MUST be scoped to tun-in to prevent internal DNS loop.
        val dnsHijack = rules[2].asJsonObject
        assertEquals("dns-out", dnsHijack.get("outboundTag").asString)
        assertEquals("tun-in", dnsHijack.getAsJsonArray("inboundTag")[0].asString)
    }

    @Test
    fun debugLogBufferRedactsSecrets() {
        val redacted = DebugLogBuffer.redact(
            "connect https://example.org/sub/abc uuid=11111111-1111-1111-1111-111111111111&pbk=SECRET123&encryption=mlkem768.SECRETKEY",
        )
        assertFalse(redacted.contains("example.org"))
        assertFalse(redacted.contains("11111111"))
        assertFalse(redacted.contains("SECRET123"))
        assertFalse(redacted.contains("SECRETKEY"))
        assertTrue(redacted.contains("encryption=[redacted]"))
    }

    @Test
    fun rawFlowIsPreservedAndMalformedExtraIsIgnored() {
        val rawNode = xhttpNode.copy(
            network = "raw",
            flow = "xtls-rprx-vision",
            extraJson = "",
        )
        val rawJson = XrayConfigBuilder.buildTunnelConfig(rawNode, blockQuic = false, mtu = 1500)
        assertTrue(rawJson.contains("\"flow\":\"xtls-rprx-vision\""))

        val badExtraNode = xhttpNode.copy(extraJson = "{not-valid-json")
        val badExtraJson = XrayConfigBuilder.buildTunnelConfig(badExtraNode, blockQuic = false, mtu = 1500)
        val outbound = JsonParser.parseString(badExtraJson).asJsonObject
            .getAsJsonArray("outbounds")[0].asJsonObject
        assertFalse(outbound.getAsJsonObject("streamSettings").getAsJsonObject("xhttpSettings").has("extra"))

        val defaultSettings = AppSettings()
        assertEquals(Ipv6Mode.BLOCK, defaultSettings.effectiveIpv6Mode)
        assertTrue(defaultSettings.isAppAutoUpdateCheckEnabled)
    }

    @Test
    fun probeConfigHasNoAccessLogAndNoInbound() {
        val json = XrayConfigBuilder.buildProbeConfig(xhttpNode)
        val root = JsonParser.parseString(json).asJsonObject
        assertEquals("none", root.getAsJsonObject("log").get("access").asString)
        assertTrue(!root.has("inbounds"))
    }
}
