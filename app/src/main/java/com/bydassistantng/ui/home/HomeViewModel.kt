package com.bydassistantng.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bydassistantng.data.CoreFeatures
import com.bydassistantng.data.PreferencesRepository
import com.bydassistantng.gemini.TurnStatus
import com.bydassistantng.offline.OfflineSession
import com.bydassistantng.update.UpdateManager
import com.bydassistantng.update.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import javax.inject.Inject

sealed interface HomeUiState {
    data object Idle : HomeUiState
    data object Connecting : HomeUiState
    data object Listening : HomeUiState
    data object Thinking : HomeUiState
    data class Dispatching(val displayName: String) : HomeUiState
    data class Speaking(val text: String) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

/** Original Home screen contract; all recognition and command work now happens locally. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val offline: OfflineSession,
    preferencesRepository: PreferencesRepository,
    private val updateManager: UpdateManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = offline.status.map { status ->
        when (status) {
            TurnStatus.Listening -> HomeUiState.Listening
            TurnStatus.Thinking -> HomeUiState.Thinking
            is TurnStatus.DispatchingCommand -> HomeUiState.Dispatching(status.displayName)
            is TurnStatus.Speaking -> HomeUiState.Speaking(status.text)
            is TurnStatus.Failed -> HomeUiState.Error(status.message)
            TurnStatus.Done -> HomeUiState.Idle
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Idle)

    val vehicleControlEnabled = preferencesRepository.vehicleControlEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoreFeatures.VEHICLE_CONTROL_DEFAULT)
    val updateState: StateFlow<UpdateState> = updateManager.state
    val justUpdatedTo: StateFlow<String?> = updateManager.justUpdatedTo
    fun dismissJustUpdated() = updateManager.dismissJustUpdated()
    fun onMicTapped() = offline.toggle()
}
