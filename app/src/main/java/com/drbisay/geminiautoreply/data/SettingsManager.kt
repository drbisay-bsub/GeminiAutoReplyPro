package com.drbisay.geminiautoreply.data

import android.content.Context
import android.content.SharedPreferences

data class AppSettings(
    val masterEnabled: Boolean = false,
    val apiKey: String = "",
    val apiKeyEncrypted: Boolean = false,
    val replyModel: String = "gemini-3.8-flash",
    val summaryModel: String = "gemini-3.8-flash",
    val userDisplayName: String = "Dr Bisay",
    val globalPersona: String = "Réponds exactement comme moi en français naturel, concis et humain. Ne mentionne jamais que tu es une IA ou un répondeur automatique, sauf si l'utilisateur demande explicitement.",
    val debounceSeconds: Int = 10,
    val naturalDelaySeconds: Int = 3,
    val cooldownSeconds: Int = 20,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 6,
    val supportWhatsApp: Boolean = true,
    val supportWhatsAppBusiness: Boolean = true,
    val emergencyKeywords: String = "urgence,urgent,hôpital,hopital,bloc,hémorragie,hemorragie,saignement,douleur atroce,accident,samu,grave,appelle-moi vite,aide-moi,fièvre élevée,post-op,malaise,étouffe,urgence vitale",
    val emergencyHoldingReply: String = "J'ai bien reçu votre message urgent. Je suis alerté immédiatement et je reviens vers vous au plus vite. En cas d'urgence vitale, contactez directement les urgences.",
    val sendHoldingReplyOnCritical: Boolean = true,
    val dailySummaryHour: Int = 20
)

class SettingsManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences("gemini_autoreply_prefs", Context.MODE_PRIVATE)

    init {
        DiagnosticLogger.init(appContext)
    }

    fun load(): AppSettings {
        val defaults = AppSettings()
        val (resolvedKey, isEncrypted) = loadAndMigrateApiKey()

        return AppSettings(
            masterEnabled = prefs.getBoolean("master_enabled", defaults.masterEnabled),
            apiKey = resolvedKey,
            apiKeyEncrypted = isEncrypted,
            replyModel = prefs.getString("reply_model", defaults.replyModel) ?: defaults.replyModel,
            summaryModel = prefs.getString("summary_model", defaults.summaryModel) ?: defaults.summaryModel,
            userDisplayName = prefs.getString("user_display_name", defaults.userDisplayName) ?: defaults.userDisplayName,
            globalPersona = prefs.getString("global_persona", defaults.globalPersona) ?: defaults.globalPersona,
            debounceSeconds = prefs.getInt("debounce_seconds", defaults.debounceSeconds),
            naturalDelaySeconds = prefs.getInt("natural_delay_seconds", defaults.naturalDelaySeconds),
            cooldownSeconds = prefs.getInt("cooldown_seconds", defaults.cooldownSeconds),
            quietHoursEnabled = prefs.getBoolean("quiet_hours_enabled", defaults.quietHoursEnabled),
            quietStartHour = prefs.getInt("quiet_start_hour", defaults.quietStartHour),
            quietEndHour = prefs.getInt("quiet_end_hour", defaults.quietEndHour),
            supportWhatsApp = prefs.getBoolean("support_wa", defaults.supportWhatsApp),
            supportWhatsAppBusiness = prefs.getBoolean("support_wa_biz", defaults.supportWhatsAppBusiness),
            emergencyKeywords = prefs.getString("emergency_keywords", defaults.emergencyKeywords) ?: defaults.emergencyKeywords,
            emergencyHoldingReply = prefs.getString("emergency_holding_reply", defaults.emergencyHoldingReply) ?: defaults.emergencyHoldingReply,
            sendHoldingReplyOnCritical = prefs.getBoolean("send_holding_reply", defaults.sendHoldingReplyOnCritical),
            dailySummaryHour = prefs.getInt("daily_summary_hour", defaults.dailySummaryHour)
        )
    }

    fun save(settings: AppSettings) {
        val cleanKey = settings.apiKey.trim()
        val editor = prefs.edit()
            .putBoolean("master_enabled", settings.masterEnabled)
            .putString("reply_model", settings.replyModel.trim().ifBlank { "gemini-3.8-flash" })
            .putString("summary_model", settings.summaryModel.trim().ifBlank { "gemini-3.8-flash" })
            .putString("user_display_name", settings.userDisplayName.trim())
            .putString("global_persona", settings.globalPersona.trim())
            .putInt("debounce_seconds", settings.debounceSeconds.coerceIn(1, 20))
            .putInt("natural_delay_seconds", settings.naturalDelaySeconds.coerceIn(0, 15))
            .putInt("cooldown_seconds", settings.cooldownSeconds.coerceIn(5, 300))
            .putBoolean("quiet_hours_enabled", settings.quietHoursEnabled)
            .putInt("quiet_start_hour", settings.quietStartHour.coerceIn(0, 23))
            .putInt("quiet_end_hour", settings.quietEndHour.coerceIn(0, 23))
            .putBoolean("support_wa", settings.supportWhatsApp)
            .putBoolean("support_wa_biz", settings.supportWhatsAppBusiness)
            .putString("emergency_keywords", settings.emergencyKeywords)
            .putString("emergency_holding_reply", settings.emergencyHoldingReply)
            .putBoolean("send_holding_reply", settings.sendHoldingReplyOnCritical)
            .putInt("daily_summary_hour", settings.dailySummaryHour.coerceIn(0, 23))

        if (cleanKey.isEmpty()) {
            editor.remove("api_key_enc").remove("api_key")
        } else {
            val encrypted = SecureKeyStore.encrypt(cleanKey)
            if (encrypted != null) {
                editor.putString("api_key_enc", encrypted).remove("api_key")
            } else {
                DiagnosticLogger.warn("KEYSTORE", "Chiffrement indisponible sur cet appareil ; fallback stockage privé.", appContext)
                editor.putString("api_key", cleanKey).remove("api_key_enc")
            }
        }
        editor.apply()
    }

    fun setMasterEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("master_enabled", enabled).apply()
        DiagnosticLogger.info("SERVICE", if (enabled) "Répondeur IA activé." else "Répondeur IA mis en pause.", appContext)
    }

    private fun loadAndMigrateApiKey(): Pair<String, Boolean> {
        val encValue = prefs.getString("api_key_enc", null)
        if (!encValue.isNullOrBlank()) {
            val decrypted = SecureKeyStore.decrypt(encValue)
            if (decrypted != null) return decrypted to true
            DiagnosticLogger.error("KEYSTORE", "Impossible de déchiffrer la clé API stockée.", appContext)
            return "" to false
        }

        val legacyPlain = prefs.getString("api_key", "") ?: ""
        if (legacyPlain.isNotBlank()) {
            val encrypted = SecureKeyStore.encrypt(legacyPlain)
            if (encrypted != null) {
                prefs.edit().putString("api_key_enc", encrypted).remove("api_key").apply()
                DiagnosticLogger.info("KEYSTORE", "Migration automatique réussie : clé API chiffrée (AES-256-GCM).", appContext)
                return legacyPlain to true
            }
            return legacyPlain to false
        }
        return "" to false
    }
}
