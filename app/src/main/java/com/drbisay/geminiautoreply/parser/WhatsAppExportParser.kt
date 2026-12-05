package com.drbisay.geminiautoreply.parser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.StyleSample
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

data class ParsedChatLine(
    val sender: String,
    val message: String
)

data class WhatsAppParseResult(
    val fileName: String,
    val detectedSenders: List<String>,
    val totalLines: Int,
    val lines: List<ParsedChatLine>
)

object WhatsAppExportParser {

    // Matches Android: "12/03/2026, 14:23 - Nom: message" or "12/03/2026 à 14:23 - Nom: message"
    private val androidRegex = Regex(
        """^‎?\d{1,4}[./-]\d{1,2}[./-]\d{2,4}[, ]+(?:à\s+)?\d{1,2}:\d{2}(?::\d{2})?(?:\s?[APMapm.]{2,4})?\s?-\s([^:]+?):\s(.*)$"""
    )

    // Matches iOS: "[12/03/2026, 14:23:01] Nom: message"
    private val iosRegex = Regex(
        """^‎?\[\d{1,4}[./-]\d{1,2}[./-]\d{2,4}[, ]+(?:à\s+)?\d{1,2}:\d{2}(?::\d{2})?(?:\s?[APMapm.]{2,4})?\]\s([^:]+?):\s(.*)$"""
    )

    // System date line without sender (e.g. encryption notice)
    private val systemLineRegex = Regex(
        """^‎?\[?\d{1,4}[./-]\d{1,2}[./-]\d{2,4}[, ]+(?:à\s+)?\d{1,2}:\d{2}.*"""
    )

    private val ignoredPhrases = listOf(
        "<médias omis>",
        "<media omitted>",
        "image absente",
        "vidéo absente",
        "audio omis",
        "document omis",
        "sticker omis",
        "ce message a été supprimé",
        "vous avez supprimé ce message",
        "this message was deleted",
        "you deleted this message",
        "appel vocal manqué",
        "appel vidéo manqué",
        "missed voice call",
        "missed video call",
        "chiffrés de bout en bout",
        "end-to-end encrypted"
    )

    fun parseUri(context: Context, uri: Uri): Result<WhatsAppParseResult> {
        return try {
            val fileName = queryFileName(context, uri)
            val rawText = readTextOrZip(context, uri, fileName)
            val parsedLines = parseRawText(rawText)
            val senders = parsedLines
                .groupingBy { it.sender }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .map { it.key }
            Result.success(
                WhatsAppParseResult(
                    fileName = fileName,
                    detectedSenders = senders,
                    totalLines = parsedLines.size,
                    lines = parsedLines
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildStyleSamples(
        result: WhatsAppParseResult,
        mySenderName: String,
        category: ContactCategory,
        maxSamples: Int = 80
    ): List<StyleSample> {
        val samples = mutableListOf<StyleSample>()
        val lines = result.lines
        var lastOtherMessages = mutableListOf<String>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val isMe = line.sender.equals(mySenderName, ignoreCase = true)
            if (!isMe) {
                lastOtherMessages.add(line.message)
                if (lastOtherMessages.size > 3) {
                    lastOtherMessages = lastOtherMessages.takeLast(3).toMutableList()
                }
                i++
            } else {
                // Merge consecutive messages sent by "Me"
                val myBurst = mutableListOf(line.message)
                var j = i + 1
                while (j < lines.size && lines[j].sender.equals(mySenderName, ignoreCase = true)) {
                    myBurst.add(lines[j].message)
                    j++
                }
                if (lastOtherMessages.isNotEmpty()) {
                    val contextText = lastOtherMessages.joinToString(" | ").take(350)
                    val replyText = myBurst.joinToString(" ").take(400)
                    if (replyText.length >= 2) {
                        samples.add(
                            StyleSample(
                                category = category,
                                incomingContext = contextText,
                                userReply = replyText,
                                sourceFile = result.fileName
                            )
                        )
                    }
                    lastOtherMessages.clear()
                }
                i = j
            }
        }
        return samples.takeLast(maxSamples)
    }

    private fun parseRawText(raw: String): List<ParsedChatLine> {
        val results = mutableListOf<ParsedChatLine>()
        var currentSender: String? = null
        var currentMsg = StringBuilder()

        fun flush() {
            val sender = currentSender?.trim()
            val msg = currentMsg.toString().trim()
            if (!sender.isNullOrBlank() && msg.isNotBlank() && !isNoise(msg)) {
                results.add(ParsedChatLine(sender, msg))
            }
            currentSender = null
            currentMsg = StringBuilder()
        }

        raw.lineSequence().forEach { rawLine ->
            val line = rawLine.trimStart('﻿', '‎', '‏')
            val match = androidRegex.find(line) ?: iosRegex.find(line)
            if (match != null) {
                flush()
                currentSender = match.groupValues[1].trim()
                currentMsg.append(match.groupValues[2].trim())
            } else if (systemLineRegex.matches(line)) {
                flush()
            } else if (currentSender != null && line.isNotBlank()) {
                currentMsg.append("\n").append(line)
            }
        }
        flush()
        return results
    }

    private fun isNoise(msg: String): Boolean {
        val lower = msg.lowercase()
        return ignoredPhrases.any { lower.contains(it) }
    }

    private fun readTextOrZip(context: Context, uri: Uri, fileName: String): String {
        val isZip = fileName.lowercase().endsWith(".zip") ||
            (context.contentResolver.getType(uri)?.contains("zip") == true)

        context.contentResolver.openInputStream(uri)?.use { input ->
            if (isZip) {
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name.lowercase().endsWith(".txt")) {
                            return BufferedReader(InputStreamReader(zis, Charsets.UTF_8)).readText()
                        }
                        entry = zis.nextEntry
                    }
                }
                throw IllegalArgumentException("Aucun fichier .txt trouvé dans l'archive ZIP WhatsApp.")
            } else {
                return BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }
        } ?: throw IllegalStateException("Impossible d'ouvrir le fichier sélectionné.")
    }

    fun queryFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx) ?: "export_whatsapp.txt"
            }
        }
        return uri.lastPathSegment ?: "export_whatsapp.txt"
    }
}
