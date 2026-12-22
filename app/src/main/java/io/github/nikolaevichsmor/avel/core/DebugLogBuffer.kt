package io.github.nikolaevichsmor.avel.core

import android.os.Process
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugLogBuffer {
    private const val MAX_LINES = 200
    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private var hiddenPidLines: Set<String> = emptySet()

    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val SECRET_PARAM_REGEX = Regex("""(pbk|sid|spx|token|key|password|encryption)=[^&\s]+""", RegexOption.IGNORE_CASE)

    fun record(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$ts ${redact(message)}"
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeFirst()
            lines.addLast(line)
        }
    }

    fun snapshot(): List<String> = synchronized(lock) { lines.toList() }

    fun clear() = synchronized(lock) {
        lines.clear()
        hiddenPidLines = emptySet()
    }

    fun clearWithLogcatSnapshot() {
        val currentPid = readPidLines().toSet()
        synchronized(lock) {
            lines.clear()
            hiddenPidLines = currentPid
        }
    }

    fun redact(raw: String): String = raw
        .replace(URL_REGEX, "[url]")
        .replace(UUID_REGEX, "[uuid]")
        .replace(SECRET_PARAM_REGEX) { "${it.groupValues[1]}=[redacted]" }

    private fun readPidLines(): List<String> = try {
        val pid = Process.myPid()
        val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "120", "--pid=$pid"))
        BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
            br.lineSequence()
                .take(120)
                .map { redact(it) }
                .toList()
        }.also {
            proc.destroy()
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun readCombinedLog(): String {
        val appLines: List<String>
        val hidden: Set<String>
        synchronized(lock) {
            appLines = lines.toList()
            hidden = hiddenPidLines
        }
        val pidLines = readPidLines().filterNot { it in hidden }
        val sb = StringBuilder()
        if (appLines.isNotEmpty()) {
            sb.appendLine("=== Avel events (RAM) ===")
            appLines.forEach { sb.appendLine(it) }
        }
        if (pidLines.isNotEmpty()) {
            if (sb.isNotEmpty()) sb.appendLine()
            sb.appendLine("=== Process log (own PID, redacted) ===")
            pidLines.forEach { sb.appendLine(it) }
        }
        return if (sb.isEmpty()) "No log entries captured." else sb.toString().trimEnd()
    }
}
