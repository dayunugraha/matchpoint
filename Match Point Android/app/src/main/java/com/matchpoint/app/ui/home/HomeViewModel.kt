package com.matchpoint.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.matchpoint.app.data.AppPreferences
import com.matchpoint.app.data.MatchEntity
import com.matchpoint.app.data.MatchParticipantEntity
import com.matchpoint.app.data.SessionEntity
import com.matchpoint.app.data.SessionPlayerEntity
import com.matchpoint.app.domain.DeuceMode
import com.matchpoint.app.domain.MatchStatus
import com.matchpoint.app.domain.MatchType
import com.matchpoint.app.domain.Side
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.repository.rankedByStanding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class SessionPlayerUi(val sessionPlayer: SessionPlayerEntity, val name: String)

data class MatchUi(
    val match: MatchEntity,
    val sideANames: List<String>,
    val sideBNames: List<String>,
    val sideACount: Int,
    val sideBCount: Int
) {
    val isReadyToStart: Boolean
        get() {
            val required = match.type.requiredPlayerCount / 2
            return match.status == MatchStatus.DRAFT && sideACount == required && sideBCount == required
        }

    val hasAnyPlayers: Boolean get() = sideACount > 0 || sideBCount > 0
}

data class HomeUiState(
    val activeSession: SessionEntity? = null,
    val roster: List<SessionPlayerUi> = emptyList(),
    val matches: List<MatchUi> = emptyList(),
    val standings: List<SessionPlayerUi> = emptyList(),
    val liveMatch: MatchUi? = null,
    val draftMatch: MatchUi? = null,
    val drafts: List<MatchUi> = emptyList(),
    val availableCount: Int = 0,
    val readyCount: Int = 0,
    /** Drafts exist but no longer match who is Ready — offer to re-generate. */
    val suggestRegenerate: Boolean = false
) {
    val draftType: MatchType get() = drafts.firstOrNull { !it.match.isCustom }?.match?.type ?: activeSession?.preferredMatchType ?: MatchType.DOUBLES
    val canGenerate: Boolean get() = readyCount >= draftType.requiredPlayerCount
    val hasPlannedPlayers: Boolean get() = drafts.any { it.hasAnyPlayers }
    /** Brand-new mabar: only the untouched empty draft exists, so show just Generate / Custom. */
    val isFresh: Boolean get() = matches.size == 1 && drafts.size == 1 && !hasPlannedPlayers
}

