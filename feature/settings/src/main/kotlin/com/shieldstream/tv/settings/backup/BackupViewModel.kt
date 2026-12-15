package com.shieldstream.tv.settings.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BackupUiState {
    data object Loading : BackupUiState
    data class Ready(val connection: BackupConnection) : BackupUiState
    data object Expired : BackupUiState
    data object Error : BackupUiState
}

@HiltViewModel
class BackupViewModel @Inject constructor(private val server: BackupServer) : ViewModel() {
    private val _uiState = MutableStateFlow<BackupUiState>(BackupUiState.Loading)
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()
    val imported: StateFlow<Boolean> = server.imported
    val partialImport: StateFlow<Boolean> = server.partialImport
    private var job: Job? = null

    fun start() {
        job?.cancel()
        _uiState.value = BackupUiState.Loading
        job = viewModelScope.launch {
            val connection = runCatching { withContext(Dispatchers.IO) { server.start() } }.getOrElse {
                _uiState.value = BackupUiState.Error
                return@launch
            }
            _uiState.value = BackupUiState.Ready(connection)
            delay((connection.expiresAt - System.currentTimeMillis()).coerceAtLeast(0))
            server.stop()
            _uiState.value = BackupUiState.Expired
        }
    }

    fun stop() {
        job?.cancel()
        server.stop()
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }
}
