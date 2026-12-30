package com.drbisay.geminiautoreply.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drbisay.geminiautoreply.ai.GeminiClient
import com.drbisay.geminiautoreply.data.AppDatabase
import com.drbisay.geminiautoreply.data.AppSettings
import com.drbisay.geminiautoreply.data.BackupManager
import com.drbisay.geminiautoreply.data.DiagnosticLogger
import com.drbisay.geminiautoreply.data.SettingsManager
import com.drbisay.geminiautoreply.model.CategoryRule
import com.drbisay.geminiautoreply.model.ChatMessage
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.ContactItem
import com.drbisay.geminiautoreply.model.DailySummary
import com.drbisay.geminiautoreply.model.DetectedAppointment
import com.drbisay.geminiautoreply.model.GeminiReplyAnalysis
import com.drbisay.geminiautoreply.model.KnowledgeDoc
import com.drbisay.geminiautoreply.model.PendingDraft
import com.drbisay.geminiautoreply.model.PhoneContactCandidate
import com.drbisay.geminiautoreply.model.StyleProfile
import com.drbisay.geminiautoreply.model.UrgencyLevel
import com.drbisay.geminiautoreply.parser.ContactImportParser
import com.drbisay.geminiautoreply.parser.WhatsAppExportParser
import com.drbisay.geminiautoreply.parser.WhatsAppParseResult
import com.drbisay.geminiautoreply.service.DailySummaryWorker
import com.drbisay.geminiautoreply.service.EmergencyNotifier
import com.drbisay.geminiautoreply.service.ReplyActionCache
import com.drbisay.geminiautoreply.service.WhatsAppNotificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val notificationAccessGranted: Boolean = false,
    val contacts: List<ContactItem> = emptyList(),
    val categoryRules: List<CategoryRule> = emptyList(),
    val recentMessages: List<ChatMessage> = emptyList(),
    val pendingDrafts: List<PendingDraft> = emptyList(),
    val styleProfiles: List<StyleProfile> = emptyList(),
    val totalStyleSamples: Int = 0,
    val knowledgeDocs: List<KnowledgeDoc> = emptyList(),
    val summaries: List<DailySummary> = emptyList(),
    val appointments: List<DetectedAppointment> = emptyList(),
    val phoneContactCandidates: List<PhoneContactCandidate> = emptyList(),
    val pendingWhatsAppExport: WhatsAppParseResult? = null,
    val simulationResult: GeminiReplyAnalysis? = null,
    val isBusy: Boolean = false,
    val diagnosticLogs: List<String> = emptyList(),
    val statusMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val settingsManager = SettingsManager(application)
    private val geminiClient = GeminiClient()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        EmergencyNotifier.ensureChannels(application)
        DailySummaryWorker.schedule(application)
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) {
            val granted = isNotificationListenerEnabled()
            _uiState.update {
                it.copy(
                    settings = settingsManager.load(),
                    notificationAccessGranted = granted,
                    contacts = db.getAllContacts(),
                    categoryRules = db.getCategoryRules(),
                    recentMessages = db.getRecentMessages(100),
                    pendingDrafts = db.getPendingDrafts(),
                    styleProfiles = db.getAllStyleProfiles(),
                    totalStyleSamples = db.getStyleSampleCount(),
                    knowledgeDocs = db.getKnowledgeDocs(ContactCategory.ALL),
                    summaries = db.getSummaries(30),
                    appointments = db.getAppointments(20),
                    diagnosticLogs = DiagnosticLogger.readLines(getApplication(), 100)
                )
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun refreshDiagnosticLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(diagnosticLogs = DiagnosticLogger.readLines(getApplication(), 100)) }
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            DiagnosticLogger.clear(getApplication())
            _uiState.update { it.copy(diagnosticLogs = emptyList(), statusMessage = "Journal de diagnostic vidé.") }
        }
    }

    fun getDiagnosticExportText(): String {
        return DiagnosticLogger.exportText(getApplication())
    }
    
    fun isNotificationListenerEnabled(): Boolean {
        val ctx = getApplication<Application>()
        val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        val expected = ComponentName(ctx, WhatsAppNotificationService::class.java).flattenToString()
        return flat.contains(expected) || flat.contains(ctx.packageName)
    }

    fun toggleMasterEnabled(enabled: Boolean) {
        settingsManager.setMasterEnabled(enabled)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(masterEnabled = enabled),
                statusMessage = if (enabled) "Répondeur IA activé (hors groupes)." else "Répondeur IA mis en pause."
            )
        }
    }

    fun saveSettings(newSettings: AppSettings) {
        val previousHour = _uiState.value.settings.dailySummaryHour
        settingsManager.save(newSettings)
        if (newSettings.dailySummaryHour != previousHour) {
            DailySummaryWorker.schedule(getApplication(), forceUpdate = true)
        }
        _uiState.update {
            it.copy(
                settings = newSettings,
                statusMessage = if (newSettings.dailySummaryHour != previousHour) {
                    "Paramètres enregistrés (synthèse replanifiée à ${newSettings.dailySummaryHour}h00)."
                } else {
                    "Paramètres enregistrés."
                }
            )
        }
    }

    // --- CONTACTS & CATEGORIES ---

    fun saveContact(contact: ContactItem) {
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertContact(contact)
            refreshAll()
            _uiState.update { it.copy(statusMessage = "Contact \"${contact.name}\" enregistré dans ${contact.category.displayName}.") }
        }
    }

    fun deleteContact(contact: ContactItem) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteContact(contact.id)
            refreshAll()
            _uiState.update { it.copy(statusMessage = "Contact \"${contact.name}\" supprimé.") }
        }
    }

    fun saveCategoryRule(rule: CategoryRule) {
        viewModelScope.launch(Dispatchers.IO) {
            db.saveCategoryRule(rule)
            refreshAll()
            _uiState.update { it.copy(statusMessage = "Règle mise à jour pour ${rule.category.displayName}.") }
        }
    }

    fun loadPhoneContactsForSelection() {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.getAllContacts().flatMap {
                listOf(it.name.lowercase(), it.phone.replace(Regex("""[\s\-().]+"""), ""))
            }.filter { it.isNotBlank() }.toSet()
            val candidates = ContactImportParser.loadPhoneContacts(getApplication(), existing)
            _uiState.update { it.copy(phoneContactCandidates = candidates) }
        }
    }

    fun importSelectedPhoneContacts(selected: List<PhoneContactCandidate>, category: ContactCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            selected.forEach { cand ->
                db.upsertContact(
                    ContactItem(
                        name = cand.name,
                        phone = cand.phone,
                        category = category,
                        autoReplyEnabled = true
                    )
                )
            }
            refreshAll()
            _uiState.update {
                it.copy(
                    phoneContactCandidates = emptyList(),
                    statusMessage = "${selected.size} contact(s) importé(s) dans ${category.displayName}."
                )
            }
        }
    }

    fun importContactsFromFile(uri: Uri, defaultCategory: ContactCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val result = ContactImportParser.parseContactsFile(getApplication(), uri, defaultCategory)
            result.onSuccess { list ->
                list.forEach { db.upsertContact(it) }
                refreshAll()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "${list.size} contact(s) importé(s) depuis le fichier."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Erreur import contacts : ${err.message}")
                }
            }
        }
    }

    // --- WHATSAPP EXPORT & STYLE TRAINING ---

    fun loadWhatsAppExportFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val result = WhatsAppExportParser.parseUri(getApplication(), uri)
            result.onSuccess { parsed ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingWhatsAppExport = parsed,
                        statusMessage = "${parsed.totalLines} messages détectés dans ${parsed.fileName}. Sélectionnez votre nom pour entraîner l'IA."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Erreur lecture export WhatsApp : ${err.message}")
                }
            }
        }
    }

    fun clearPendingWhatsAppExport() {
        _uiState.update { it.copy(pendingWhatsAppExport = null) }
    }

    fun commitWhatsAppTraining(mySenderName: String, category: ContactCategory, analyzeWithGemini: Boolean) {
        val parsed = _uiState.value.pendingWhatsAppExport ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val samples = WhatsAppExportParser.buildStyleSamples(parsed, mySenderName, category)
            val inserted = db.insertStyleSamples(samples)
            _uiState.update { it.copy(pendingWhatsAppExport = null) }

            if (analyzeWithGemini && inserted > 0 && _uiState.value.settings.apiKey.isNotBlank()) {
                val allSamples = db.getStyleSamples(category, limit = 60)
                val profileRes = geminiClient.extractStyleProfile(_uiState.value.settings, category, allSamples)
                profileRes.onSuccess { dna ->
                    db.saveStyleProfile(
                        StyleProfile(
                            category = category,
                            dnaSummary = dna,
                            sampleCount = allSamples.size
                        )
                    )
                    refreshAll()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "$inserted échanges importés et ADN stylistique « ${category.displayName} » mis à jour par Gemini !"
                        )
                    }
                }.onFailure { err ->
                    refreshAll()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = "$inserted échanges importés, mais erreur analyse Gemini : ${err.message}"
                        )
                    }
                }
            } else {
                refreshAll()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "$inserted échanges enregistrés pour ${category.displayName}."
                    )
                }
            }
        }
    }
    fun updateStyleProfileText(category: ContactCategory, newDnaSummary: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.getStyleProfile(category)
            db.saveStyleProfile(
                StyleProfile(
                    category = category,
                    dnaSummary = newDnaSummary.trim(),
                    sampleCount = existing?.sampleCount ?: db.getStyleSamples(category, 60).size
                )
            )
            refreshAll()
            _uiState.update { it.copy(statusMessage = "ADN stylistique ${category.displayName} mis à jour.") }
        }
    }
    
    fun rebuildStyleProfile(category: ContactCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val samples = db.getStyleSamples(category, limit = 60)
            val res = geminiClient.extractStyleProfile(_uiState.value.settings, category, samples)
            res.onSuccess { dna ->
                db.saveStyleProfile(StyleProfile(category = category, dnaSummary = dna, sampleCount = samples.size))
                refreshAll()
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Profil stylistique ${category.displayName} régénéré.")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Impossible d'analyser le style : ${err.message}")
                }
            }
        }
    }

    // --- KNOWLEDGE BASE FILE IMPORT ---

    fun importKnowledgeFile(uri: Uri, categoryScope: ContactCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val title = WhatsAppExportParser.queryFileName(getApplication(), uri)
                val content = ContactImportParser.readPlainText(getApplication(), uri).take(12000)
                db.insertKnowledgeDoc(
                    KnowledgeDoc(
                        title = title,
                        content = content,
                        categoryScope = categoryScope
                    )
                )
                refreshAll()
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Document « $title » ajouté à la base IA (${categoryScope.displayName}).")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "Erreur import document : ${e.message}")
                }
            }
        }
    }

    fun deleteKnowledgeDoc(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteKnowledgeDoc(id)
            refreshAll()
        }
    }

    // --- COPILOT DRAFTS ---

    fun approveAndSendDraft(draft: PendingDraft, editedReply: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sent = ReplyActionCache.sendViaHandle(getApplication(), draft.contactName, editedReply)
            db.deletePendingDraft(draft.id)
            db.insertMessage(
                ChatMessage(
                    contactName = draft.contactName,
                    category = draft.category,
                    incomingText = draft.incomingText,
                    replyText = editedReply,
                    urgency = draft.urgency,
                    urgencyReason = draft.urgencyReason,
                    wasAutoSent = sent
                )
            )
            refreshAll()
            _uiState.update {
                it.copy(
                    statusMessage = if (sent) {
                        "Réponse envoyée à ${draft.contactName} sur WhatsApp."
                    } else {
                        "Notification WhatsApp expirée : brouillon archivé (copiez la réponse dans WhatsApp)."
                    }
                )
            }
        }
    }

    fun dismissDraft(draftId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deletePendingDraft(draftId)
            refreshAll()
        }
    }

    // --- SUMMARIES ---

    fun generateSummaryNow(hoursBack: Long = 24) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val since = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(hoursBack)
            val messages = db.getMessagesSince(since)
            val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())
            val title = "Synthèse (${hoursBack}h) — $dateStr"
            val urgencyCount = messages.count { it.urgency == UrgencyLevel.CRITICAL || it.urgency == UrgencyLevel.MEDIUM }

            val res = geminiClient.generateConversationSummary(
                settings = _uiState.value.settings,
                periodLabel = "Dernières ${hoursBack}h ($dateStr)",
                messages = messages
            )
            res.onSuccess { content ->
                db.insertSummary(
                    DailySummary(
                        title = title,
                        content = content,
                        messageCount = messages.size,
                        urgencyCount = urgencyCount
                    )
                )
                refreshAll()
                _uiState.update { it.copy(isBusy = false, statusMessage = "Synthèse générée avec succès.") }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Erreur synthèse : ${err.message}") }
            }
        }
    }

    // --- LIVE SIMULATOR ---

    fun runSimulation(contactName: String, category: ContactCategory, sampleMessage: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true, simulationResult = null) }
            val rule = db.getRuleForCategory(category)
            val styleProfile = db.getStyleProfile(category) ?: db.getStyleProfile(ContactCategory.ALL)
            val styleSamples = db.getStyleSamples(category, limit = 10)
            val knowledgeDocs = db.getKnowledgeDocs(category)

            val res = geminiClient.analyzeAndReply(
                settings = _uiState.value.settings,
                contactName = contactName.ifBlank { "Contact Test" },
                category = category,
                rule = rule,
                contactNote = "",
                incomingMessage = sampleMessage,
                recentHistory = emptyList(),
                styleProfile = styleProfile,
                styleSamples = styleSamples,
                knowledgeDocs = knowledgeDocs
            )
            res.onSuccess { analysis ->
                _uiState.update { it.copy(isBusy = false, simulationResult = analysis) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Erreur simulateur : ${err.message}") }
            }
        }
    }

    fun deleteAppointment(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteAppointment(id)
            refreshAll()
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val res = BackupManager.exportToUri(getApplication(), uri)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.getOrElse { err -> "Erreur export sauvegarde : ${err.message}" }
                )
            }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusy = true) }
            val res = BackupManager.restoreFromUri(getApplication(), uri)
            refreshAll()
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.getOrElse { err -> "Erreur restauration : ${err.message}" }
                )
            }
        }
    }
}
