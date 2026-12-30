package com.drbisay.geminiautoreply

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.service.CalendarHelper
import com.drbisay.geminiautoreply.ui.MainViewModel
import com.drbisay.geminiautoreply.ui.screens.ContactsScreen
import com.drbisay.geminiautoreply.ui.screens.DashboardScreen
import com.drbisay.geminiautoreply.ui.screens.SettingsScreen
import com.drbisay.geminiautoreply.ui.screens.SummariesScreen
import com.drbisay.geminiautoreply.ui.screens.TrainingScreen
import com.drbisay.geminiautoreply.ui.theme.GeminiAutoReplyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GeminiAutoReplyTheme {
                GeminiAutoReplyApp()
            }
        }
    }
}

@Composable
fun GeminiAutoReplyApp(vm: MainViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    // Notification permission on Android 13+
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    // Contacts permission launcher
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.loadPhoneContactsForSelection()
        }
    }

    // Pending category for file imports
    var pendingContactImportCategory by remember { androidx.compose.runtime.mutableStateOf(ContactCategory.INCONNUS) }
    var pendingKnowledgeCategory by remember { androidx.compose.runtime.mutableStateOf(ContactCategory.ALL) }

    // SAF File Pickers (work on Android 8..15 without legacy storage permissions!)
    val contactsFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importContactsFromFile(uri, pendingContactImportCategory)
        }
    }

    val whatsAppExportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.loadWhatsAppExportFile(uri)
        }
    }

    val knowledgeFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importKnowledgeFile(uri, pendingKnowledgeCategory)
        }
    }


    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            vm.exportBackup(uri)
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.restoreBackup(uri)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; vm.refreshAll() },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Accueil") },
                    label = { Text("Accueil") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Contacts, contentDescription = "Listes") },
                    label = { Text("Listes") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "Style IA") },
                    label = { Text("Style IA") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Summarize, contentDescription = "Synthèses") },
                    label = { Text("Synthèses") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Réglages") },
                    label = { Text("Réglages") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> DashboardScreen(
                    state = state,
                    onToggleMaster = { vm.toggleMasterEnabled(it) },
                    onOpenNotificationSettings = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    onRefreshStatus = { vm.refreshAll() },
                    onApproveDraft = { draft, edited -> vm.approveAndSendDraft(draft, edited) },
                    onDismissDraft = { vm.dismissDraft(it) },
                    onAddAppointmentToCalendar = { CalendarHelper.openInGoogleCalendar(context, it) },
                    onDismissAppointment = { vm.deleteAppointment(it) },
                    onRunSimulation = { name, cat, msg -> vm.runSimulation(name, cat, msg) }
                )
                1 -> ContactsScreen(
                    state = state,
                    onRequestPhoneContacts = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            vm.loadPhoneContactsForSelection()
                        } else {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    onImportPhoneContacts = { list, cat -> vm.importSelectedPhoneContacts(list, cat) },
                    onRequestImportContactsFile = { cat ->
                        pendingContactImportCategory = cat
                        contactsFilePicker.launch(arrayOf("text/*", "text/vcard", "text/x-vcard", "application/octet-stream", "*/*"))
                    },
                    onSaveContact = { vm.saveContact(it) },
                    onDeleteContact = { vm.deleteContact(it) },
                    onSaveCategoryRule = { vm.saveCategoryRule(it) }
                )
                2 -> TrainingScreen(
                    state = state,
                    onPickWhatsAppExport = {
                        whatsAppExportPicker.launch(arrayOf("text/plain", "application/zip", "*/*"))
                    },
                    onCommitWhatsAppTraining = { sender, cat, analyze ->
                        vm.commitWhatsAppTraining(sender, cat, analyze)
                    },
                    onCancelWhatsAppImport = { vm.clearPendingWhatsAppExport() },
                    onRebuildStyleProfile = { vm.rebuildStyleProfile(it) },
                    onUpdateStyleProfile = { cat, dna -> vm.updateStyleProfileText(cat, dna) },
                    onPickKnowledgeFile = { cat ->
                        pendingKnowledgeCategory = cat
                        knowledgeFilePicker.launch(arrayOf("text/*", "application/json", "*/*"))
                    },
                    onDeleteKnowledgeDoc = { vm.deleteKnowledgeDoc(it) }
                )
                3 -> SummariesScreen(
                    state = state,
                    onGenerateSummaryNow = { hours -> vm.generateSummaryNow(hours) }
                )
                4 -> SettingsScreen(
                    settings = state.settings,
                    onSaveSettings = { vm.saveSettings(it) },
                    onExportBackup = { exportBackupLauncher.launch("GeminiAutoReplyPro_backup.json") },
                    onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        diagnosticLogs = state.diagnosticLogs,
                        onRefreshLogs = { vm.refreshDiagnosticLogs() },
                        onClearLogs = { vm.clearDiagnosticLogs() },
                        onGetLogsExportText = { vm.getDiagnosticExportText() }
                )
            }
        }
    }
}
