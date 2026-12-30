package com.drbisay.geminiautoreply.data

import android.content.Context
import android.net.Uri
import com.drbisay.geminiautoreply.model.CategoryRule
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.ContactItem
import com.drbisay.geminiautoreply.model.KnowledgeDoc
import com.drbisay.geminiautoreply.model.ReplyMode
import com.drbisay.geminiautoreply.model.StyleProfile
import com.drbisay.geminiautoreply.model.StyleSample
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

object BackupManager {

    fun exportToUri(context: Context, uri: Uri): Result<String> {
        return try {
            val db = AppDatabase.getInstance(context)
            val settings = SettingsManager(context).load()

            val root = JSONObject().apply {
                put("app", "GeminiAutoReplyPro")
                put("version", 3)
                put("exportedAt", System.currentTimeMillis())

                put("settings", JSONObject().apply {
                    put("replyModel", settings.replyModel)
                    put("summaryModel", settings.summaryModel)
                    put("userDisplayName", settings.userDisplayName)
                    put("globalPersona", settings.globalPersona)
                    put("debounceSeconds", settings.debounceSeconds)
                    put("naturalDelaySeconds", settings.naturalDelaySeconds)
                    put("cooldownSeconds", settings.cooldownSeconds)
                    put("quietHoursEnabled", settings.quietHoursEnabled)
                    put("quietStartHour", settings.quietStartHour)
                    put("quietEndHour", settings.quietEndHour)
                    put("supportWhatsApp", settings.supportWhatsApp)
                    put("supportWhatsAppBusiness", settings.supportWhatsAppBusiness)
                    put("emergencyKeywords", settings.emergencyKeywords)
                    put("emergencyHoldingReply", settings.emergencyHoldingReply)
                    put("sendHoldingReplyOnCritical", settings.sendHoldingReplyOnCritical)
                    put("dailySummaryHour", settings.dailySummaryHour)
                })

                val contactsArr = JSONArray()
                db.getAllContacts().forEach { c ->
                    contactsArr.put(JSONObject().apply {
                        put("name", c.name)
                        put("phone", c.phone)
                        put("category", c.category.name)
                        put("customNote", c.customNote)
                        put("autoReplyEnabled", c.autoReplyEnabled)
                    })
                }
                put("contacts", contactsArr)

                val rulesArr = JSONArray()
                db.getCategoryRules().forEach { r ->
                    rulesArr.put(JSONObject().apply {
                        put("category", r.category.name)
                        put("enabled", r.enabled)
                        put("mode", r.mode.name)
                        put("customTonePrompt", r.customTonePrompt)
                        put("allowUrgencyHoldingReply", r.allowUrgencyHoldingReply)
                    })
                }
                put("categoryRules", rulesArr)

                val profilesArr = JSONArray()
                db.getAllStyleProfiles().forEach { p ->
                    profilesArr.put(JSONObject().apply {
                        put("category", p.category.name)
                        put("dnaSummary", p.dnaSummary)
                        put("sampleCount", p.sampleCount)
                    })
                }
                put("styleProfiles", profilesArr)

                val samplesArr = JSONArray()
                db.getStyleSamples(ContactCategory.ALL, limit = 1000).forEach { s ->
                    samplesArr.put(JSONObject().apply {
                        put("category", s.category.name)
                        put("incomingContext", s.incomingContext)
                        put("userReply", s.userReply)
                        put("sourceFile", s.sourceFile)
                    })
                }
                put("styleSamples", samplesArr)

                val docsArr = JSONArray()
                db.getKnowledgeDocs(ContactCategory.ALL).forEach { d ->
                    docsArr.put(JSONObject().apply {
                        put("title", d.title)
                        put("content", d.content)
                        put("categoryScope", d.categoryScope.name)
                    })
                }
                put("knowledgeDocs", docsArr)
            }

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: throw IllegalStateException("Impossible d'écrire dans le fichier sélectionné.")

            Result.success("Sauvegarde exportée (contacts, règles, style IA, documents et heure de synthèse).")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun restoreFromUri(context: Context, uri: Uri): Result<String> {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            } ?: throw IllegalStateException("Impossible de lire le fichier de sauvegarde.")

            val root = JSONObject(raw)
            val db = AppDatabase.getInstance(context)
            val settingsManager = SettingsManager(context)
            val currentSettings = settingsManager.load()

            root.optJSONObject("settings")?.let { s ->
                settingsManager.save(
                    currentSettings.copy(
                        replyModel = s.optString("replyModel", currentSettings.replyModel),
                        summaryModel = s.optString("summaryModel", currentSettings.summaryModel),
                        userDisplayName = s.optString("userDisplayName", currentSettings.userDisplayName),
                        globalPersona = s.optString("globalPersona", currentSettings.globalPersona),
                        debounceSeconds = s.optInt("debounceSeconds", currentSettings.debounceSeconds),
                        naturalDelaySeconds = s.optInt("naturalDelaySeconds", currentSettings.naturalDelaySeconds),
                        cooldownSeconds = s.optInt("cooldownSeconds", currentSettings.cooldownSeconds),
                        quietHoursEnabled = s.optBoolean("quietHoursEnabled", currentSettings.quietHoursEnabled),
                        quietStartHour = s.optInt("quietStartHour", currentSettings.quietStartHour),
                        quietEndHour = s.optInt("quietEndHour", currentSettings.quietEndHour),
                        supportWhatsApp = s.optBoolean("supportWhatsApp", currentSettings.supportWhatsApp),
                        supportWhatsAppBusiness = s.optBoolean("supportWhatsAppBusiness", currentSettings.supportWhatsAppBusiness),
                        emergencyKeywords = s.optString("emergencyKeywords", currentSettings.emergencyKeywords),
                        emergencyHoldingReply = s.optString("emergencyHoldingReply", currentSettings.emergencyHoldingReply),
                        sendHoldingReplyOnCritical = s.optBoolean("sendHoldingReplyOnCritical", currentSettings.sendHoldingReplyOnCritical),
                        dailySummaryHour = s.optInt("dailySummaryHour", currentSettings.dailySummaryHour)
                    )
                )
            }

            var contactCount = 0
            root.optJSONArray("contacts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.upsertContact(
                        ContactItem(
                            name = o.optString("name"),
                            phone = o.optString("phone"),
                            category = ContactCategory.fromName(o.optString("category")),
                            customNote = o.optString("customNote"),
                            autoReplyEnabled = o.optBoolean("autoReplyEnabled", true)
                        )
                    )
                    contactCount++
                }
            }

