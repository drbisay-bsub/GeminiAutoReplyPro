package com.drbisay.geminiautoreply.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.drbisay.geminiautoreply.ai.GeminiClient
import com.drbisay.geminiautoreply.data.AppDatabase
import com.drbisay.geminiautoreply.data.SettingsManager
import com.drbisay.geminiautoreply.model.DailySummary
import com.drbisay.geminiautoreply.model.UrgencyLevel
import java.text.SimpleDateFormat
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

        val content = summaryResult.getOrNull() ?: return Result.retry()
        db.insertSummary(
            DailySummary(
                title = title,
                content = content,
                messageCount = messages.size,
                urgencyCount = urgencyCount
            )
        )
        EmergencyNotifier.showSummaryReadyNotification(applicationContext, title, content)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "gemini_daily_conversation_summary"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DailySummaryWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
