package com.drbisay.geminiautoreply.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.drbisay.geminiautoreply.ai.GeminiClient
import com.drbisay.geminiautoreply.data.AppDatabase
import com.drbisay.geminiautoreply.data.DiagnosticLogger
import com.drbisay.geminiautoreply.data.SettingsManager
import com.drbisay.geminiautoreply.model.DailySummary
import com.drbisay.geminiautoreply.model.UrgencyLevel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class DailySummaryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = SettingsManager(applicationContext).load()
        if (settings.apiKey.isBlank()) return Result.success()

        val db = AppDatabase.getInstance(applicationContext)
        val since24h = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
        val messages = db.getMessagesSince(since24h)
        if (messages.isEmpty()) return Result.success()

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date())
        val title = "Synthèse quotidienne — $dateStr"
        val urgencyCount = messages.count { it.urgency == UrgencyLevel.CRITICAL || it.urgency == UrgencyLevel.MEDIUM }

        val summaryResult = GeminiClient().generateConversationSummary(
            settings = settings,
            periodLabel = "Dernières 24 heures ($dateStr)",
            messages = messages
        )

        val content = summaryResult.getOrNull() ?: run {
            DiagnosticLogger.warn("SUMMARY", "Échec génération synthèse auto — nouvelle tentative planifiée.", applicationContext)
            return Result.retry()
        }
        db.insertSummary(
            DailySummary(
                title = title,
                content = content,
                messageCount = messages.size,
                urgencyCount = urgencyCount
            )
        )
        DiagnosticLogger.info("SUMMARY", "Synthèse quotidienne générée (${messages.size} messages).", applicationContext)
        EmergencyNotifier.showSummaryReadyNotification(applicationContext, title, content)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "gemini_daily_conversation_summary"

        fun schedule(context: Context, forceUpdate: Boolean = false) {
            val targetHour = SettingsManager(context).load().dailySummaryHour.coerceIn(0, 23)
            val delayMillis = computeDelayUntilNextHour(targetHour)
            val request = PeriodicWorkRequestBuilder<DailySummaryWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .build()
            val policy = if (forceUpdate) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                policy,
                request
            )
        }

        private fun computeDelayUntilNextHour(targetHour: Int): Long {
            val now = Calendar.getInstance()
            val next = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, targetHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (!after(now)) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            return (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
        }
    }
}
