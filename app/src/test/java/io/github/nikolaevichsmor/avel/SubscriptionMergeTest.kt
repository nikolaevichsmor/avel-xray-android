package io.github.nikolaevichsmor.avel

import io.github.nikolaevichsmor.avel.data.SubscriptionFetcher
import io.github.nikolaevichsmor.avel.data.SubscriptionMerger
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.CustomRouteRule
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class SubscriptionMergeTest {

    private fun node(id: String, subId: String?, tcp: Int? = null) = VlessNode(
        id = id,
        name = id,
        address = "example.org",
        port = 443,
        uuid = "00000000-0000-0000-0000-000000000001",
        sourceSubId = subId,
        lastTcpPingMs = tcp,
    )

    @Test
    fun emptyIncomingNeverWipesCachedNodes() {
        val sub = Subscription(id = "sub_1", url = "https://example.org/sub")
        val state = AppState(
            nodes = listOf(node("n1", "sub_1", tcp = 42)),
            subscriptions = listOf(sub),
            selectedNodeId = "n1",
        )
        val merged = SubscriptionMerger.merge(state, sub, emptyList())
        assertEquals(1, merged.nodes.size)
        assertEquals("n1", merged.selectedNodeId)
    }

    @Test
    fun preservesManualNodesAndPingCacheOnRefresh() {
        val sub = Subscription(id = "sub_1", url = "https://example.org/sub")
        val state = AppState(
            nodes = listOf(
                node("manual_1", null, tcp = 15),
                node("sub_a", "sub_1", tcp = 55),
                node("sub_old", "sub_1", tcp = 90),
            ),
            subscriptions = listOf(sub),
            selectedNodeId = "sub_a",
        )
        val merged = SubscriptionMerger.merge(
            state,
            sub.copy(title = "My Sub"),
            listOf(node("sub_a", "sub_1"), node("sub_new", "sub_1")),
        )
        assertEquals(listOf("manual_1", "sub_a", "sub_new"), merged.nodes.map { it.id })
        assertEquals(55, merged.nodes.first { it.id == "sub_a" }.lastTcpPingMs)
        assertEquals("sub_a", merged.selectedNodeId)
        assertEquals("My Sub", merged.subscriptions.first().title)
    }

    @Test
    fun preservesFailureStateAndParsesEtagHeaders() {
        val sub = Subscription(id = "sub_1", url = "https://example.org/sub")
        val updated = SubscriptionFetcher.parseHeaders(
            sub,
            mapOf(
                "ETag" to listOf("\"abc123\""),
                "Last-Modified" to listOf("Fri, 18 Dec 2026 12:00:00 GMT"),
            ),
        )
        assertEquals("\"abc123\"", updated.etag)
        assertEquals("Fri, 18 Dec 2026 12:00:00 GMT", updated.lastModified)

        val state = AppState(
            nodes = listOf(node("n1", "sub_1").copy(lastRealPingFailed = true)),
            subscriptions = listOf(sub),
            selectedNodeId = "n1",
        )
        val merged = SubscriptionMerger.merge(state, updated, listOf(node("n1", "sub_1")))
        assertTrue(merged.nodes.first().lastRealPingFailed)
    }

    @Test
    fun remapsSelectedNodeAndCustomRulesByUniqueNameOnMigration() {
        val sub = Subscription(id = "sub_1", url = "https://example.org/sub")
        val oldAl = node("old_al", "sub_1").copy(name = "Tirana, Albania", address = "1.1.1.1")
        val oldMd = node("old_md", "sub_1").copy(name = "Chisinau, Moldova", address = "2.2.2.2")
        val newAl = node("new_al", "sub_1").copy(name = "Tirana, Albania", address = "portal.example.org")
        val newMd = node("new_md", "sub_1").copy(name = "Chisinau, Moldova", address = "md.example.org")

        val state = AppState(
            nodes = listOf(oldAl, oldMd),
            subscriptions = listOf(sub),
            selectedNodeId = "old_md",
            settings = AppSettings(
                customRules = listOf(
                    CustomRouteRule(
                        id = "r_yt",
                        pattern = "youtube.com",
                        target = CustomRouteRule.nodeTarget("old_al"),
                    ),
                ),
            ),
        )
        val merged = SubscriptionMerger.merge(state, sub, listOf(newAl, newMd))
        assertEquals("new_md", merged.selectedNodeId)
        assertEquals(
            CustomRouteRule.nodeTarget("new_al"),
            merged.settings.customRules!!.first().target,
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun decodesUnpaddedStandardAndUrlSafeBase64AndProfileTitle() {
        val sample = "vless://11111111-1111-1111-1111-111111111111@example.org:443?type=tcp&security=none#Node"
        val stdNoPad = Base64.Default.withPadding(Base64.PaddingOption.ABSENT).encode(sample.toByteArray())
        val urlSafeNoPad = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(sample.toByteArray())
        assertEquals(sample, SubscriptionFetcher.decodeSubscriptionBody(stdNoPad))
        assertEquals(sample, SubscriptionFetcher.decodeSubscriptionBody(urlSafeNoPad))

        val encodedTitle = Base64.Default.encode("My Profile".toByteArray(Charsets.UTF_8))
        val sub = Subscription(id = "sub_1", url = "https://example.org/sub")
        val updated = SubscriptionFetcher.parseHeaders(sub, mapOf("Profile-Title" to listOf("base64:$encodedTitle")))
        assertEquals("My Profile", updated.title)
    }
}
