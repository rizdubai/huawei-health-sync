package com.pixelhealth.huaweisync.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pixelhealth.huaweisync.HuaweiSyncApp
import com.pixelhealth.huaweisync.data.huawei.HuaweiHealthKitBridge
import com.pixelhealth.huaweisync.data.huawei.HuaweiZipImporter
import com.pixelhealth.huaweisync.data.local.EcgEntity
import com.pixelhealth.huaweisync.data.sync.SyncSummary
import com.pixelhealth.huaweisync.data.sync.SyncWorker
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class MainUiState(
    val healthConnectAvailable: Boolean = false,
    val permissionsGranted: Boolean = false,
    val huaweiHealthInstalled: Boolean = false,
    val isSyncing: Boolean = false,
    val statusMessage: String = "Ready to import historical Huawei Health data or sync live.",
    val lastSummary: SyncSummary? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as HuaweiSyncApp
    private val hcManager = app.healthConnectManager
    private val zipImporter = HuaweiZipImporter(application)
    private val hmsBridge = HuaweiHealthKitBridge(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val ecgRecords: StateFlow<List<EcgEntity>> = app.database.ecgDao()
        .observeAllEcg()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            val available = hcManager.isAvailable()
            val granted = if (available) hcManager.hasAllPermissions() else false
            val huaweiInstalled = hmsBridge.isHuaweiHealthInstalled()
            _uiState.update {
                it.copy(
                    healthConnectAvailable = available,
                    permissionsGranted = granted,
                    huaweiHealthInstalled = huaweiInstalled
                )
            }
            if (granted) {
                SyncWorker.schedulePeriodicSync(app)
            }
        }
    }

    fun importHistoricalZip(uri: Uri, password: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, errorMessage = null, statusMessage = "Extracting Huawei archive...") }
            val parsed = zipImporter.importFromUri(uri, password)
            parsed.onSuccess { bundle ->
                _uiState.update { it.copy(statusMessage = "Writing historical records to Health Connect...") }
                runCatching {
                    hcManager.syncBundle(bundle, app.database.ecgDao())
                }.onSuccess { summary ->
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            lastSummary = summary,
                            statusMessage = "Historical import complete!"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(isSyncing = false, errorMessage = err.message ?: "Failed writing to Health Connect")
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSyncing = false, errorMessage = err.message ?: "Failed to parse Huawei ZIP")
                }
            }
        }
    }
}
