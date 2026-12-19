package io.github.nikolaevichsmor.avel.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Debug
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class TunnelPhase {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR,
}

data class TunnelSnapshot(
    val phase: TunnelPhase = TunnelPhase.STOPPED,
    val activeNodeName: String = "",
    val mtu: Int = 1500,
    val message: String = "",
    val connectedSinceElapsedMs: Long? = null,
)

object TunnelState {
    private val _snapshot = MutableStateFlow(TunnelSnapshot())
    val snapshot: StateFlow<TunnelSnapshot> = _snapshot.asStateFlow()

    val isActive: Boolean
        get() = _snapshot.value.phase == TunnelPhase.RUNNING || _snapshot.value.phase == TunnelPhase.STARTING

    fun update(transform: (TunnelSnapshot) -> TunnelSnapshot) {
        _snapshot.value = transform(_snapshot.value)
    }

    fun readProcessRssMb(): Double? {
        return try {
            val parts = File("/proc/self/statm").readText().trim().split(' ')
            if (parts.size < 2) return null
            val rssPages = parts[1].toLongOrNull() ?: return null
            val pageSize = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
            (rssPages * pageSize) / (1024.0 * 1024.0)
        } catch (_: Exception) {
            null
        }
    }

    fun readProcessPssMb(): Double? {
        return try {
            val mi = Debug.MemoryInfo()
            Debug.getMemoryInfo(mi)
            mi.totalPss / 1024.0
        } catch (_: Exception) {
            null
        }
    }

    fun readLastExitReason(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "n/a (Android < 11)"
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return "unknown"
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 1)
            val info = reasons.firstOrNull() ?: return "none recorded"
            val label = when (info.reason) {
                ApplicationExitInfo.REASON_USER_REQUESTED -> "user_requested"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory_kill"
                ApplicationExitInfo.REASON_CRASH -> "crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native_crash"
                ApplicationExitInfo.REASON_ANR -> "anr"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive_cpu_or_resource"
                ApplicationExitInfo.REASON_EXIT_SELF -> "exit_self"
                ApplicationExitInfo.REASON_SIGNALED -> "signaled"
                else -> "reason_${info.reason}"
            }
            val desc = info.description?.take(60).orEmpty()
            if (desc.isNotEmpty()) "$label ($desc)" else label
        } catch (_: Exception) {
            "unavailable"
        }
    }
}
