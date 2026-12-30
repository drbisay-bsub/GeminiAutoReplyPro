package com.drbisay.geminiautoreply.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticEntry(
    val timestamp: Long,
    val level: String,
    val tag: String,
    val message: String
) {
    fun formatLine(): String {
        val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.FRANCE).format(Date(timestamp))
        return "[$time] [$level] [$tag] $message"
    }
}

object DiagnosticLogger {
    private const val FILE_NAME = "diagnostic_log.txt"
    private const val MAX_ENTRIES = 200
    private val lock = Any()
    private val secretPattern = Regex("""(AIza[0-9A-Za-z\-_]{12,}|AQ\.[0-9A-Za-z\-_]{12,})""")

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    fun info(tag: String, message: String, context: Context? = null) {
        append("INFO", tag, message, context)
    }

    fun warn(tag: String, message: String, context: Context? = null) {
        append("WARN", tag, message, context)
    }

    fun error(tag: String, message: String, context: Context? = null) {
        append("ERROR", tag, message, context)
    }

    private fun append(level: String, tag: String, message: String, context: Context?) {
        val ctx = context?.applicationContext ?: appContext ?: return
        val sanitized = sanitize(message).replace("\n", " ").take(320)
        val entry = DiagnosticEntry(System.currentTimeMillis(), level, tag.take(18), sanitized)
        val line = entry.formatLine()
        synchronized(lock) {
            try {
                val file = File(ctx.filesDir, FILE_NAME)
                val lines = if (file.exists()) {
                    file.readLines(Charsets.UTF_8).toMutableList()
                } else {
                    mutableListOf()
                }
                lines.add(line)
                val trimmed = if (lines.size > MAX_ENTRIES) {
                    lines.takeLast(MAX_ENTRIES)
                } else {
                    lines
                }
                file.writeText(trimmed.joinToString("\n") + "\n", Charsets.UTF_8)
            } catch (_: Exception) {
                // Ne jamais faire planter l'application lors de l'écriture du journal.
            }
        }
    }

    fun readLines(context: Context, maxLines: Int = 100): List<String> {
        init(context)
        synchronized(lock) {
            return try {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                if (!file.exists()) emptyList()
                else file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.takeLast(maxLines).reversed()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun exportText(context: Context): String {
        val lines = readLines(context, MAX_ENTRIES).reversed()
        return if (lines.isEmpty()) {
            "Aucun événement dans le journal de diagnostic."
        } else {
            "GeminiAutoReply Pro v2.4.0 — Journal de diagnostic\n" + lines.joinToString("\n")
        }
    }

    fun clear(context: Context) {
        init(context)
        synchronized(lock) {
            try {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                if (file.exists()) file.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun sanitize(raw: String): String {
        return raw.replace(secretPattern) { "[CLÉ_MASQUÉE]" }
    }
}
