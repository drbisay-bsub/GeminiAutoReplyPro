package com.drbisay.geminiautoreply.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.drbisay.geminiautoreply.MainActivity
import com.drbisay.geminiautoreply.data.AppDatabase
import com.drbisay.geminiautoreply.data.DiagnosticLogger
import com.drbisay.geminiautoreply.model.ChatMessage
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.UrgencyLevel
import java.util.concurrent.ConcurrentHashMap

data class CachedReplyHandle(
    val action: Notification.Action,
    val remoteInput: RemoteInput,
    val packageName: String,
    val savedAt: Long = System.currentTimeMillis()
)

object ReplyActionCache {
    private val cache = ConcurrentHashMap<String, CachedReplyHandle>()

    fun put(contactName: String, handle: CachedReplyHandle) {
        cache[contactName.lowercase().trim()] = handle
    }

    fun get(contactName: String): CachedReplyHandle? {
        return cache[contactName.lowercase().trim()]
    }

    fun sendViaHandle(context: Context, contactName: String, replyText: String): Boolean {
        val handle = get(contactName) ?: return false
        return try {
            val intent = Intent()
            val bundle = Bundle()
            bundle.putCharSequence(handle.remoteInput.resultKey, replyText)
            RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), intent, bundle)
            handle.action.actionIntent.send(context, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

object EmergencyNotifier {
    const val CHANNEL_EMERGENCY = "channel_emergency_alerts"
    const val CHANNEL_COPILOT = "channel_copilot_drafts"
    const val CHANNEL_SUMMARY = "channel_daily_summaries"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val emergency = NotificationChannel(
                CHANNEL_EMERGENCY,
                "Alertes Urgences WhatsApp",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alertes immédiates pour messages urgents (médicaux, familiaux, critiques)"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 700)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val copilot = NotificationChannel(
                CHANNEL_COPILOT,
                "Brouillons Copilote IA",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Propositions de réponses à valider en un clic"
            }

            val summary = NotificationChannel(
                CHANNEL_SUMMARY,
                "Synthèses des conversations",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Synthèse quotidienne générée par Gemini"
            }

            manager.createNotificationChannel(emergency)
            manager.createNotificationChannel(copilot)
            manager.createNotificationChannel(summary)
        }
    }

    fun showEmergencyAlert(
        context: Context,
        contactName: String,
        category: ContactCategory,
        message: String,
        reason: String
    ) {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            contactName.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_EMERGENCY)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("🚨 URGENCE — $contactName (${category.displayName})")
            .setContentText(message.take(120))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Message : $message\n\nMotif : ${reason.ifBlank { "Détection d'urgence" }}")
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify((System.currentTimeMillis() % 100000).toInt(), notification)
    }

    fun showCopilotDraftNotification(
        context: Context,
        draftId: Long,
        contactName: String,
        category: ContactCategory,
        incoming: String,
        suggestedReply: String
    ) {
        ensureChannels(context)
        val sendIntent = Intent(context, DraftActionReceiver::class.java).apply {
            action = DraftActionReceiver.ACTION_SEND_DRAFT
            putExtra(DraftActionReceiver.EXTRA_DRAFT_ID, draftId)
            putExtra(DraftActionReceiver.EXTRA_CONTACT_NAME, contactName)
            putExtra(DraftActionReceiver.EXTRA_REPLY_TEXT, suggestedReply)
            putExtra(DraftActionReceiver.EXTRA_INCOMING_TEXT, incoming)
            putExtra(DraftActionReceiver.EXTRA_CATEGORY, category.name)
        }
        val sendPending = PendingIntent.getBroadcast(
            context,
            draftId.toInt(),
            sendIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = PendingIntent.getActivity(
            context,
            draftId.toInt() + 1000,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_COPILOT)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("✍️ Copilote : $contactName (${category.displayName})")
            .setContentText(suggestedReply.take(120))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Reçu : $incoming\n\nRéponse proposée :\n$suggestedReply")
            )
            .addAction(android.R.drawable.ic_menu_send, "Envoyer", sendPending)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(20000 + draftId.toInt(), notification)
    }

    fun showCopilotSendFailedNotification(
        context: Context,
        draftId: Long,
        contactName: String,
        suggestedReply: String
    ) {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            draftId.toInt() + 3000,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_COPILOT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("⚠️ Envoi impossible — $contactName")
            .setContentText("Notification WhatsApp expirée : ouvrez l'app pour copier/envoyer.")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "La notification WhatsApp a expiré ou le service a été redémarré.\n" +
                            "Ouvrez l'application pour copier la réponse et l'envoyer manuellement :\n\n$suggestedReply"
                    )
            )
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(20000 + draftId.toInt(), notification)
    }

    fun showSummaryReadyNotification(context: Context, title: String, preview: String) {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            9001,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(title)
            .setContentText(preview.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview.take(400)))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(9001, notification)
    }
}

class DraftActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SEND_DRAFT = "com.drbisay.geminiautoreply.ACTION_SEND_DRAFT"
        const val EXTRA_DRAFT_ID = "draft_id"
        const val EXTRA_CONTACT_NAME = "contact_name"
        const val EXTRA_REPLY_TEXT = "reply_text"
        const val EXTRA_INCOMING_TEXT = "incoming_text"
        const val EXTRA_CATEGORY = "category"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SEND_DRAFT) return
        val draftId = intent.getLongExtra(EXTRA_DRAFT_ID, -1L)
        val contactName = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
        val replyText = intent.getStringExtra(EXTRA_REPLY_TEXT).orEmpty()
        val incomingText = intent.getStringExtra(EXTRA_INCOMING_TEXT).orEmpty()
        val category = ContactCategory.fromName(intent.getStringExtra(EXTRA_CATEGORY))

        if (contactName.isBlank() || replyText.isBlank()) return

        val sent = ReplyActionCache.sendViaHandle(context, contactName, replyText)
        if (sent) {
            val db = AppDatabase.getInstance(context)
            db.deletePendingDraft(draftId)
            db.insertMessage(
                ChatMessage(
                    contactName = contactName,
                    category = category,
                    incomingText = incomingText,
                    replyText = replyText,
                    urgency = UrgencyLevel.LOW,
                    wasAutoSent = true
                )
            )
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(20000 + draftId.toInt())
        } else {
            // Conserver le brouillon en base et prévenir clairement l'utilisateur.
            DiagnosticLogger.warn("COPILOT", "Échec envoi brouillon #$draftId pour $contactName (notification expirée).", context)
            EmergencyNotifier.showCopilotSendFailedNotification(
                context = context,
                draftId = draftId,
                contactName = contactName,
                suggestedReply = replyText
            )
        }
    }
}
