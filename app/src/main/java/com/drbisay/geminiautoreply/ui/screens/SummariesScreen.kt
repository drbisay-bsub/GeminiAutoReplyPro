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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drbisay.geminiautoreply.model.UrgencyLevel
import com.drbisay.geminiautoreply.ui.MainUiState
import com.drbisay.geminiautoreply.ui.theme.AlertRed
import com.drbisay.geminiautoreply.ui.theme.AlertRedBg
import com.drbisay.geminiautoreply.ui.theme.EmeraldPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SummariesScreen(
    state: MainUiState,
    onGenerateSummaryNow: (Long) -> Unit
) {
    val timeFmt = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Synthèses & Journal",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = EmeraldPrimary
            )
            Text(
                text = "Résumé intelligent de vos conversations WhatsApp (urgences, actions à faire, échanges réglés).",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (state.isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onGenerateSummaryNow(24) },
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Synthèse 24h")
                }
                OutlinedButton(
                    onClick = { onGenerateSummaryNow(168) },
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Synthèse 7 jours")
                }
            }
        }

        if (state.summaries.isNotEmpty()) {
            item {
                Text(
                    text = "Synthèses générées",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(state.summaries, key = { it.id }) { summary ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = summary.title, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                        Text(
                            text = "${summary.messageCount} messages analysés • ${summary.urgencyCount} alerte(s)",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(text = summary.content, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Text(
                text = "Journal récent (${state.recentMessages.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (state.recentMessages.isEmpty()) {
            item {
                Text(
                    text = "Aucune conversation interceptée pour le moment.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            items(state.recentMessages.take(30), key = { it.id }) { msg ->
                val isCritical = msg.urgency == UrgencyLevel.CRITICAL
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCritical) AlertRedBg else MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${msg.category.emoji} ${msg.contactName}",
                                fontWeight = FontWeight.Bold,
                                color = if (isCritical) AlertRed else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = timeFmt.format(Date(msg.timestamp)),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Text(text = "Reçu : ${msg.incomingText}", style = MaterialTheme.typography.bodySmall)
                        if (msg.replyText.isNotBlank()) {
                            Text(
                                text = (if (msg.wasAutoSent) "✅ Répondu : " else "📝 Brouillon : ") + msg.replyText,
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldPrimary
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
