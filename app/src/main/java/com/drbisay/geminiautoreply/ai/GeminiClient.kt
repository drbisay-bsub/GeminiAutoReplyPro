package com.drbisay.geminiautoreply.ai

import com.drbisay.geminiautoreply.data.AppSettings
import com.drbisay.geminiautoreply.data.DiagnosticLogger
import com.drbisay.geminiautoreply.model.CategoryRule
import com.drbisay.geminiautoreply.model.ChatMessage
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.GeminiReplyAnalysis
import com.drbisay.geminiautoreply.model.KnowledgeDoc
import com.drbisay.geminiautoreply.model.StyleProfile
import com.drbisay.geminiautoreply.model.StyleSample
import com.drbisay.geminiautoreply.model.UrgencyLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

private val defaultFallbackModels = listOf(
    "gemini-3.5-flash-lite",
    "gemini-2.5-flash-lite"
)

    suspend fun analyzeAndReply(
        settings: AppSettings,
        contactName: String,
        category: ContactCategory,
        rule: CategoryRule,
        contactNote: String,
        incomingMessage: String,
        recentHistory: List<ChatMessage>,
        styleProfile: StyleProfile?,
        styleSamples: List<StyleSample>,
        knowledgeDocs: List<KnowledgeDoc>,
        liveThreadContext: String = ""
    ): Result<GeminiReplyAnalysis> = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Clé API Gemini manquante dans les Paramètres."))
        }

        val systemPrompt = buildString {
            appendLine("Tu es l'assistant personnel qui écrit EXACTEMENT à la place de ${settings.userDisplayName} sur WhatsApp.")
            appendLine("RÈGLES GLOBALES : ${settings.globalPersona}") 
            appendLine("COHÉRENCE PRIORITAIRE : Comprends toujours le sens réel de la discussion avant de répondre. Ne copie JAMAIS de fautes de frappe, de points collés ou de mots isolés hors contexte de l'ADN stylistique. Si le message mentionne une photo, un vocal ou un élément absent du texte, ne devine jamais : réponds naturellement que tu regardes dès que tu te libères.")
            appendLine("CATÉGORIE DU CONTACT : ${category.displayName} (${category.emoji})")
            appendLine("CONSIGNE DE TON POUR CETTE CATÉGORIE : ${rule.customTonePrompt}")
            if (contactNote.isNotBlank()) {
                appendLine("NOTE SPÉCIFIQUE SUR CE CONTACT ($contactName) : $contactNote")
            }
            if (styleProfile != null && styleProfile.dnaSummary.isNotBlank()) {
                appendLine("\nADN STYLISTIQUE DE ${settings.userDisplayName} POUR CETTE CATÉGORIE :")
                appendLine(styleProfile.dnaSummary)
            }
            if (styleSamples.isNotEmpty()) {
                appendLine("\nEXEMPLES RÉELS DE LA FAÇON DONT ${settings.userDisplayName} RÉPOND (IMITE CE STYLE, CETTE LONGUEUR ET CE VOCABULAIRE) :")
                styleSamples.take(10).forEach { s ->
                    appendLine("- Contact: \"${s.incomingContext.take(160)}\" -> Moi: \"${s.userReply.take(200)}\"")
                }
            }
            if (knowledgeDocs.isNotEmpty()) {
                appendLine("\nBASE DE CONNAISSANCES / INFORMATIONS PRATIQUES IMPORTÉES :")
                knowledgeDocs.take(5).forEach { doc ->
                    appendLine("[${doc.title}] ${doc.content.take(1500)}")
                }
            }
            appendLine("""
                
                TÂCHE :
                1. Évalue l'urgence du message entrant :
                   - "CRITICAL" : urgence médicale/chirurgicale, danger, accident, hospitalisation, situation familiale grave ou demande immédiate vitale.
                   - "MEDIUM" : rendez-vous important aujourd'hui, demande professionnelle pressante, suivi patient nécessitant attention rapide.
                   - "LOW" : conversation quotidienne, salutations, logistique normale, demande d'info standard.
                2. Rédige une réponse WhatsApp courte, fluide, naturelle, fidèle au style de ${settings.userDisplayName}.
                3. Réponds UNIQUEMENT en JSON strict avec exactement ces clés :
                   {"reply": "...", "urgency": "LOW|MEDIUM|CRITICAL", "urgency_reason": "...", "should_reply": true, "action_needed": "...", "appointment_title": "", "appointment_date_iso": "YYYY-MM-DD HH:mm ou vide", "appointment_location": "", "appointment_notes": ""}
            """.trimIndent())
        }

        val userPrompt = buildString {
            if (recentHistory.isNotEmpty()) {
                appendLine("HISTORIQUE RÉCENT AVEC $contactName :")
                recentHistory.takeLast(6).forEach { m ->
                    appendLine("- $contactName: ${m.incomingText}")
                    if (m.replyText.isNotBlank()) {
                        appendLine("- Moi: ${m.replyText}")
                    }
                }
                appendLine()
           
            } 
            if (liveThreadContext.isNotBlank()) {
                appendLine("FIL WHATSAPP EN DIRECT (DERNIERS MESSAGES VISIBLES) :")
                appendLine(liveThreadContext)
                appendLine()
            }
            appendLine("NOUVEAU MESSAGE REÇU DE $contactName :")
            appendLine(incomingMessage)
        }

        callGeminiWithRetryAndFallback(
            apiKey = settings.apiKey,
            primaryModel = settings.replyModel, fallbackModels = defaultFallbackModels,
            systemInstruction = systemPrompt,
            userPrompt = userPrompt,
            expectJson = true
        ).mapCatching { rawText ->
            val cleaned = cleanJsonFence(rawText)
            val json = JSONObject(cleaned)
            GeminiReplyAnalysis(
                reply = json.optString("reply", "").trim(),
                urgency = UrgencyLevel.fromName(json.optString("urgency", "LOW")),
                urgencyReason = json.optString("urgency_reason", "").trim(),
                shouldReply = json.optBoolean("should_reply", true),
                actionNeeded = json.optString("action_needed", "").trim(),
                appointmentTitle = json.optString("appointment_title", "").trim(),
                appointmentDateIso = json.optString("appointment_date_iso", "").trim(),
                appointmentLocation = json.optString("appointment_location", "").trim(),
                appointmentNotes = json.optString("appointment_notes", "").trim()
            )
        }
    }

    suspend fun extractStyleProfile(
        settings: AppSettings,
        category: ContactCategory,
        samples: List<StyleSample>
    ): Result<String> = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Clé API Gemini manquante."))
        }
        if (samples.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Aucun exemple de conversation à analyser."))
        }

        val examplesText = samples.take(60).joinToString("\n") { s ->
            "Message reçu: ${s.incomingContext.take(140)}\nRéponse de ${settings.userDisplayName}: ${s.userReply.take(220)}\n---"
        }

        val systemPrompt = """
            Tu es un linguiste spécialisé en clonage de style conversationnel WhatsApp.
            Analyse les messages réels de ${settings.userDisplayName} dans la catégorie "${category.displayName}".
            Produis un profil stylistique concis et directement exploitable (maximum 180 mots, en français) couvrant :
            - Longueur moyenne et rythme des réponses
            - Salutations et formules de clôture habituelles
            - Expressions récurrentes, tics de langage, tutoiement/vouvoiement
            - Usage des emojis (STRICTEMENT INTERDIT de citer des fautes de frappe, coquilles, mots isolés bizarres ou objets du quotidien comme des surnoms)
            - Niveau de formalité et chaleur relationnelle
        """.trimIndent()

        callGeminiWithRetryAndFallback(
            apiKey = settings.apiKey,
            primaryModel = settings.summaryModel.ifBlank { settings.replyModel }, fallbackModels = listOf(settings.replyModel) + defaultFallbackModels,
            systemInstruction = systemPrompt,
            userPrompt = examplesText,
            expectJson = false
        )
    }

    suspend fun generateConversationSummary(
        settings: AppSettings,
        periodLabel: String,
        messages: List<ChatMessage>
    ): Result<String> = withContext(Dispatchers.IO) {
        if (settings.apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Clé API Gemini manquante."))
        }
        if (messages.isEmpty()) {
            return@withContext Result.success("Aucune conversation enregistrée pour cette période ($periodLabel).")
        }

        val transcript = messages.takeLast(120).joinToString("\n") { m ->
            val status = if (m.wasAutoSent) "Répondu auto" else "Non répondu / Brouillon"
            "[${m.category.displayName} | ${m.urgency.label} | $status] ${m.contactName}: ${m.incomingText}" +
                if (m.replyText.isNotBlank()) " => Ma réponse: ${m.replyText}" else ""
        }

        val systemPrompt = """
            Tu es le directeur de cabinet numérique de ${settings.userDisplayName}.
            Fais une synthèse claire, structurée et immédiatement actionnable des conversations WhatsApp ($periodLabel).
            Organise la synthèse en 4 sections courtes :
            1. URGENCES ET ALERTES (à traiter en priorité)
            2. ACTIONS À FAIRE / RENDEZ-VOUS / SUIVIS
            3. CONVERSATIONS QUOTIDIENNES RÉGLÉES PAR L'IA
            4. SYNTHÈSE PAR CATÉGORIE (Amour, Famille, Patients, Collègues, Amis, Connaissances, Inconnus)
            Sois factuel, concis et ne rajoute aucune information inventée.
        """.trimIndent()

        callGeminiWithRetryAndFallback(
            apiKey = settings.apiKey,
            primaryModel = settings.summaryModel.ifBlank { settings.replyModel }, fallbackModels = listOf(settings.replyModel) + defaultFallbackModels,
            systemInstruction = systemPrompt,
            userPrompt = transcript,
            expectJson = false
        )
    }

    private suspend fun callGeminiWithRetryAndFallback(
        apiKey: String,
        primaryModel: String,
        fallbackModels: List<String>,
        systemInstruction: String,
        userPrompt: String,
        expectJson: Boolean
    ): Result<String> {
        val modelChain = (listOf(primaryModel) + fallbackModels)
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() }
            .distinct()

        var lastError: Throwable = RuntimeException("Aucun modèle Gemini disponible.")

        for (model in modelChain) {
            val maxAttempts = 2
            for (attempt in 1..maxAttempts) {
                val (result, statusCode) = executeGeminiRequest(
                    apiKey = apiKey,
                    model = model,
                    systemInstruction = systemInstruction,
                    userPrompt = userPrompt,
                    expectJson = expectJson
                )
                if (result.isSuccess) {
                        DiagnosticLogger.info("GEMINI", "Succès [$model] (tentative $attempt).")
                    return result
                }

                lastError = result.exceptionOrNull() ?: lastError
                val retryableHttp = statusCode == 429 || statusCode == 500 || statusCode == 502 || statusCode == 503 || statusCode == 504
                val transientIo = statusCode == -1 && lastError is IOException
            DiagnosticLogger.warn("GEMINI", "Échec [$model] code=$statusCode tentative=$attempt : ${lastError.message?.take(120)}")
                if (statusCode == 404) {
                    // Modèle inexistant ou déprécié : passer directement au modèle de secours.
                    break
                }
                if ((retryableHttp || transientIo) && attempt < maxAttempts) {
                    delay(1500L * attempt)
                    continue
                }
                if (!retryableHttp && !transientIo) {
                    // Erreur non transitoire (ex. 400 / 401 / 403) : inutile de réessayer.
                    return Result.failure(lastError)
                }
                break
            }
        }
        return Result.failure(lastError)
    }

    private fun executeGeminiRequest(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userPrompt: String,
        expectJson: Boolean
    ): Pair<Result<String>, Int> {
        return try {
            val safeModel = model.trim().removePrefix("models/")
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$safeModel:generateContent"

            val payload = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
                put("contents", JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    }
                ))
                put("generationConfig", JSONObject().apply {
                    put("temperature", if (expectJson) 0.4 else 0.5)
                    if (expectJson) {
                        put("responseMimeType", "application/json")
                    }
                })
            }

            val request = Request.Builder()
                .url(url)
                    .addHeader("x-goog-api-key", apiKey.trim())
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = try {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: bodyStr
                    } catch (_: Exception) {
                        bodyStr
                    }
                    return Result.failure<String>(RuntimeException("Erreur Gemini [$safeModel] ($code): ${errMsg.take(220)}")) to code
                }

                val root = JSONObject(bodyStr)
                val candidates = root.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    return Result.failure<String>(RuntimeException("Réponse vide de Gemini [$safeModel].")) to code
                }
                val parts = candidates.getJSONObject(0)
                    .optJSONObject("content")
                    ?.optJSONArray("parts")
                val text = buildString {
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            append(parts.getJSONObject(i).optString("text", ""))
                        }
                    }
                }.trim()

                if (text.isBlank()) {
                    Result.failure<String>(RuntimeException("Texte de réponse vide [$safeModel].")) to code
                } else {
                    Result.success(text) to code
                }
            }
        } catch (e: Exception) {
          Result.failure<String>(e) to -1
        }
    }

    private fun cleanJsonFence(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("```json") -> trimmed.removePrefix("```json").removeSuffix("```").trim()
            trimmed.startsWith("```") -> trimmed.removePrefix("```").removeSuffix("```").trim()
            else -> trimmed
        }
    }
}
