package com.drbisay.geminiautoreply.model

enum class ContactCategory(
    val displayName: String,
    val emoji: String,
    val defaultTonePrompt: String,
    val defaultMode: ReplyMode
) {
    ALL(
        displayName = "Tous",
        emoji = "📋",
        defaultTonePrompt = "Ton naturel, courtois, clair et adapté à la personne.",
        defaultMode = ReplyMode.AUTO
    ),
    AMOUR(
        displayName = "Amour",
        emoji = "❤️",
        defaultTonePrompt = "Ton tendre, chaleureux, affectueux et attentionné. Réponse naturelle et jamais robotique.",
        defaultMode = ReplyMode.COPILOT
    ),
    FAMILLE(
        displayName = "Famille",
        emoji = "🏡",
        defaultTonePrompt = "Ton affectueux, respectueux, rassurant et familial.",
        defaultMode = ReplyMode.AUTO
    ),
    AMIS(
        displayName = "Amis",
        emoji = "🤝",
        defaultTonePrompt = "Ton détendu, amical, spontané et naturel.",
        defaultMode = ReplyMode.AUTO
    ),
    COLLEGUES(
        displayName = "Collègues",
        emoji = "💼",
        defaultTonePrompt = "Ton professionnel, confraternel, précis et efficace.",
        defaultMode = ReplyMode.AUTO
    ),
    CONNAISSANCES(
        displayName = "Connaissances",
        emoji = "👋",
        defaultTonePrompt = "Ton poli, courtois et concis.",
        defaultMode = ReplyMode.AUTO
    ),
    PATIENTS(
        displayName = "Patients",
        emoji = "🩺",
        defaultTonePrompt = "Ton médical empathique, clair et rassurant. Ne jamais poser de diagnostic définitif ni prescrire par message. En cas de symptôme grave (douleur intense, saignement, essoufflement, fièvre élevée, urgence post-opératoire), orienter immédiatement vers les urgences et signaler comme URGENCE CRITIQUE.",
        defaultMode = ReplyMode.AUTO
    ),
    INCONNUS(
        displayName = "Inconnus",
        emoji = "❓",
        defaultTonePrompt = "Ton poli, prudent et professionnel. Demander calmement l'identité de la personne et l'objet de son message si ce n'est pas précisé. Ne partager aucune donnée personnelle.",
        defaultMode = ReplyMode.AUTO
    );

    companion object {
        val assignableCategories: List<ContactCategory>
            get() = entries.filter { it != ALL }

        fun fromName(raw: String?): ContactCategory {
            if (raw.isNullOrBlank()) return INCONNUS
            return entries.firstOrNull {
                it.name.equals(raw.trim(), ignoreCase = true) ||
                    it.displayName.equals(raw.trim(), ignoreCase = true)
            } ?: INCONNUS
        }
    }
}

enum class ReplyMode(val label: String) {
    AUTO("Pilote auto"),
    COPILOT("Copilote (validation)"),
    SILENT_SUMMARY("Silence + synthèse");

    companion object {
        fun fromName(raw: String?): ReplyMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AUTO
        }
    }
}

enum class UrgencyLevel(val label: String) {
    LOW("Normal"),
    MEDIUM("À surveiller"),
    CRITICAL("URGENCE");

    companion object {
        fun fromName(raw: String?): UrgencyLevel {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LOW
        }
    }
}

data class ContactItem(
    val id: Long = 0,
    val name: String,
    val phone: String = "",
    val category: ContactCategory = ContactCategory.INCONNUS,
    val customNote: String = "",
    val autoReplyEnabled: Boolean = true
)

data class CategoryRule(
    val category: ContactCategory,
    val enabled: Boolean = true,
    val mode: ReplyMode = category.defaultMode,
    val customTonePrompt: String = category.defaultTonePrompt,
    val allowUrgencyHoldingReply: Boolean = true
)

data class ChatMessage(
    val id: Long = 0,
    val contactName: String,
    val category: ContactCategory,
    val incomingText: String,
    val replyText: String = "",
    val urgency: UrgencyLevel = UrgencyLevel.LOW,
    val urgencyReason: String = "",
    val wasAutoSent: Boolean = false,
    val sourcePackage: String = "com.whatsapp",
    val timestamp: Long = System.currentTimeMillis()
)

data class StyleSample(
    val id: Long = 0,
    val category: ContactCategory,
    val incomingContext: String,
    val userReply: String,
    val sourceFile: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class StyleProfile(
    val category: ContactCategory,
    val dnaSummary: String,
    val sampleCount: Int,
    val updatedAt: Long = System.currentTimeMillis()
)

data class KnowledgeDoc(
    val id: Long = 0,
    val title: String,
    val content: String,
    val categoryScope: ContactCategory = ContactCategory.ALL,
    val importedAt: Long = System.currentTimeMillis()
)

data class PendingDraft(
    val id: Long = 0,
    val contactName: String,
    val category: ContactCategory,
    val incomingText: String,
    val suggestedReply: String,
    val urgency: UrgencyLevel = UrgencyLevel.LOW,
    val urgencyReason: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class DailySummary(
    val id: Long = 0,
    val title: String,
    val content: String,
    val messageCount: Int,
    val urgencyCount: Int,
    val createdAt: Long = System.currentTimeMillis()
)

data class PhoneContactCandidate(
    val name: String,
    val phone: String,
    val alreadyImported: Boolean = false
)

data class GeminiReplyAnalysis(
    val reply: String,
    val urgency: UrgencyLevel,
    val urgencyReason: String,
    val shouldReply: Boolean = true,
    val actionNeeded: String = "",
    val appointmentTitle: String = "",
    val appointmentDateIso: String = "",
    val appointmentLocation: String = "",
    val appointmentNotes: String = ""
)

data class DetectedAppointment(
    val id: Long = 0,
    val contactName: String,
    val title: String,
    val dateIso: String = "",
    val location: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
