package io.github.nikolaevichsmor.avel.data

import android.content.Context
import com.google.gson.Gson
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

class StateRepository(context: Context) {
    private val store = CryptoStore(context.applicationContext)
    private val gson = Gson()
    private val fileName = "avel_state_v1.enc"
    private val lock = Any()

    private val _state = MutableStateFlow(loadInternal())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val current: AppState get() = _state.value

    private fun loadInternal(): AppState {
        return try {
            val bytes = store.readEncrypted(fileName) ?: return AppState()
            val json = String(bytes, Charsets.UTF_8)
            bytes.fill(0)
            gson.fromJson(json, AppState::class.java) ?: AppState()
        } catch (_: Exception) {
            AppState()
        }
    }

    private fun saveInternal(next: AppState) {
        val raw = gson.toJson(next).toByteArray(Charsets.UTF_8)
        store.writeEncrypted(fileName, raw)
        _state.value = next
    }

    fun update(transform: (AppState) -> AppState): AppState = synchronized(lock) {
        val next = transform(_state.value)
        saveInternal(next)
        next
    }

    fun selectNode(nodeId: String) = update { it.copy(selectedNodeId = nodeId) }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = update {
        it.copy(settings = transform(it.settings))
    }

    fun addManualNode(node: VlessNode) = update { s ->
        val filtered = s.nodes.filterNot { it.id == node.id }
        val nextNodes = listOf(node) + filtered
        s.copy(nodes = nextNodes, selectedNodeId = s.selectedNodeId ?: node.id)
    }

    fun removeNode(nodeId: String) = update { s ->
        val nextNodes = s.nodes.filterNot { it.id == nodeId }
        val nextSelected = if (s.selectedNodeId == nodeId) nextNodes.firstOrNull()?.id else s.selectedNodeId
        s.copy(nodes = nextNodes, selectedNodeId = nextSelected)
    }

    fun recordTcpPing(nodeId: String, tcpMs: Int?) = update { s ->
        val nextNodes = s.nodes.map { n ->
            if (n.id == nodeId) {
                n.copy(
                    lastTcpPingMs = tcpMs,
                    lastTcpPingFailed = tcpMs == null,
                    lastPingSource = "tcp",
                )
            } else {
                n
            }
        }
        s.copy(nodes = nextNodes)
    }

    fun recordRealPing(nodeId: String, realMs: Long?) = update { s ->
        val nextNodes = s.nodes.map { n ->
            if (n.id == nodeId) {
                n.copy(
                    lastRealPingMs = realMs,
                    lastRealPingFailed = realMs == null,
                    lastPingSource = "real",
                )
            } else {
                n
            }
        }
        s.copy(nodes = nextNodes)
    }

    fun addOrGetSubscription(url: String, sendHwid: Boolean): Subscription {
        val clean = url.trim()
        val id = subIdFor(clean)
        val existing = current.subscriptions.firstOrNull { it.id == id }
        if (existing != null) return existing
        val sub = Subscription(id = id, url = clean, sendHwid = sendHwid)
        update { s -> s.copy(subscriptions = s.subscriptions + sub) }
        return sub
    }

    fun setSubscriptionHwid(subId: String, enabled: Boolean) = update { s ->
        s.copy(subscriptions = s.subscriptions.map { if (it.id == subId) it.copy(sendHwid = enabled) else it })
    }

    fun applySubscriptionResult(result: SubscriptionFetchResult): Boolean {
        if (!result.isSuccess) return false
        if (result.notModified) {
            update { s ->
                s.copy(
                    subscriptions = s.subscriptions.map {
                        if (it.id == result.updatedSub.id) result.updatedSub else it
                    },
                )
            }
            return true
        }
        update { s -> SubscriptionMerger.merge(s, result.updatedSub, result.nodes) }
        return true
    }

    fun removeSubscription(subId: String) = update { s -> SubscriptionMerger.removeSubscription(s, subId) }

    companion object {
        fun subIdFor(url: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            return "sub_" + digest.take(6).joinToString("") { "%02x".format(it) }
        }
    }
}
