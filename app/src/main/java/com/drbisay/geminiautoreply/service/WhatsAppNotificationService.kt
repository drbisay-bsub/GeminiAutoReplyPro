package com.drbisay.geminiautoreply.service

import android.app.Notification
import android.app.RemoteInput
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.drbisay.geminiautoreply.ai.GeminiClient
import com.drbisay.geminiautoreply.data.AppDatabase
import com.drbisay.geminiautoreply.data.AppSettings
import com.drbisay.geminiautoreply.data.SettingsManager
import com.drbisay.geminiautoreply.model.ChatMessage
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.DetectedAppointment
import com.drbisay.geminiautoreply.model.PendingDraft
import com.drbisay.geminiautoreply.model.ReplyMode
import com.drbisay.geminiautoreply.model.UrgencyLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

class WhatsAppNotificationService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val geminiClient = GeminiClient()

    private val recentFingerprints = ConcurrentHashMap<String, Long>()
    private val lastReplyTimestamps = ConcurrentHashMap<String, Long>()
    private val pendingBuffers = ConcurrentHashMap<String, MutableList<String>>()
    private val pendingJobs = ConcurrentHashMap<String, Job>()

    private val ignoredSystemTitles = listOf(
        "whatsapp",
        "whatsapp business",
        "checking for new messages",
        "recherche de nouveaux messages",
        "sauvegarde en cours",
        "backup in progress"
    )

    private val ignoredMessagePatterns = listOf(
        "messages from",
        "nouveaux messages",
        "new messages",
        "appel vocal",
        "appel vidéo",
        "voice call",
        "video call",
        "missed call",
        "appel manqué",
        "checking for new messages"
    )

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return

        val settings = SettingsManager(this).load()
        if (!settings.masterEnabled) return

        val pkg = sbn.packageName
        val isAllowedPkg = (pkg == "com.whatsapp" && settings.supportWhatsApp) ||
            (pkg == "com.whatsapp.w4b" && settings.supportWhatsAppBusiness)
        if (!isAllowedPkg) return

        val notification = sbn.notification ?: return

        // Layer 1: Ignore group summary notifications
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        if (rawTitle.isBlank() || rawText.isBlank()) return
        if (ignoredSystemTitles.any { rawTitle.equals(it, ignoreCase = true) }) return
        if (ignoredMessagePatterns.any { rawText.lowercase().contains(it) }) return

        // Strict 5-layer group exclusion ("pas de groupe")
        if (isGroupConversation(notification, rawTitle)) return

        // Extract RemoteInput reply action (required to reply natively)
        val replyHandle = extractReplyHandle(notification, pkg) ?: return

        // Deduplicate reposted WhatsApp notifications (within 25s)
        val fingerprint = "${rawTitle.lowercase()}|${rawText.lowercase()}"
        val now = System.currentTimeMillis()
        val prevSeen = recentFingerprints[fingerprint]
        if (prevSeen != null && (now - prevSeen) < 25_000L) return
        recentFingerprints[fingerprint] = now
        pruneOldFingerprints(now)

        // Cache reply handle for immediate or Copilot one-tap reply
        ReplyActionCache.put(rawTitle, replyHandle)
        val liveThread = extractMessagingThreadContext(notification)
        
        // Smart Debounce: merge rapid-fire consecutive messages from same contact
        val senderKey = rawTitle.lowercase()
        val buffer = pendingBuffers.getOrPut(senderKey) { mutableListOf() }
        synchronized(buffer) {
            buffer.add(rawText)
        }

        pendingJobs[senderKey]?.cancel()
        pendingJobs[senderKey] = scope.launch {
            delay(settings.debounceSeconds * 1000L)
            val combinedMessage = synchronized(buffer) {
                val joined = buffer.joinToString("\n")
                buffer.clear()
                joined
            }
            if (combinedMessage.isNotBlank()) {
                processIncomingConversation(rawTitle, combinedMessage, pkg, settings, liveThread)
            }
        }
    }

    private suspend fun processIncomingConversation(
        contactName: String,
        incomingMessage: String,
        packageName: String,
        settings: AppSettings,
        liveThreadContext: String = ""
    ) {
        val db = AppDatabase.getInstance(this)
        val contact = db.findContactByNameOrPhone(contactName)
        val category = contact?.category ?: ContactCategory.INCONNUS
        val rule = db.getRuleForCategory(category)

        // Check offline instant emergency keywords first (0 ms, works even if Gemini fails)
        val offlineKeywordHit = detectOfflineEmergencyKeyword(incomingMessage, settings.emergencyKeywords)

        // If contact or category explicitly disabled, still check emergency alert & log for summary!
        val autoReplyAllowedForContact = (contact?.autoReplyEnabled ?: true) && rule.enabled

        // Cooldown check per contact (bypassed if emergency)
        val now = System.currentTimeMillis()
        val lastReplied = lastReplyTimestamps[contactName.lowercase()] ?: 0L
        val inCooldown = (now - lastReplied) < (settings.cooldownSeconds * 1000L)
        val inQuietHours = isInQuietHours(settings)

        val recentHistory = db.getRecentMessagesForContact(contactName, limit = 6)
        val styleProfile = db.getStyleProfile(category) ?: db.getStyleProfile(ContactCategory.ALL)
        val styleSamples = db.getStyleSamples(category, limit = 10)
        val knowledgeDocs = db.getKnowledgeDocs(category)

        val aiResult = geminiClient.analyzeAndReply(
            settings = settings,
            contactName = contactName,
            category = category,
            rule = rule,
            contactNote = contact?.customNote.orEmpty(),
            incomingMessage = incomingMessage,
            recentHistory = recentHistory,
            styleProfile = styleProfile,
            styleSamples = styleSamples,
            knowledgeDocs = knowledgeDocs,
            liveThreadContext = liveThreadContext
        )

        val analysis = aiResult.getOrNull()
        if (analysis != null && analysis.appointmentTitle.isNotBlank()) {
            db.insertAppointment(
                DetectedAppointment(
                    contactName = contactName,
                    title = analysis.appointmentTitle,
                    dateIso = analysis.appointmentDateIso,
                    location = analysis.appointmentLocation,
                    notes = analysis.appointmentNotes
                )
            )
        }
        val finalUrgency = when {
            offlineKeywordHit != null -> UrgencyLevel.CRITICAL
            analysis != null -> analysis.urgency
            else -> UrgencyLevel.LOW
        }
        val finalReason = when {
            offlineKeywordHit != null && analysis?.urgencyReason?.isNotBlank() == true ->
                "Mot-clé ($offlineKeywordHit) + IA : ${analysis.urgencyReason}"
            offlineKeywordHit != null -> "Mot-clé critique détecté : $offlineKeywordHit"
            else -> analysis?.urgencyReason.orEmpty()
        }

        // 1. Always fire high-priority alert on CRITICAL urgency
        if (finalUrgency == UrgencyLevel.CRITICAL) {
            EmergencyNotifier.showEmergencyAlert(
                context = this,
                contactName = contactName,
                category = category,
                message = incomingMessage,
                reason = finalReason
            )

            val holdingReply = if (settings.sendHoldingReplyOnCritical && rule.allowUrgencyHoldingReply) {
                settings.emergencyHoldingReply
            } else {
                ""
            }

            var sentHolding = false
            if (holdingReply.isNotBlank() && autoReplyAllowedForContact) {
                sentHolding = ReplyActionCache.sendViaHandle(this, contactName, holdingReply)
                if (sentHolding) {
                    lastReplyTimestamps[contactName.lowercase()] = System.currentTimeMillis()
                }
            }

            db.insertMessage(
                ChatMessage(
                    contactName = contactName,
                    category = category,
                    incomingText = incomingMessage,
                    replyText = if (sentHolding) holdingReply else analysis?.reply.orEmpty(),
                    urgency = UrgencyLevel.CRITICAL,
                    urgencyReason = finalReason,
                    wasAutoSent = sentHolding,
                    sourcePackage = packageName
                )
            )
            return
        }

        val suggestedReply = analysis?.reply.orEmpty()
        val shouldReply = (analysis?.shouldReply ?: false) && suggestedReply.isNotBlank()

        // 2. Non-critical routing: SILENT_SUMMARY / Quiet Hours / Disabled / Cooldown
        if (!autoReplyAllowedForContact || rule.mode == ReplyMode.SILENT_SUMMARY || inQuietHours || inCooldown || !shouldReply) {
            db.insertMessage(
                ChatMessage(
                    contactName = contactName,
                    category = category,
                    incomingText = incomingMessage,
                    replyText = "",
                    urgency = finalUrgency,
                    urgencyReason = finalReason,
                    wasAutoSent = false,
                    sourcePackage = packageName
                )
            )
            return
        }

        // 3. COPILOT mode -> Save draft + notification with 1-tap Send
        if (rule.mode == ReplyMode.COPILOT) {
            val draftId = db.insertPendingDraft(
                PendingDraft(
                    contactName = contactName,
                    category = category,
                    incomingText = incomingMessage,
                    suggestedReply = suggestedReply,
                    urgency = finalUrgency,
                    urgencyReason = finalReason
                )
            )
            EmergencyNotifier.showCopilotDraftNotification(
                context = this,
                draftId = draftId,
                contactName = contactName,
                category = category,
                incoming = incomingMessage,
                suggestedReply = suggestedReply
            )
            return
        }

        // 4. AUTO mode -> Natural human delay then send via RemoteInput
        if (settings.naturalDelaySeconds > 0) {
            delay(settings.naturalDelaySeconds * 1000L)
        }
        val sent = ReplyActionCache.sendViaHandle(this, contactName, suggestedReply)
        if (sent) {
            lastReplyTimestamps[contactName.lowercase()] = System.currentTimeMillis()
        }
        db.insertMessage(
            ChatMessage(
                contactName = contactName,
                category = category,
                incomingText = incomingMessage,
                replyText = if (sent) suggestedReply else "",
                urgency = finalUrgency,
                urgencyReason = finalReason,
                wasAutoSent = sent,
                sourcePackage = packageName
            )
        )
    }
    private fun extractMessagingThreadContext(notification: Notification): String {
                val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
                    ?: return ""
        val msgs = style.messages ?: return ""
        if (msgs.isEmpty()) return ""
        return msgs.takeLast(6).joinToString("\n") { m ->
            val who = m.person?.name?.toString()?.takeIf { it.isNotBlank() } ?: "Moi"
            val txt = m.text?.toString().orEmpty().trim()
            "- $who: $txt"
        }
    }
    
    private fun isGroupConversation(notification: Notification, title: String): Boolean {
        val extras = notification.extras ?: return true

        // Layer 2: Android standard group extra
        if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return true

        // Layer 3: MessagingStyle group flag
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (messagingStyle != null && messagingStyle.isGroupConversation) return true

        // Layer 4: Conversation title present (WhatsApp sets EXTRA_CONVERSATION_TITLE for groups)
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        if (!convTitle.isNullOrBlank()) return true

        // Layer 5: Heuristic for WhatsApp group title format "Group Name: Sender" or "Group Name (2 messages): Sender"
        if (title.contains(": ") || title.contains(" @ ")) return true

        return false
    }

    private fun extractReplyHandle(notification: Notification, pkg: String): CachedReplyHandle? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            val textInput = remoteInputs.firstOrNull { it.allowFreeFormInput } ?: remoteInputs.firstOrNull()
            if (textInput != null) {
                return CachedReplyHandle(action = action, remoteInput = textInput, packageName = pkg)
            }
        }
        return null
    }

    private fun detectOfflineEmergencyKeyword(text: String, keywordsCsv: String): String? {
        val lower = text.lowercase()
        val keywords = keywordsCsv.split(",").map { it.trim().lowercase() }.filter { it.length >= 3 }
        return keywords.firstOrNull { lower.contains(it) }
    }

    private fun isInQuietHours(settings: AppSettings): Boolean {
        if (!settings.quietHoursEnabled) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val start = settings.quietStartHour
        val end = settings.quietEndHour
        return if (start <= end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    private fun pruneOldFingerprints(now: Long) {
        if (recentFingerprints.size > 150) {
            recentFingerprints.entries.removeIf { (now - it.value) > 120_000L }
        }
    }
}
