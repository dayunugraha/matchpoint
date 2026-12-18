package com.matchpoint.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.matchpoint.app.data.PlayerEntity
import com.matchpoint.app.data.SessionPlayerEntity
import com.matchpoint.app.domain.SessionPlayerState
import com.matchpoint.app.repository.SessionRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class RosterPlayerUi(val sessionPlayer: SessionPlayerEntity, val name: String)

data class SessionRosterUiState(
    val roster: List<RosterPlayerUi> = emptyList(),
    val lockedPlayerIds: Set<UUID> = emptySet(),
    val unregisteredRosterPlayers: List<PlayerEntity> = emptyList()
)

class SessionRosterViewModel(
    private val repository: SessionRepository,
    private val sessionId: UUID
) : ViewModel() {

    val uiState: StateFlow<SessionRosterUiState> = combine(
        repository.observeSessionPlayers(sessionId),
        repository.observeAllPlayers(),
        repository.observeLockedPlayerIds(sessionId)
    ) { sessionPlayers, players, locked ->
        val nameOf = { id: UUID -> players.firstOrNull { it.id == id }?.name ?: "?" }
        val registeredIds = sessionPlayers.map { it.playerId }.toSet()
        SessionRosterUiState(
            lockedPlayerIds = locked,
            roster = sessionPlayers.map { RosterPlayerUi(it, nameOf(it.playerId)) }.sortedBy { it.name.lowercase() },
            unregisteredRosterPlayers = players.filter { it.id !in registeredIds }.sortedBy { it.name.lowercase() }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SessionRosterUiState())

    fun addNewPlayer(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.addNewPlayer(name.trim(), sessionId) }
    }

    fun addPlayers(ids: Collection<UUID>) {
        viewModelScope.launch { ids.forEach { repository.registerExistingPlayer(it, sessionId) } }
    }

    fun addRosterPlayer(name: String, onCreated: (UUID) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch { onCreated(repository.addPlayerToRoster(name.trim()).id) }
    }

    fun toggleAvailable(sessionPlayer: SessionPlayerEntity) {
        viewModelScope.launch {
            repository.setAvailable(sessionPlayer, available = sessionPlayer.state != SessionPlayerState.AVAILABLE)
        }
    }

    /** Names of the draft matches' count this removal would empty — drives the confirm dialog. */
    fun draftMatchCount(sessionPlayer: SessionPlayerEntity, onResult: (Int) -> Unit) {
        viewModelScope.launch { onResult(repository.draftMatchesWithPlayer(sessionId, sessionPlayer.playerId).size) }
    }

    fun remove(sessionPlayer: SessionPlayerEntity) {
        viewModelScope.launch { repository.removeFromSession(sessionPlayer) }
    }

    class Factory(private val repository: SessionRepository, private val sessionId: UUID) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SessionRosterViewModel(repository, sessionId) as T
    }
}
