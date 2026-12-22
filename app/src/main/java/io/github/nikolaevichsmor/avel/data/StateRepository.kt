package io.github.nikolaevichsmor.avel.data

import android.content.Context
import com.google.gson.Gson
import io.github.nikolaevichsmor.avel.model.AppSettings
import io.github.nikolaevichsmor.avel.model.AppState
import io.github.nikolaevichsmor.avel.model.Subscription
import io.github.nikolaevichsmor.avel.model.VlessNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class StateRepository(context: Context) {
    private val store = CryptoStore(context.applicationContext)
    private val gson = Gson()
    private val fileName = "avel_state_v1.enc"
    private val lock = Any()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val pendingWrite = AtomicReference<AppState?>(null)
    private val writerScheduled = AtomicBoolean(false)

    @Volatile
    private var readBlockedOnError = false

    private val _storageLoadError = MutableStateFlow(false)
    val storageLoadError: StateFlow<Boolean> = _storageLoadError.asStateFlow()

    private val _state = MutableStateFlow(loadInternal())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val current: AppState get() = _state.value

    private fun loadInternal(): AppState {
        return try {
            val res = store.readEncryptedWithStatus(fileName)
            when (res.status) {
                CryptoStore.ReadStatus.MISSING -> {
                    readBlockedOnError = false
                    _storageLoadError.value = false
                    AppState()
                }
                CryptoStore.ReadStatus.ERROR -> {
                    readBlockedOnError = true
                    _storageLoadError.value = true
                    AppState()
                }
                CryptoStore.ReadStatus.OK -> {
                    val bytes = res.bytes ?: return AppState()
                    val json = String(bytes, Charsets.UTF_8)
                    bytes.fill(0)
                    val parsed = gson.fromJson(json, AppState::class.java)
                    if (parsed == null) {
                        readBlockedOnError = true
                        _storageLoadError.value = true
                        AppState()
                    } else {
                        readBlockedOnError = false
                        _storageLoadError.value = false
                        parsed
                    }
                }
            }
        } catch (_: Exception) {
            readBlockedOnError = true
            _storageLoadError.value = true
            AppState()
        }
    }

    private fun schedulePersist(next: AppState) {
        pendingWrite.set(next)
        if (!writerScheduled.compareAndSet(false, true)) return
        writerScope.launch {
            drainPendingWrites()
        }
    }

    private fun drainPendingWrites() {
        try {
            while (true) {
                val snapshot = pendingWrite.getAndSet(null) ?: break
                if (readBlockedOnError) {
                    val check = store.readEncryptedWithStatus(fileName)
                    check.bytes?.fill(0)
                    if (check.status == CryptoStore.ReadStatus.ERROR) {
                        // Preserve existing encrypted state on disk until Keystore unlocks cleanly.
                        continue
                    }
                    readBlockedOnError = false
                    _storageLoadError.value = false
                }
                try {
                    val raw = gson.toJson(snapshot).toByteArray(Charsets.UTF_8)
                    store.writeEncrypted(fileName, raw)
                } catch (_: Exception) {
                }
            }
        } finally {
            writerScheduled.set(false)
            if (pendingWrite.get() != null && writerScheduled.compareAndSet(false, true)) {
                writerScope.launch { drainPendingWrites() }
            }
        }
    }

    fun update(transform: (AppState) -> AppState): AppState = synchronized(lock) {
        val next = transform(_state.value)
        _state.value = next
        schedulePersist(next)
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
