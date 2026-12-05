package com.drbisay.geminiautoreply.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.DetectedAppointment
import com.drbisay.geminiautoreply.model.PendingDraft
import com.drbisay.geminiautoreply.model.UrgencyLevel
import com.drbisay.geminiautoreply.ui.MainUiState
import com.drbisay.geminiautoreply.ui.theme.AlertRed
import com.drbisay.geminiautoreply.ui.theme.AlertRedBg
import com.drbisay.geminiautoreply.ui.theme.EmeraldContainer
import com.drbisay.geminiautoreply.ui.theme.EmeraldPrimary

@Composable
fun DashboardScreen(
    state: MainUiState,
    onToggleMaster: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRefreshStatus: () -> Unit,
    onApproveDraft: (PendingDraft, String) -> Unit,
    onDismissDraft: (Long) -> Unit,
    onAddAppointmentToCalendar: (DetectedAppointment) -> Unit,
    onDismissAppointment: (Long) -> Unit,
    onRunSimulation: (String, ContactCategory, String) -> Unit
) {
    var simCategory by remember { mutableStateOf(ContactCategory.PATIENTS) }
    var simContact by remember { mutableStateOf("Jean-Paul") }
    var simMessage by remember { mutableStateOf("Bonjour Docteur, j'ai encore mal depuis l'opération hier, est-ce normal ?") }

    val urgentMessages = state.recentMessages.filter { it.urgency == UrgencyLevel.CRITICAL }.take(5)
    val autoRepliedCount = state.recentMessages.count { it.wasAutoSent }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "GeminiAutoReply Pro",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = EmeraldPrimary
            )
            Text(
                text = "Assistant WhatsApp IA • Hors groupes • Clone de style",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (state.isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // Master Switch Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (state.settings.masterEnabled) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.settings.masterEnabled) "Répondeur IA ACTIF" else "Répondeur IA en pause",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Groupes WhatsApp strictement exclus • Modèle : ${state.settings.replyModel}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = state.settings.masterEnabled,
                        onCheckedChange = onToggleMaster
                    )
                }
            }
        }

        // Permission & API Key Checklist
        if (!state.notificationAccessGranted || state.settings.apiKey.isBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = AlertRedBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Configuration requise pour être opérationnel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = AlertRed
                        )
                        if (!state.notificationAccessGranted) {
                            Text(
                                text = "• Autorisez l'accès aux notifications pour lire et répondre à WhatsApp.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onOpenNotificationSettings) {
                                    Text("Activer l'accès notifications")
                                }
                                OutlinedButton(onClick = onRefreshStatus) {
                                    Text("Vérifier")
                                }
                            }
                        }
                        if (state.settings.apiKey.isBlank()) {
                            Text(
                                text = "• Renseignez votre clé API Gemini dans l'onglet Réglages.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // Quick KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatCard("Contacts", "${state.contacts.size}", Modifier.weight(1f))
                StatCard("Réponses", "$autoRepliedCount", Modifier.weight(1f))
                StatCard("Urgences", "${urgentMessages.size}", Modifier.weight(1f))
                StatCard("Exemples", "${state.totalStyleSamples}", Modifier.weight(1f))
            }
        }

        // Urgent Alerts Section
        if (urgentMessages.isNotEmpty()) {
            item {
                Text(
                    text = "🚨 Alertes urgentes récentes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AlertRed
                )
            }
            items(urgentMessages) { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = AlertRedBg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${msg.category.emoji} ${msg.contactName} (${msg.category.displayName})",
                            fontWeight = FontWeight.Bold,
                            color = AlertRed
                        )
                        Text(text = msg.incomingText, style = MaterialTheme.typography.bodyMedium)
                        if (msg.urgencyReason.isNotBlank()) {
                            Text(
                                text = "Motif : ${msg.urgencyReason}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // Copilot Pending Drafts Section
        if (state.pendingDrafts.isNotEmpty()) {
            item {
                Text(
                    text = "✍️ Brouillons Copilote à valider (${state.pendingDrafts.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(state.pendingDrafts, key = { it.id }) { draft ->
                DraftReviewCard(
                    draft = draft,
                    onApprove = onApproveDraft,
                    onDismiss = { onDismissDraft(draft.id) }
                )
            }
        }


        // Detected Appointments -> 1-tap Google Calendar
        if (state.appointments.isNotEmpty()) {
            item {
                Text(
                    text = "📅 Rendez-vous détectés (${state.appointments.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldPrimary
                )
            }
            items(state.appointments, key = { it.id }) { appt ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = "${appt.title} — ${appt.contactName}", fontWeight = FontWeight.Bold)
                        if (appt.dateIso.isNotBlank()) {
                            Text(text = "Date : ${appt.dateIso}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (appt.location.isNotBlank()) {
                            Text(text = "Lieu : ${appt.location}", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onAddAppointmentToCalendar(appt) }) {
                                Text("Ajouter à Google Agenda")
                            }
                            OutlinedButton(onClick = { onDismissAppointment(appt.id) }) {
                                Text("Retirer")
                            }
                        }
                    }
                }
            }
        }

        // Live AI Clone Simulator
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "🧪 Simulateur de réponse IA",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Testez comment votre clone IA répondra selon la liste choisie avant d'activer le pilote automatique.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ContactCategory.assignableCategories) { cat ->
                            FilterChip(
                                selected = simCategory == cat,
                                onClick = { simCategory = cat },
                                label = { Text("${cat.emoji} ${cat.displayName}") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = simContact,
                        onValueChange = { simContact = it },
                        label = { Text("Nom du contact fictif") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = simMessage,
                        onValueChange = { simMessage = it },
                        label = { Text("Message reçu simulé") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onRunSimulation(simContact, simCategory, simMessage) },
                        enabled = !state.isBusy && simMessage.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Tester la réponse IA")
                    }

                    state.simulationResult?.let { res ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (res.urgency == UrgencyLevel.CRITICAL) AlertRedBg else EmeraldContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Urgence : ${res.urgency.label}" +
                                        if (res.urgencyReason.isNotBlank()) " — ${res.urgencyReason}" else "",
                                    fontWeight = FontWeight.Bold,
                                    color = if (res.urgency == UrgencyLevel.CRITICAL) AlertRed else EmeraldPrimary
                                )
                                Text(text = "Réponse proposée :", style = MaterialTheme.typography.labelMedium)
                                Text(text = res.reply, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DraftReviewCard(
    draft: PendingDraft,
    onApprove: (PendingDraft, String) -> Unit,
    onDismiss: () -> Unit
) {
    var editedText by remember(draft.id) { mutableStateOf(draft.suggestedReply) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "${draft.category.emoji} ${draft.contactName} (${draft.category.displayName})",
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Reçu : ${draft.incomingText}",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = editedText,
                onValueChange = { editedText = it },
                label = { Text("Réponse à envoyer") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onApprove(draft, editedText) }) {
                    Text("Envoyer sur WhatsApp")
                }
                OutlinedButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertRed)
                ) {
                    Text("Ignorer")
                }
            }
        }
    }
}