class HomeViewModel(
    private val repository: SessionRepository,
    val preferences: AppPreferences
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HomeUiState> = repository.observeActiveSession()
        .flatMapLatest { session ->
            if (session == null) {
                flowOf(HomeUiState())
            } else {
                combine(
                    repository.observeSessionPlayers(session.id),
                    repository.observeAllPlayers(),
                    repository.observeMatches(session.id),
                    matchParticipantsFlow(session.id)
                ) { sessionPlayers, players, matches, participantsByMatch ->
                    val nameOf = { id: UUID -> players.firstOrNull { it.id == id }?.name ?: "?" }
                    val roster = sessionPlayers.map { SessionPlayerUi(it, nameOf(it.playerId)) }
                    val matchesUi = matches.map { m ->
                        val participants = participantsByMatch[m.id].orEmpty()
                        val sideA = participants.filter { it.side == Side.A }.sortedBy { it.teamOrder }
                        val sideB = participants.filter { it.side == Side.B }.sortedBy { it.teamOrder }
                        MatchUi(m, sideA.map { nameOf(it.playerId) }, sideB.map { nameOf(it.playerId) }, sideA.size, sideB.size)
                    }
                    val standings = sessionPlayers.rankedByStanding(nameOf).map { SessionPlayerUi(it, nameOf(it.playerId)) }
                    val drafts = matchesUi.filter { it.match.status == MatchStatus.DRAFT }
                    val ready = sessionPlayers.filter { it.state != com.matchpoint.app.domain.SessionPlayerState.REGISTERED }.map { it.playerId }.toSet()
                    val planned = drafts.flatMap { m -> participantsByMatch[m.match.id].orEmpty().map { it.playerId } }.toSet()
                    val onCourt = matchesUi.filter { it.match.status == MatchStatus.LIVE }.flatMap { m -> participantsByMatch[m.match.id].orEmpty().map { it.playerId } }.toSet()
                    // Re-generate leaves custom matches alone, so only a generated schedule can be out of date.
                    val generated = drafts.filter { !it.match.isCustom && it.hasAnyPlayers }
                    val generatedPlayers = generated.flatMap { m -> participantsByMatch[m.match.id].orEmpty().map { it.playerId } }.toSet()
                    val suggest = generated.isNotEmpty() && (
                        ready.any { it !in planned && it !in onCourt } || generatedPlayers.any { it !in ready } ||
                            generated.any { !it.isReadyToStart }
                        )
                    HomeUiState(
                        activeSession = session,
                        roster = roster,
                        matches = matchesUi,
                        standings = standings,
                        liveMatch = matchesUi.firstOrNull { it.match.status == MatchStatus.LIVE },
                        draftMatch = drafts.firstOrNull(),
                        drafts = drafts,
                        availableCount = sessionPlayers.count { it.state == com.matchpoint.app.domain.SessionPlayerState.AVAILABLE },
                        readyCount = ready.size,
                        suggestRegenerate = suggest
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun matchParticipantsFlow(sessionId: UUID) =
        repository.observeMatches(sessionId).flatMapLatest { matches ->
            if (matches.isEmpty()) {
                flowOf(emptyMap<UUID, List<MatchParticipantEntity>>())
            } else {
                combine(matches.map { m -> repository.observeParticipants(m.id) }) { lists ->
                    matches.mapIndexed { i, m -> m.id to lists[i] }.toMap()
                }
            }
        }

    val allPlayers: StateFlow<List<com.matchpoint.app.data.PlayerEntity>> = repository.observeAllPlayers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Adds a brand new person to the permanent roster (used by the player picker when creating a mabar). */
    fun addRosterPlayer(name: String, onCreated: (UUID) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch { onCreated(repository.addPlayerToRoster(name.trim()).id) }
    }

    /** Draft-row-immediately pattern: creates the Session row right away so the sheet can register/finalize it. */
    fun startDraftSession(onCreated: (UUID) -> Unit) {
        viewModelScope.launch { onCreated(repository.startSession().id) }
    }

    fun cancelDraftSession(sessionId: UUID) {
        viewModelScope.launch { repository.cancelDraftSession(sessionId) }
    }

    fun finalizeSession(
        sessionId: UUID,
        name: String,
        matchType: MatchType,
        firstToGames: Int,
        deuceMode: DeuceMode,
        playerIds: Collection<UUID>,
        startTime: Long?,
        endTime: Long?,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            // Everyone starts Not ready; the host flips them to Ready as they arrive.
            playerIds.forEach { repository.registerExistingPlayer(it, sessionId) }
            // The draft must exist before the session turns ACTIVE: Home auto-creates a default
            // draft for an active session without one, which would ignore the chosen deuce mode.
            repository.createDraftMatch(sessionId, matchType, firstToGames, deuceMode)
            repository.finalizeSession(sessionId, name, matchType, firstToGames, startTime, endTime)
            com.matchpoint.app.audio.SoundManager.play(listOf("mabar_ready"))
            onDone()
        }
    }

    fun renameSession(newName: String) {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch { repository.renameSession(session, newName) }
    }

    fun updateSessionDetails(name: String, date: Long, startTime: Long?, endTime: Long?) {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch { repository.updateSessionDetails(session, name, date, startTime, endTime) }
    }

    fun endSession() {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch { repository.endSession(session) }
    }

    /** A finished match leaves the mabar with no next one; make sure an empty draft is ready. */
    fun ensureNextMatch() {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch {
            repository.ensureNextDraftMatch(session.id, preferences.defaultDeuceMode.value)
        }
    }

    fun setPlayerReady(playerId: UUID, ready: Boolean) {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch { repository.setPlayerReady(session.id, playerId, ready) }
    }

    /** Replaces every draft with 5 fair rounds among the Ready players. */
    /** True while (re)generating, so the matches area can show a skeleton instead of snapping. */
    private val _generating = kotlinx.coroutines.flow.MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating

    fun generateMatches() {
        val session = uiState.value.activeSession ?: return
        if (_generating.value) return
        viewModelScope.launch {
            _generating.value = true
            // Generation is instant; hold the skeleton briefly so the change reads as a transition.
            kotlinx.coroutines.delay(650)
            repository.generateRounds(session.id, preferences.defaultDeuceMode.value)
            _generating.value = false
        }
    }

    fun addCustomMatch(type: MatchType, onCreated: (UUID) -> Unit) {
        val session = uiState.value.activeSession ?: return
        viewModelScope.launch { onCreated(repository.addCustomDraft(session.id, type, preferences.defaultDeuceMode.value).id) }
    }

    fun finishWithScore(match: MatchEntity, scoreA: Int, scoreB: Int) {
        viewModelScope.launch {
            if (repository.finishWithScore(match, scoreA, scoreB)) {
                com.matchpoint.app.audio.SoundManager.play(com.matchpoint.app.domain.AudioEventMapper.matchComplete())
            }
        }
    }

    fun abandonMatch(match: MatchEntity) {
        viewModelScope.launch { repository.abandonLiveMatch(match) }
    }

    fun removeDraft(match: MatchEntity) {
        viewModelScope.launch { repository.deleteDraft(match) }
    }

    fun startMatch(match: MatchEntity, onStarted: (UUID) -> Unit) {
        viewModelScope.launch {
            repository.startMatch(match)
            com.matchpoint.app.audio.SoundManager.play(com.matchpoint.app.domain.AudioEventMapper.matchStart)
            onStarted(match.id)
        }
    }

    class Factory(private val repository: SessionRepository, private val preferences: AppPreferences) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repository, preferences) as T
    }
}
