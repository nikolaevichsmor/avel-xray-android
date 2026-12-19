package io.github.nikolaevichsmor.avel

import io.github.nikolaevichsmor.avel.data.SubscriptionFetcher
import io.github.nikolaevichsmor.avel.data.SubscriptionMerger
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
