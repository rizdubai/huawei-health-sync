package com.pixelhealth.huaweisync

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pixelhealth.huaweisync.data.local.EcgEntity
import com.pixelhealth.huaweisync.ui.EcgWaveformChart
import com.pixelhealth.huaweisync.ui.MainUiState
import com.pixelhealth.huaweisync.ui.MainViewModel
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                HuaweiSyncScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HuaweiSyncScreen(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val ecgList by viewModel.ecgRecords.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as HuaweiSyncApp
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshEnvironment()
    }

    var pendingZipUri by remember { mutableStateOf<Uri?>(null) }
    var zipPassword by remember { mutableStateOf("") }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingZipUri = uri
        }
    }

    if (pendingZipUri != null) {
        AlertDialog(
            onDismissRequest = { pendingZipUri = null },
            title = { Text("Huawei Archive Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the password you set in Huawei Privacy Center (leave blank if unencrypted).")
                    OutlinedTextField(
                        value = zipPassword,
                        onValueChange = { zipPassword = it },
                        label = { Text("ZIP Password") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val uri = pendingZipUri!!
                    pendingZipUri = null
                    viewModel.importHistoricalZip(uri, zipPassword.ifBlank { null })
                    zipPassword = ""
                }) {
                    Text("Import & Sync")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingZipUri = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Huawei → Health Connect", fontWeight = FontWeight.SemiBold) }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Sync, contentDescription = null) },
                    label = { Text("Sync") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                    label = { Text("ECG (${ecgList.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    label = { Text("Guide") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (selectedTab) {
                0 -> SyncDashboardTab(
                    state = state,
                    onGrantPermissions = {
                        permissionLauncher.launch(app.healthConnectManager.requiredPermissions)
                    },
                    onPickZip = {
                        zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed"))
                    }
                )
                1 -> EcgListTab(ecgList)
                2 -> GuideTab()
            }
        }
    }
}

@Composable
private fun SyncDashboardTab(
    state: MainUiState,
    onGrantPermissions: () -> Unit,
    onPickZip: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Health Connect Status", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (state.permissionsGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                        Text(
                            if (!state.healthConnectAvailable) "Health Connect not available"
                            else if (state.permissionsGranted) "All write & read permissions granted"
                            else "Permissions required to write Huawei data"
                        )
                    }
                    if (!state.permissionsGranted && state.healthConnectAvailable) {
                        Button(onClick = onGrantPermissions) {
                            Text("Grant Health Connect Permissions")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Historical Data Import", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Import your full Huawei Health history (steps, heart rate, SpO2, sleep, workouts, weight, blood pressure, and ECG) from a Huawei Privacy Center ZIP export.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = onPickZip,
                        enabled = !state.isSyncing && state.permissionsGranted
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Select Huawei Export ZIP")
                    }
                    if (state.isSyncing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(state.statusMessage, style = MaterialTheme.typography.bodySmall)
                    state.errorMessage?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        state.lastSummary?.let { s ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Last Import Summary", style = MaterialTheme.typography.titleMedium)
                        Text("Steps intervals: ${s.stepsCount}")
                        Text("Heart rate samples: ${s.heartRateSamplesCount}")
                        Text("SpO2 readings: ${s.spo2Count}")
                        Text("Sleep sessions: ${s.sleepSessionsCount}")
                        Text("Workouts (with GPS): ${s.workoutsCount}")
                        Text("Weight & BP records: ${s.weightCount + s.bloodPressureCount}")
                        Text("ECG waveforms saved locally: ${s.ecgStoredLocallyCount} (${s.ecgHeartRateSyncedCount} HR synced to Health Connect)")
                    }
                }
            }
        }
    }
}

@Composable
private fun EcgListTab(records: List<EcgEntity>) {
    if (records.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No ECG records imported yet.")
        }
        return
    }
    val formatter = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(records, key = { it.id }) { ecg ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ecg.classification, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${ecg.averageHeartRateBpm} BPM", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(formatter.format(Date(ecg.timestampMillis)), style = MaterialTheme.typography.bodySmall)
                    if (ecg.waveformCsv.isNotBlank()) {
                        EcgWaveformChart(ecg.waveformCsv)
                    } else {
                        Text("Summary-only ECG record (no waveform array in export).", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideTab() {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("How to Export Historical Huawei Health Data", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "1. Open Huawei Health → Me → Settings → Privacy Center → Request Your Data.
" +
                "2. Select Health and set a ZIP password.
" +
                "3. Download the ZIP from Huawei's email link and select it on the Sync tab."
            )
        }
        item {
            Text("About ECG & Health Connect", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Google Health Connect does not have a native ECG waveform record type. " +
                "This app syncs your ECG average heart rate to Health Connect and stores the full ECG rhythm & waveform locally in the ECG tab."
            )
        }
    }
}
