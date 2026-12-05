// Persistent Device & Diagnostics Logger for Mochy Music Desktop (macOS & Windows).
// Writes timestamped logs to ~/Library/Application Support/MochyMusic/logs/mochy-desktop.log
// (or %APPDATA%\MochyMusic\logs\mochy-desktop.log on Windows) with automatic 2 MB rotation.

package com.mochyy.mochymusic.desktop.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val tag: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
}

data class DesktopLogEntry(
    val timestamp: String,
    val level: LogLevel,
    val category: String,
    val message: String,
) {
    fun formatLine(): String = "[$timestamp] [${level.tag}] [$category] $message"
}

object DesktopLogger {
    private const val MAX_LOG_BYTES = 2L * 1024L * 1024L
    private const val MAX_MEMORY_ENTRIES = 300

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    val logsDir: File = run {
        val home = System.getProperty("user.home").orEmpty()
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val base = when {
            "mac" in os -> File(home, "Library/Application Support/MochyMusic/logs")
            "win" in os -> File(System.getenv("APPDATA") ?: home, "MochyMusic/logs")
            else -> File(home, ".config/mochy-music/logs")
        }
        base.mkdirs()
        base
    }

    val logFile: File = File(logsDir, "mochy-desktop.log")

    private val _entries = MutableStateFlow<List<DesktopLogEntry>>(emptyList())
    val entries: StateFlow<List<DesktopLogEntry>> = _entries.asStateFlow()

    @Synchronized
    fun log(level: LogLevel, category: String, message: String) {
        val ts = timeFormat.format(Date())
        val entry = DesktopLogEntry(ts, level, category, message)
        val next = (_entries.value + entry).takeLast(MAX_MEMORY_ENTRIES)
        _entries.value = next

        runCatching {
            if (logFile.exists() && logFile.length() > MAX_LOG_BYTES) {
                val backup = File(logsDir, "mochy-desktop.prev.log")
                if (backup.exists()) backup.delete()
                logFile.renameTo(backup)
            }
            logFile.appendText(entry.formatLine() + "\n")
        }
    }

    fun info(category: String, message: String) = log(LogLevel.INFO, category, message)
    fun warn(category: String, message: String) = log(LogLevel.WARN, category, message)
    fun error(category: String, message: String) = log(LogLevel.ERROR, category, message)

    fun deviceSummary(): String {
        val rt = Runtime.getRuntime()
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        return buildString {
            appendLine("=== Mochy Music Desktop Device Report ===")
            appendLine("OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})")
            appendLine("Java: ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})")
            appendLine("CPUs: ${rt.availableProcessors()} cores | Heap: ${usedMb}MB / ${maxMb}MB")
            appendLine("Locale: ${Locale.getDefault()}")
            appendLine("Log File: ${logFile.absolutePath}")
        }
    }

    /** Exports a full device diagnostics + recent log bundle to ~/Desktop/MochyMusic-DeviceLog.txt. */
    fun exportToDesktop(): File? = runCatching {
        val home = System.getProperty("user.home").orEmpty()
        val desktop = File(home, "Desktop").takeIf { it.exists() } ?: logsDir
        val out = File(desktop, "MochyMusic-DeviceLog.txt")
        val content = buildString {
            appendLine(deviceSummary())
            appendLine("=== Recent Events (${_entries.value.size}) ===")
            _entries.value.forEach { appendLine(it.formatLine()) }
        }
        out.writeText(content)
        info("Diagnostics", "Exported device log to ${out.absolutePath}")
        out
    }.getOrNull()

    fun openLogsFolder() {
        runCatching {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            when {
                "mac" in os -> ProcessBuilder("open", logsDir.absolutePath).start()
                "win" in os -> ProcessBuilder("explorer.exe", logsDir.absolutePath).start()
                else -> java.awt.Desktop.getDesktop().open(logsDir)
            }
        }
    }

    @Synchronized
    fun clearLogs() {
        _entries.value = emptyList()
        runCatching { if (logFile.exists()) logFile.writeText("") }
        info("Diagnostics", "Device log cleared by user")
    }
}
