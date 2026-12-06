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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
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
import com.drbisay.geminiautoreply.model.StyleProfile
import com.drbisay.geminiautoreply.ui.MainUiState
import com.drbisay.geminiautoreply.ui.theme.EmeraldPrimary

@Composable
fun TrainingScreen(
    state: MainUiState,
    onPickWhatsAppExport: () -> Unit,
    onCommitWhatsAppTraining: (String, ContactCategory, Boolean) -> Unit,
    onCancelWhatsAppImport: () -> Unit,
    onRebuildStyleProfile: (ContactCategory) -> Unit,
    onUpdateStyleProfile: (ContactCategory, String) -> Unit,
    onPickKnowledgeFile: (ContactCategory) -> Unit,
    onDeleteKnowledgeDoc: (Long) -> Unit
) {
    var knowledgeCategory by remember { mutableStateOf(ContactCategory.ALL) }
    var editingProfile by remember { mutableStateOf<StyleProfile?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Entraînement Style & Fichiers",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = EmeraldPrimary
            )
            Text(
                text = "Importez vos exports WhatsApp (.txt / .zip) pour apprendre à l'IA à écrire comme vous, ainsi que vos fichiers de référence.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (state.isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // 1. WhatsApp Chat Export Import Card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1. Cloner votre style WhatsApp",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Dans WhatsApp : ouvrez une discussion → ⋮ → Plus → Exporter discussion → Sans média (.txt ou .zip), puis importez-la ici.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Échanges d'entraînement en mémoire : ${state.totalStyleSamples}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                    Button(
                        onClick = onPickWhatsAppExport,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Text(" Importer un export WhatsApp (.txt / .zip)")
                    }
                }
            }
        }

        // 2. Extracted Style Profiles
        item {
            Text(
                text = "ADN Stylistique appris (${state.styleProfiles.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (state.styleProfiles.isEmpty()) {
            item {
                Text(
                    text = "Aucun profil stylistique encore extrait. Importez au moins un export WhatsApp ci-dessus.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            items(state.styleProfiles) { profile ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${profile.category.emoji} ${profile.category.displayName} (${profile.sampleCount} ex.)",
                                fontWeight = FontWeight.Bold
                            )
                            Row {
                                TextButton(onClick = { editingProfile = profile }) { Text("Éditer") }
                            TextButton(onClick = { onRebuildStyleProfile(profile.category) }) {
                                Text("Actualiser")
                            }
                            }
                        }
                        Text(text = profile.dnaSummary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // 3. Knowledge Base File Import
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "2. Base de connaissances (Import fichiers)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Importez des fichiers .txt, .md, .csv ou .json (horaires de consultation, tarifs, protocole patients, disponibilités) pour que l'IA réponde juste.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ContactCategory.entries) { cat ->
                            FilterChip(
                                selected = knowledgeCategory == cat,
                                onClick = { knowledgeCategory = cat },
                                label = { Text("${cat.emoji} ${cat.displayName}") }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onPickKnowledgeFile(knowledgeCategory) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Text(" Importer un document (${knowledgeCategory.displayName})")
                    }
                }
            }
        }

        items(state.knowledgeDocs, key = { it.id }) { doc ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = doc.title, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Portée : ${doc.categoryScope.displayName} • ${doc.content.length} caractères",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = { onDeleteKnowledgeDoc(doc.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
    editingProfile?.let { prof ->
       var editedDna by remember(prof.category) { mutableStateOf(prof.dnaSummary) }
       AlertDialog(onDismissRequest = { editingProfile = null }, title = { Text("Éditer l'ADN : ${prof.category.emoji} ${prof.category.displayName}") }, text = { OutlinedTextField(value = editedDna, onValueChange = { editedDna = it }, label = { Text("Profil stylistique (supprimez les mots parasites)") }, minLines = 6, modifier = Modifier.fillMaxWidth()) }, confirmButton = { Button(onClick = { onUpdateStyleProfile(prof.category, editedDna); editingProfile = null }) { Text("Enregistrer") } }, dismissButton = { TextButton(onClick = { editingProfile = null }) { Text("Annuler") } })
    }
    // Dialog after picking a WhatsApp export: choose "Moi" sender & category
    state.pendingWhatsAppExport?.let { parsed ->
        var chosenSender by remember(parsed.fileName) {
            mutableStateOf(
                parsed.detectedSenders.firstOrNull {
                    it.contains(state.settings.userDisplayName, ignoreCase = true)
                } ?: parsed.detectedSenders.firstOrNull().orEmpty()
            )
        }
        var targetCategory by remember { mutableStateOf(ContactCategory.ALL) }

        AlertDialog(
            onDismissRequest = onCancelWhatsAppImport,
            title = { Text("Configurer l'entraînement IA") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Fichier : ${parsed.fileName} (${parsed.totalLines} messages)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Qui êtes-vous dans cette discussion ?", fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(parsed.detectedSenders.take(10)) { sender ->
                            FilterChip(
                                selected = chosenSender == sender,
                                onClick = { chosenSender = sender },
                                label = { Text(sender) }
                            )
                        }
                    }
                    Text("Appliquer ce style à quelle liste ?", fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ContactCategory.entries) { cat ->
                            FilterChip(
                                selected = targetCategory == cat,
                                onClick = { targetCategory = cat },
                                label = { Text("${cat.emoji} ${cat.displayName}") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onCommitWhatsAppTraining(chosenSender, targetCategory, true) },
                    enabled = chosenSender.isNotBlank()
                ) { Text("Apprendre mon style") }
            },
            dismissButton = {
                TextButton(onClick = onCancelWhatsAppImport) { Text("Annuler") }
            }
        )
    }
}
