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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.drbisay.geminiautoreply.data.AppSettings
import com.drbisay.geminiautoreply.ui.theme.EmeraldPrimary

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSaveSettings: (AppSettings) -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    diagnosticLogs: List<String>,
    onRefreshLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onGetLogsExportText: () -> String
) {
    val clipboardManager = LocalClipboardManager.current
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var replyModel by remember(settings.replyModel) { mutableStateOf(settings.replyModel) }
    var summaryModel by remember(settings.summaryModel) { mutableStateOf(settings.summaryModel) }
    var userDisplayName by remember(settings.userDisplayName) { mutableStateOf(settings.userDisplayName) }
    var globalPersona by remember(settings.globalPersona) { mutableStateOf(settings.globalPersona) }
    var debounceSec by remember(settings.debounceSeconds) { mutableStateOf(settings.debounceSeconds.toString()) }
    var naturalDelaySec by remember(settings.naturalDelaySeconds) { mutableStateOf(settings.naturalDelaySeconds.toString()) }
    var cooldownSec by remember(settings.cooldownSeconds) { mutableStateOf(settings.cooldownSeconds.toString()) }
    var supportWa by remember(settings.supportWhatsApp) { mutableStateOf(settings.supportWhatsApp) }
    var supportWaBiz by remember(settings.supportWhatsAppBusiness) { mutableStateOf(settings.supportWhatsAppBusiness) }
    var quietEnabled by remember(settings.quietHoursEnabled) { mutableStateOf(settings.quietHoursEnabled) }
    var quietStart by remember(settings.quietStartHour) { mutableStateOf(settings.quietStartHour.toString()) }
    var quietEnd by remember(settings.quietEndHour) { mutableStateOf(settings.quietEndHour.toString()) }
    var emergencyKeywords by remember(settings.emergencyKeywords) { mutableStateOf(settings.emergencyKeywords) }
    var holdingReply by remember(settings.emergencyHoldingReply) { mutableStateOf(settings.emergencyHoldingReply) }
    var sendHolding by remember(settings.sendHoldingReplyOnCritical) { mutableStateOf(settings.sendHoldingReplyOnCritical) }

    val presetModels = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-2.5-flash-lite")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Réglages Gemini & Sécurité",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = EmeraldPrimary
            )
        }

        item {
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("Clé API Google Gemini (AI Studio)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = if (settings.apiKeyEncrypted) {
                    "🔒 Clé API chiffrée via Android Keystore (AES-256-GCM)"
                } else if (settings.apiKey.isNotBlank()) {
                    "ℹ️ Enregistrez pour chiffrer la clé via Android Keystore"
                } else {
                    "🔒 La clé saisie sera chiffrée automatiquement via Android Keystore"
                },
                style = MaterialTheme.typography.bodySmall,
                color = EmeraldPrimary
            )
        }

        item {
            Text("Modèle rapide (réponses auto) :", style = MaterialTheme.typography.labelMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(presetModels) { m ->
                    FilterChip(
                        selected = replyModel == m,
                        onClick = { replyModel = m },
                        label = { Text(m) }
                    )
                }
            }
            OutlinedTextField(
                value = replyModel,
                onValueChange = { replyModel = it },
                label = { Text("Nom du modèle réponses") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = summaryModel,
                onValueChange = { summaryModel = it },
                label = { Text("Modèle synthèses & analyse de style") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = userDisplayName,
                onValueChange = { userDisplayName = it },
                label = { Text("Votre nom (ex: Dr Bisay)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = globalPersona,
                onValueChange = { globalPersona = it },
                label = { Text("Instructions globales de personnalité") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Text("Applications surveillées (groupes toujours exclus) :", fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("WhatsApp (com.whatsapp)")
                Switch(checked = supportWa, onCheckedChange = { supportWa = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("WhatsApp Business (com.whatsapp.w4b)")
                Switch(checked = supportWaBiz, onCheckedChange = { supportWaBiz = it })
            }
        }

        item {
            Text("Anti-spam & Rythme humain (secondes) :", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = debounceSec,
                    onValueChange = { debounceSec = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Regroupement") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = naturalDelaySec,
                    onValueChange = { naturalDelaySec = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Délai naturel") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cooldownSec,
                    onValueChange = { cooldownSec = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Cooldown") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Heures silencieuses (urgences toujours alertées)", modifier = Modifier.weight(1f))
                Switch(checked = quietEnabled, onCheckedChange = { quietEnabled = it })
            }
            if (quietEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quietStart,
                        onValueChange = { quietStart = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Début (0-23h)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = quietEnd,
                        onValueChange = { quietEnd = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Fin (0-23h)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Text("Détection d'urgences :", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = emergencyKeywords,
                onValueChange = { emergencyKeywords = it },
                label = { Text("Mots-clés d'alerte instantanée (séparés par virgule)") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Envoyer un message tampon en cas d'urgence critique", modifier = Modifier.weight(1f))
                Switch(checked = sendHolding, onCheckedChange = { sendHolding = it })
            }
            OutlinedTextField(
                value = holdingReply,
                onValueChange = { holdingReply = it },
                label = { Text("Message tampon d'urgence") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Button(
                onClick = {
                    onSaveSettings(
                        settings.copy(
                            apiKey = apiKey,
                            replyModel = replyModel,
                            summaryModel = summaryModel,
                            userDisplayName = userDisplayName,
                            globalPersona = globalPersona,
                            debounceSeconds = debounceSec.toIntOrNull() ?: 5,
                            naturalDelaySeconds = naturalDelaySec.toIntOrNull() ?: 3,
                            cooldownSeconds = cooldownSec.toIntOrNull() ?: 20,
                            supportWhatsApp = supportWa,
                            supportWhatsAppBusiness = supportWaBiz,
                            quietHoursEnabled = quietEnabled,
                            quietStartHour = quietStart.toIntOrNull() ?: 23,
                            quietEndHour = quietEnd.toIntOrNull() ?: 6,
                            emergencyKeywords = emergencyKeywords,
                            emergencyHoldingReply = holdingReply,
                            sendHoldingReplyOnCritical = sendHolding
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Enregistrer tous les réglages")
            }
        }


        item {
            Text("Sauvegarde & Google Drive :", fontWeight = FontWeight.SemiBold)
            Text(
                text = "Exportez vos contacts, vos 8 listes, votre ADN stylistique et vos documents vers Google Drive (ou stockage local) en un clic.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                    Text("Exporter (.json)")
                }
                OutlinedButton(onClick = onRestoreBackup, modifier = Modifier.weight(1f)) {
                    Text("Restaurer (.json)")
                }
            }
        }

        item {
            Text("Journal de diagnostic (clés API masquées) :", fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onRefreshLogs, modifier = Modifier.weight(1f)) {
                    Text("Actualiser")
                }
                OutlinedButton(
                    onClick = { clipboardManager.setText(AnnotatedString(onGetLogsExportText())) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copier")
                }
                OutlinedButton(onClick = onClearLogs, modifier = Modifier.weight(1f)) {
                    Text("Vider")
                }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (diagnosticLogs.isEmpty()) {
                        Text(
                            text = "Aucun événement enregistré pour le moment.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        diagnosticLogs.take(25).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}
