package com.drbisay.geminiautoreply.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drbisay.geminiautoreply.model.CategoryRule
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.ContactItem
import com.drbisay.geminiautoreply.model.PhoneContactCandidate
import com.drbisay.geminiautoreply.model.ReplyMode
import com.drbisay.geminiautoreply.ui.MainUiState
import com.drbisay.geminiautoreply.ui.theme.EmeraldPrimary

@Composable
fun ContactsScreen(
    state: MainUiState,
    onRequestPhoneContacts: () -> Unit,
    onImportPhoneContacts: (List<PhoneContactCandidate>, ContactCategory) -> Unit,
    onRequestImportContactsFile: (ContactCategory) -> Unit,
    onSaveContact: (ContactItem) -> Unit,
    onDeleteContact: (ContactItem) -> Unit,
    onSaveCategoryRule: (CategoryRule) -> Unit
) {
    var selectedCategory by remember { mutableStateOf(ContactCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddContactDialog by remember { mutableStateOf(false) }
    var editingRuleCategory by remember { mutableStateOf<ContactCategory?>(null) }

    val filteredContacts = state.contacts.filter { contact ->
        val matchesCat = selectedCategory == ContactCategory.ALL || contact.category == selectedCategory
        val matchesSearch = searchQuery.isBlank() ||
            contact.name.contains(searchQuery, ignoreCase = true) ||
            contact.phone.contains(searchQuery, ignoreCase = true)
        matchesCat && matchesSearch
    }

    val activeRule = state.categoryRules.firstOrNull { it.category == selectedCategory }
        ?: CategoryRule(category = selectedCategory)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Listes & Contacts",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = EmeraldPrimary
        )

        // 8 Category Filter Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ContactCategory.entries) { cat ->
                val count = if (cat == ContactCategory.ALL) {
                    state.contacts.size
                } else {
                    state.contacts.count { it.category == cat }
                }
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text("${cat.emoji} ${cat.displayName} ($count)") }
                )
            }
        }

        // Category Rule Banner
        if (selectedCategory != ContactCategory.ALL) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Règle ${selectedCategory.displayName} : ${activeRule.mode.label}",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = if (activeRule.enabled) "Active • Cliquez pour régler le ton" else "Désactivée",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(onClick = { editingRuleCategory = selectedCategory }) {
                        Icon(Icons.Default.Tune, contentDescription = "Configurer la règle")
                    }
                }
            }
        }

        // Action Buttons: Import Phonebook, Import CSV/VCF, Manual Add
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRequestPhoneContacts,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Text(" Répertoire")
            }
            OutlinedButton(
                onClick = {
                    val target = if (selectedCategory == ContactCategory.ALL) ContactCategory.INCONNUS else selectedCategory
                    onRequestImportContactsFile(target)
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null)
                Text(" CSV / VCF")
            }
            OutlinedButton(onClick = { showAddContactDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Ajouter")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Rechercher un contact...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filteredContacts.isEmpty()) {
                item {
                    Text(
                        text = "Aucun contact dans cette liste. Importez depuis votre répertoire ou un fichier CSV/VCF.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            items(filteredContacts, key = { it.id }) { contact ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${contact.category.emoji} ${contact.name}",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = buildString {
                                    append(contact.category.displayName)
                                    if (contact.phone.isNotBlank()) append(" • ${contact.phone}")
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (contact.customNote.isNotBlank()) {
                                Text(
                                    text = "Note : ${contact.customNote}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        Switch(
                            checked = contact.autoReplyEnabled,
                            onCheckedChange = { enabled ->
                                onSaveContact(contact.copy(autoReplyEnabled = enabled))
                            }
                        )
                        IconButton(onClick = { onDeleteContact(contact) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                        }
                    }
                }
            }
        }
    }

    // Dialog: Add Manual Contact
    if (showAddContactDialog) {
        AddContactDialog(
            initialCategory = if (selectedCategory == ContactCategory.ALL) ContactCategory.AMIS else selectedCategory,
            onDismiss = { showAddContactDialog = false },
            onConfirm = { item ->
                onSaveContact(item)
                showAddContactDialog = false
            }
        )
    }

    // Dialog: Multi-Select Phone Contacts Import
    if (state.phoneContactCandidates.isNotEmpty()) {
        PhoneContactsPickerDialog(
            candidates = state.phoneContactCandidates,
            defaultCategory = if (selectedCategory == ContactCategory.ALL) ContactCategory.FAMILLE else selectedCategory,
            onDismiss = { onImportPhoneContacts(emptyList(), ContactCategory.INCONNUS) },
            onConfirm = { picked, cat -> onImportPhoneContacts(picked, cat) }
        )
    }

    // Dialog: Category Rule Editor
    editingRuleCategory?.let { cat ->
        val rule = state.categoryRules.firstOrNull { it.category == cat } ?: CategoryRule(cat)
        CategoryRuleDialog(
            rule = rule,
            onDismiss = { editingRuleCategory = null },
            onSave = { updated ->
                onSaveCategoryRule(updated)
                editingRuleCategory = null
            }
        )
    }
}

@Composable
private fun AddContactDialog(
    initialCategory: ContactCategory,
    onDismiss: () -> Unit,
    onConfirm: (ContactItem) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(initialCategory) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom exact sur WhatsApp") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Téléphone (optionnel)") }, singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note contexte IA (ex: patient post-op, épouse)") })
                Text("Liste :", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ContactCategory.assignableCategories) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text("${cat.emoji} ${cat.displayName}") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(ContactItem(name = name, phone = phone, category = category, customNote = note)) },
                enabled = name.isNotBlank()
            ) { Text("Enregistrer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun PhoneContactsPickerDialog(
    candidates: List<PhoneContactCandidate>,
    defaultCategory: ContactCategory,
    onDismiss: () -> Unit,
    onConfirm: (List<PhoneContactCandidate>, ContactCategory) -> Unit
) {
    var filter by remember { mutableStateOf("") }
    var targetCat by remember { mutableStateOf(defaultCategory) }
    val selectedNames = remember { mutableStateListOf<String>() }

    val visible = candidates.filter {
        filter.isBlank() || it.name.contains(filter, true) || it.phone.contains(filter, true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sélectionner des contacts (${selectedNames.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Affecter à la liste :", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ContactCategory.assignableCategories) { cat ->
                        FilterChip(
                            selected = targetCat == cat,
                            onClick = { targetCat = cat },
                            label = { Text("${cat.emoji} ${cat.displayName}") }
                        )
                    }
                }
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    label = { Text("Filtrer par nom ou numéro") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(visible) { cand ->
                        val checked = selectedNames.contains(cand.name)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) selectedNames.add(cand.name) else selectedNames.remove(cand.name)
                                }
                            )
                            Column {
                                Text(cand.name, fontWeight = FontWeight.Medium)
                                Text(cand.phone, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = candidates.filter { selectedNames.contains(it.name) }
                    onConfirm(chosen, targetCat)
                },
                enabled = selectedNames.isNotEmpty()
            ) { Text("Importer (${selectedNames.size})") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}

@Composable
private fun CategoryRuleDialog(
    rule: CategoryRule,
    onDismiss: () -> Unit,
    onSave: (CategoryRule) -> Unit
) {
    var enabled by remember { mutableStateOf(rule.enabled) }
    var mode by remember { mutableStateOf(rule.mode) }
    var tonePrompt by remember { mutableStateOf(rule.customTonePrompt) }
    var holdingOnUrgency by remember { mutableStateOf(rule.allowUrgencyHoldingReply) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Règle : ${rule.category.emoji} ${rule.category.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Activer pour cette liste")
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Text("Mode de réponse :", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ReplyMode.entries) { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Message tampon si urgence", modifier = Modifier.weight(1f))
                    Switch(checked = holdingOnUrgency, onCheckedChange = { holdingOnUrgency = it })
                }
                OutlinedTextField(
                    value = tonePrompt,
                    onValueChange = { tonePrompt = it },
                    label = { Text("Consigne de ton pour Gemini") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    rule.copy(
                        enabled = enabled,
                        mode = mode,
                        customTonePrompt = tonePrompt,
                        allowUrgencyHoldingReply = holdingOnUrgency
                    )
                )
            }) { Text("Enregistrer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