            root.optJSONArray("categoryRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cat = ContactCategory.fromName(o.optString("category"))
                    db.saveCategoryRule(
                        CategoryRule(
                            category = cat,
                            enabled = o.optBoolean("enabled", true),
                            mode = ReplyMode.fromName(o.optString("mode")),
                            customTonePrompt = o.optString("customTonePrompt", cat.defaultTonePrompt),
                            allowUrgencyHoldingReply = o.optBoolean("allowUrgencyHoldingReply", true)
                        )
                    )
                }
            }

            root.optJSONArray("styleProfiles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.saveStyleProfile(
                        StyleProfile(
                            category = ContactCategory.fromName(o.optString("category")),
                            dnaSummary = o.optString("dnaSummary"),
                            sampleCount = o.optInt("sampleCount", 0)
                        )
                    )
                }
            }

            // Deduplicate styleSamples before insert
            val existingSampleKeys = db.getStyleSamples(ContactCategory.ALL, limit = 2000)
                .map { sampleKey(it.category, it.incomingContext, it.userReply) }
                .toMutableSet()

            val newSamples = mutableListOf<StyleSample>()
            var skippedSamples = 0
            root.optJSONArray("styleSamples")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cat = ContactCategory.fromName(o.optString("category"))
                    val incoming = o.optString("incomingContext")
                    val reply = o.optString("userReply")
                    val key = sampleKey(cat, incoming, reply)
                    if (existingSampleKeys.add(key)) {
                        newSamples.add(
                            StyleSample(
                                category = cat,
                                incomingContext = incoming,
                                userReply = reply,
                                sourceFile = o.optString("sourceFile")
                            )
                        )
                    } else {
                        skippedSamples++
                    }
                }
            }
            if (newSamples.isNotEmpty()) db.insertStyleSamples(newSamples)

            // Deduplicate knowledgeDocs before insert
            val existingDocKeys = db.getKnowledgeDocs(ContactCategory.ALL)
                .map { docKey(it.categoryScope, it.title, it.content) }
                .toMutableSet()

            var insertedDocs = 0
            var skippedDocs = 0
            root.optJSONArray("knowledgeDocs")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val scope = ContactCategory.fromName(o.optString("categoryScope"))
                    val title = o.optString("title")
                    val content = o.optString("content")
                    val key = docKey(scope, title, content)
                    if (existingDocKeys.add(key)) {
                        db.insertKnowledgeDoc(
                            KnowledgeDoc(
                                title = title,
                                content = content,
                                categoryScope = scope
                            )
                        )
                        insertedDocs++
                    } else {
                        skippedDocs++
                    }
                }
            }

            Result.success(
                "Sauvegarde restaurée : $contactCount contacts, " +
                    "${newSamples.size} exemples ajoutés ($skippedSamples doublons ignorés), " +
                    "$insertedDocs docs ajoutés ($skippedDocs doublons ignorés)."
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sampleKey(category: ContactCategory, incoming: String, reply: String): String {
        return "${category.name}|${incoming.trim().lowercase()}|${reply.trim().lowercase()}"
    }

    private fun docKey(scope: ContactCategory, title: String, content: String): String {
        return "${scope.name}|${title.trim().lowercase()}|${content.trim().take(200).lowercase()}"
    }
}
