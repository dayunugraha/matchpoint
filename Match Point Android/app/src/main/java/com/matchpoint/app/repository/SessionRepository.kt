package com.matchpoint.app.repository

import com.matchpoint.app.data.playedAt
import com.matchpoint.app.data.AppDatabase
import com.matchpoint.app.data.MatchEntity
import com.matchpoint.app.data.MatchParticipantEntity
import com.matchpoint.app.data.PlayerEntity
import com.matchpoint.app.data.SessionEntity
import com.matchpoint.app.data.deuceMode
import com.matchpoint.app.data.withDeuceMode
import com.matchpoint.app.domain.DeuceMode
import com.matchpoint.app.data.SessionPlayerEntity
import com.matchpoint.app.domain.EligiblePlayer
import com.matchpoint.app.domain.MatchConfig
import com.matchpoint.app.domain.MatchGenerator
import com.matchpoint.app.domain.MatchOutcome
import com.matchpoint.app.domain.MatchState
import com.matchpoint.app.domain.MatchStatus
import com.matchpoint.app.domain.MatchType
import androidx.room.withTransaction
import com.matchpoint.app.domain.PairingHistory
import com.matchpoint.app.domain.PlayerRef
import com.matchpoint.app.domain.SessionPlayerState
import com.matchpoint.app.domain.SessionStatus
import com.matchpoint.app.domain.Side
import com.matchpoint.app.domain.TennisScoringEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * The only place allowed to mutate persisted state — UI/ViewModels never
 * write to Room directly, mirroring the iOS `SessionService`.
 */
/** How many draft rounds Generate / Re-generate lays out. Only the next one is shown, so a long queue keeps "next" always ready. */
const val DRAFT_ROUNDS = 30
private const val NO_END_TIME_MS = 12 * 3600_000L
private const val LIVE_GRACE_MS = 2 * 3600_000L

class SessionRepository(private val db: AppDatabase) {

    private val playerDao = db.playerDao()
    private val sessionDao = db.sessionDao()
    private val sessionPlayerDao = db.sessionPlayerDao()
    private val matchDao = db.matchDao()
    private val participantDao = db.matchParticipantDao()
    private val scoreEventDao = db.scoreEventDao()

    // ---- Session ----------------------------------------------------

    fun observeActiveSession(): Flow<SessionEntity?> = sessionDao.observeActive()
    fun observeAllSessions(): Flow<List<SessionEntity>> = sessionDao.observeAll()
    fun observeSession(id: UUID): Flow<SessionEntity?> = sessionDao.observeById(id)

    /** Creates a draft session immediately so players can be registered while the creation UI is open. */
    suspend fun startSession(name: String = "Mabar"): SessionEntity {
        val session = SessionEntity(
            id = UUID.randomUUID(),
            name = name,
            date = dayTruncated(System.currentTimeMillis()),
            createdAt = System.currentTimeMillis(),
            status = SessionStatus.DRAFT,
            preferredMatchType = MatchType.DOUBLES,
            preferredFirstToGames = 4,
            startTime = null,
            endTime = null,
            customBadgeImageData = null
        )
        sessionDao.insert(session)
        return session
    }

    /** Discards a draft session (and anything registered to it) if the creation flow is cancelled. */
    suspend fun cancelDraftSession(sessionId: UUID) {
        val session = sessionDao.getById(sessionId) ?: return
        if (session.status == SessionStatus.DRAFT) sessionDao.delete(session)
    }

    suspend fun finalizeSession(
        sessionId: UUID,
        name: String,
        preferredMatchType: MatchType,
        preferredFirstToGames: Int,
        startTime: Long?,
        endTime: Long?
    ) {
        val session = sessionDao.getById(sessionId) ?: return
        sessionDao.update(
            session.copy(
                name = name,
                status = SessionStatus.ACTIVE,
                preferredMatchType = preferredMatchType,
                preferredFirstToGames = preferredFirstToGames,
                startTime = startTime,
                endTime = endTime
            )
        )
    }

    suspend fun renameSession(session: SessionEntity, name: String) = sessionDao.update(session.copy(name = name))

    suspend fun updateSessionSchedule(session: SessionEntity, startTime: Long?, endTime: Long?) =
        sessionDao.update(session.copy(startTime = startTime, endTime = endTime))

    /** Full "Edit Mabar" update — name, date, and planned time window in one go. */
    suspend fun updateSessionDetails(session: SessionEntity, name: String, date: Long, startTime: Long?, endTime: Long?) =
        sessionDao.update(session.copy(name = name, date = date, startTime = startTime, endTime = endTime))

    suspend fun updateSessionBadge(session: SessionEntity, imageData: ByteArray?) =
        sessionDao.update(session.copy(customBadgeImageData = imageData))

    suspend fun endSession(session: SessionEntity) = sessionDao.update(session.copy(status = SessionStatus.ENDED))

    suspend fun getSession(sessionId: UUID): SessionEntity? = sessionDao.getById(sessionId)

    suspend fun deleteSession(session: SessionEntity) = sessionDao.delete(session)

    suspend fun deleteSessions(sessions: List<SessionEntity>) = sessions.forEach { sessionDao.delete(it) }

    // ---- Players ------------------------------------------------------

    fun observeAllPlayers(): Flow<List<PlayerEntity>> = playerDao.observeAll()
    fun observePlayer(playerId: UUID): Flow<PlayerEntity?> = playerDao.observeById(playerId)
    fun observeSessionPlayers(sessionId: UUID): Flow<List<SessionPlayerEntity>> = sessionPlayerDao.observeForSession(sessionId)
    fun observeCareerHistory(playerId: UUID): Flow<List<SessionPlayerEntity>> = sessionPlayerDao.observeForPlayer(playerId)
    fun observeParticipationsForPlayer(playerId: UUID): Flow<List<MatchParticipantEntity>> = participantDao.observeForPlayer(playerId)
    suspend fun getMatch(matchId: UUID): MatchEntity? = matchDao.getById(matchId)
    suspend fun getPlayer(playerId: UUID): PlayerEntity? = playerDao.getById(playerId)

    /** Adds a player to the permanent cross-session roster without registering them to any session. */
    suspend fun addPlayerToRoster(name: String): PlayerEntity {
        val player = PlayerEntity(id = UUID.randomUUID(), name = name, createdAt = System.currentTimeMillis())
        playerDao.insert(player)
        return player
    }

    suspend fun addNewPlayer(
        name: String,
        sessionId: UUID,
        state: SessionPlayerState = SessionPlayerState.REGISTERED
    ): SessionPlayerEntity {
        val player = PlayerEntity(id = UUID.randomUUID(), name = name, createdAt = System.currentTimeMillis())
        playerDao.insert(player)
        return registerExistingPlayer(player.id, sessionId, state)
    }

    suspend fun addNewPlayerAsAvailable(name: String, sessionId: UUID) =
        addNewPlayer(name, sessionId, SessionPlayerState.AVAILABLE)

    suspend fun registerExistingPlayer(
        playerId: UUID,
        sessionId: UUID,
        state: SessionPlayerState = SessionPlayerState.REGISTERED
    ): SessionPlayerEntity {
        sessionPlayerDao.getForSessionAndPlayer(sessionId, playerId)?.let { return it }
        val sessionPlayer = SessionPlayerEntity(
            id = UUID.randomUUID(),
            sessionId = sessionId,
            playerId = playerId,
            state = state,
            lastMatchEndedAt = null
        )
        sessionPlayerDao.insert(sessionPlayer)
        return sessionPlayer
    }

    suspend fun registerExistingPlayerAsAvailable(playerId: UUID, sessionId: UUID) =
        registerExistingPlayer(playerId, sessionId, SessionPlayerState.AVAILABLE)

    suspend fun unregisterPlayer(sessionPlayer: SessionPlayerEntity) = sessionPlayerDao.delete(sessionPlayer)

    /** Player ids that have a live or completed match in the session — they've played, so they can't be removed. */
    fun observeLockedPlayerIds(sessionId: UUID): Flow<Set<UUID>> =
        matchDao.observeForSession(sessionId).flatMapLatest { matches ->
            val played = matches.filter { it.status == MatchStatus.LIVE || it.status == MatchStatus.COMPLETED }
            if (played.isEmpty()) flowOf(emptySet())
            else combine(played.map { participantDao.observeForMatch(it.id) }) { lists ->
                lists.flatMap { l -> l.map { it.playerId } }.toSet()
            }
        }

    /** Draft matches the player is currently slotted into — removing them empties these. */
    suspend fun draftMatchesWithPlayer(sessionId: UUID, playerId: UUID): List<MatchEntity> =
        matchDao.getForSession(sessionId).filter { m ->
            m.status == MatchStatus.DRAFT && participantDao.getForMatch(m.id).any { it.playerId == playerId }
        }

    /**
     * Removes a player from the session if they haven't played (no live/completed match, no
     * recorded matches). Any draft matches they were in lose all participants (their partners
     * go back to ready), so the host re-generates them. Returns false if the player is locked.
     */
    suspend fun removeFromSession(sessionPlayer: SessionPlayerEntity): Boolean {
        if (sessionPlayer.matchesPlayed > 0) return false
        val sessionId = sessionPlayer.sessionId
        val matches = matchDao.getForSession(sessionId)
        val inPlayedMatch = matches.any { m ->
            (m.status == MatchStatus.LIVE || m.status == MatchStatus.COMPLETED) &&
                participantDao.getForMatch(m.id).any { it.playerId == sessionPlayer.playerId }
        }
        if (inPlayedMatch) return false
        db.withTransaction {
            for (m in draftMatchesWithPlayer(sessionId, sessionPlayer.playerId)) {
                participantDao.deleteForMatch(m.id)
            }
            sessionPlayerDao.delete(sessionPlayer)
        }
        return true
    }

    /**
     * Auto-ends an ACTIVE session once its end time has passed (no end time set: 12h after it was
     * created). A match still live is given [LIVE_GRACE_MS] to finish; after that it is assumed
     * forgotten and abandoned, so a host who closed the app without ending the mabar finds a clean slate.
     */
    suspend fun endSessionIfDue(now: Long = System.currentTimeMillis()) {
        val session = sessionDao.getActive() ?: return
        val end = session.endTime ?: (session.createdAt + NO_END_TIME_MS)
        if (now < end) return
        val live = matchDao.getForSession(session.id).filter { it.status == MatchStatus.LIVE }
        if (live.isNotEmpty()) {
            if (now < end + LIVE_GRACE_MS) return
            live.forEach { abandonMatch(it) }
        }
        sessionDao.update(session.copy(status = SessionStatus.ENDED))
    }

    /** Returns false without deleting if the player is currently in a live match. */
    suspend fun deletePlayer(player: PlayerEntity): Boolean {
        if (sessionPlayerDao.playingCountForPlayer(player.id) > 0) return false
        playerDao.delete(player)
        return true
    }

    suspend fun renamePlayer(player: PlayerEntity, newName: String) = playerDao.update(player.copy(name = newName))

    /** Toggles a SessionPlayer between registered and available. */
    suspend fun setAvailable(sessionPlayer: SessionPlayerEntity, available: Boolean) {
        val newState = if (available) SessionPlayerState.AVAILABLE else SessionPlayerState.REGISTERED
        sessionPlayerDao.update(sessionPlayer.copy(state = newState))
    }

    suspend fun setPlayerReady(sessionId: UUID, playerId: UUID, ready: Boolean) {
        val sp = sessionPlayerDao.getForSessionAndPlayer(sessionId, playerId) ?: return
        if (sp.state == SessionPlayerState.PLAYING) return
        setAvailable(sp, ready)
    }

    suspend fun eligiblePlayers(sessionId: UUID): List<EligiblePlayer> {
        val available = sessionPlayerDao.getForSession(sessionId).filter { it.state != SessionPlayerState.REGISTERED }
        return available.mapNotNull { sp ->
            val player = playerDao.getById(sp.playerId) ?: return@mapNotNull null
            EligiblePlayer(PlayerRef(player.id, player.name), sp.matchesPlayed, sp.lastMatchEndedAt)
        }
    }

    // ---- Match generation ----------------------------------------------

    suspend fun pairingHistory(sessionId: UUID): PairingHistory {
        val matches = matchDao.getLiveOrCompletedForSession(sessionId)
        val partnerPairs = mutableSetOf<Set<UUID>>()
        val opponentPairs = mutableSetOf<Set<UUID>>()
        for (match in matches) {
            val participants = participantDao.getForMatch(match.id)
            val sideA = participants.filter { it.side == Side.A }
            val sideB = participants.filter { it.side == Side.B }
            if (sideA.size == 2) partnerPairs += setOf(sideA[0].playerId, sideA[1].playerId)
            if (sideB.size == 2) partnerPairs += setOf(sideB[0].playerId, sideB[1].playerId)
            for (a in sideA) for (b in sideB) opponentPairs += setOf(a.playerId, b.playerId)
        }
        return PairingHistory(partnerPairs, opponentPairs)
    }

    private val nextDraftMutex = Mutex()

    /**
     * Keeps an ACTIVE mabar from ever sitting without a next match: if it has no draft or live
     * match, creates an empty draft (no players selected) that copies the last finished
     * match's settings. Idempotent and serialized, so callers (Home, Match Complete) can call
     * it freely without risking two drafts.
     */
    suspend fun ensureNextDraftMatch(sessionId: UUID, fallbackDeuceMode: DeuceMode): MatchEntity? =
        nextDraftMutex.withLock {
            val session = sessionDao.getById(sessionId) ?: return@withLock null
            if (session.status != SessionStatus.ACTIVE) return@withLock null
            val matches = matchDao.getForSession(sessionId)
            if (matches.isEmpty()) return@withLock null // brand-new mabar: its first draft is still being created
            if (matches.any { it.status == MatchStatus.DRAFT || it.status == MatchStatus.LIVE }) return@withLock null
            val last = matches.filter { it.status == MatchStatus.COMPLETED }.maxByOrNull { it.finishedAt ?: 0L }
            createDraftMatch(
                sessionId,
                last?.type ?: session.preferredMatchType,
                last?.firstToGames ?: session.preferredFirstToGames,
                last?.deuceMode ?: fallbackDeuceMode
            )
        }

    suspend fun createDraftMatch(
        sessionId: UUID,
        type: MatchType,
        firstToGames: Int,
        deuceMode: DeuceMode
    ): MatchEntity {
        val match = MatchEntity(
            id = UUID.randomUUID(),
            sessionId = sessionId,
            type = type,
            status = MatchStatus.DRAFT,
            startedAt = null,
            finishedAt = null,
            deuceAdvantageEnabled = deuceMode == DeuceMode.ADVANTAGE,
            oneInOneOut = deuceMode == DeuceMode.ONE_IN_OUT,
            firstToGames = firstToGames,
            startingServerPlayerId = null,
            winnerSide = null,
            finalScoreA = null,
            finalScoreB = null,
            manualServerOverridePlayerId = null,
            manualServerOverrideGameIndex = null
        )
        matchDao.insert(match)
        return match
    }

    /**
     * Replaces the generated draft matches with [DRAFT_ROUNDS] fair rounds among the Ready players,
     * keeping the first draft's settings. Custom drafts stay at the front of the queue; live and
     * completed matches are never touched. Returns false
     * (changing nothing) if too few players are Ready.
     */
    suspend fun generateRounds(sessionId: UUID, fallbackDeuceMode: DeuceMode): Boolean {
        val session = sessionDao.getById(sessionId) ?: return false
        val drafts = matchDao.getForSession(sessionId).filter { it.status == MatchStatus.DRAFT }
        // An empty custom draft is an abandoned one, so it goes too.
        val (kept, replaced) = drafts.partition { it.isCustom && participantDao.getForMatch(it.id).isNotEmpty() }
        val generated = drafts.firstOrNull { !it.isCustom }
        val template = generated ?: drafts.firstOrNull()
        val type = generated?.type ?: session.preferredMatchType
        // Whoever is on court right now already counts as having played one more.
        val onCourt = matchDao.getForSession(sessionId).filter { it.status == MatchStatus.LIVE }
            .flatMap { participantDao.getForMatch(it.id) }.map { it.playerId }.toSet()
        val eligible = eligiblePlayers(sessionId).map { if (it.player.id in onCourt) it.copy(matchesPlayed = it.matchesPlayed + 1) else it }
        val plan = MatchGenerator.plan(type, eligible, pairingHistory(sessionId), DRAFT_ROUNDS)
        if (plan.isEmpty()) return false
        db.withTransaction {
            replaced.forEach { matchDao.delete(it) } // participants cascade
            kept.forEachIndexed { i, m -> matchDao.update(m.copy(displayOrder = DRAFT_ROUNDS + kept.size - i)) }
            plan.forEachIndexed { i, proposal ->
                val m = createDraftMatch(
                    sessionId, type, template?.firstToGames ?: session.preferredFirstToGames,
                    template?.deuceMode ?: fallbackDeuceMode
                )
                matchDao.update(m.copy(displayOrder = DRAFT_ROUNDS - i))
                applyParticipants(m.id, proposal.sideA, proposal.sideB)
            }
        }
        return true
    }

    /** Adds an empty draft (host fills the 2 or 4 players and sides) at the front of the queue. */
    suspend fun addCustomDraft(sessionId: UUID, type: MatchType, fallbackDeuceMode: DeuceMode): MatchEntity {
        val session = sessionDao.getById(sessionId)!!
        val drafts = matchDao.getForSession(sessionId).filter { it.status == MatchStatus.DRAFT }
        // A fresh mabar's untouched empty draft becomes the custom match instead of leaving a stray one.
        drafts.firstOrNull { participantDao.getForMatch(it.id).isEmpty() }?.let {
            return it.copy(type = type, isCustom = true).also { m -> matchDao.update(m) }
        }
        val template = drafts.firstOrNull()
        val m = createDraftMatch(
            sessionId, type, template?.firstToGames ?: session.preferredFirstToGames,
            template?.deuceMode ?: fallbackDeuceMode
        )
        // Highest displayOrder sorts first, so a custom match jumps to the front: it becomes "next".
        val placed = m.copy(displayOrder = (drafts.maxOfOrNull { it.displayOrder } ?: 0) + 1, isCustom = true)
        matchDao.update(placed)
        return placed
    }

    suspend fun deleteDraft(match: MatchEntity) {
        if (match.status == MatchStatus.DRAFT) matchDao.delete(match)
    }

    /** Manual edit of a draft's matchup. */
    suspend fun updateParticipants(match: MatchEntity, sideA: List<UUID>, sideB: List<UUID>) {
        // Delete+insert in one transaction so observers (e.g. live scoring's participant flow)
        // never see a transient state with a side short a player between the two writes.
        db.withTransaction {
            participantDao.deleteForMatch(match.id)
            val entities = sideA.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.A, i) } +
                sideB.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.B, i) }
            participantDao.insertAll(entities)
        }
    }

    /**
     * Gets-or-creates the SessionPlayer row for a roster player in a session, setting its state.
     * Needed because a player can be picked for a match without ever having been explicitly
     * registered/made-available in that session first (e.g. a brand new session's roster is empty).
     */
    private suspend fun ensureRegistered(sessionId: UUID, playerId: UUID, state: SessionPlayerState): SessionPlayerEntity {
        val existing = sessionPlayerDao.getForSessionAndPlayer(sessionId, playerId)
        if (existing != null) {
            if (existing.state != state) sessionPlayerDao.update(existing.copy(state = state))
            return existing
        }
        val sp = SessionPlayerEntity(id = UUID.randomUUID(), sessionId = sessionId, playerId = playerId, state = state, lastMatchEndedAt = null)
        sessionPlayerDao.insert(sp)
        return sp
    }

    private suspend fun applyParticipants(matchId: UUID, sideA: List<PlayerRef>, sideB: List<PlayerRef>) {
        participantDao.deleteForMatch(matchId)
        val entities = sideA.mapIndexed { i, p -> MatchParticipantEntity(UUID.randomUUID(), matchId, p.id, Side.A, i) } +
            sideB.mapIndexed { i, p -> MatchParticipantEntity(UUID.randomUUID(), matchId, p.id, Side.B, i) }
        participantDao.insertAll(entities)
    }

    private suspend fun markPlaying(sessionId: UUID, players: List<PlayerRef>) {
        for (p in players) {
            sessionPlayerDao.getForSessionAndPlayer(sessionId, p.id)?.let {
                sessionPlayerDao.update(it.copy(state = SessionPlayerState.PLAYING))
            }
        }
    }

    private suspend fun releaseToAvailable(sessionId: UUID, playerIds: List<UUID>) {
        for (id in playerIds) {
            sessionPlayerDao.getForSessionAndPlayer(sessionId, id)?.let {
                sessionPlayerDao.update(it.copy(state = SessionPlayerState.AVAILABLE))
            }
        }
    }

    // ---- Match lifecycle -------------------------------------------------

    suspend fun startMatch(match: MatchEntity) {
        // If Match Settings never explicitly picked a server, default to the first Side A
        // participant — mirrors iOS's SessionService.startMatch. Without this the announcer
        // (and the "Serving" pill) have no side to call the score from.
        val startingServerPlayerId = match.startingServerPlayerId
            ?: participantDao.getForMatch(match.id).filter { it.side == Side.A }.minByOrNull { it.teamOrder }?.playerId
        // Drafts don't reserve anyone (a player can sit in several); PLAYING starts here.
        markPlaying(match.sessionId, participantDao.getForMatch(match.id).map { PlayerRef(it.playerId, "") })
        matchDao.update(
            match.copy(
                status = MatchStatus.LIVE,
                startedAt = System.currentTimeMillis(),
                startingServerPlayerId = startingServerPlayerId
            )
        )
    }

    suspend fun updateMatchSettings(match: MatchEntity, deuceMode: DeuceMode, startingServerPlayerId: UUID?) =
        matchDao.update(match.withDeuceMode(deuceMode).copy(startingServerPlayerId = startingServerPlayerId))

    suspend fun recordPoint(matchId: UUID, side: Side) {
        val next = (scoreEventDao.maxSequence(matchId) ?: -1) + 1
        scoreEventDao.insert(
            com.matchpoint.app.data.ScoreEventEntity(
                id = UUID.randomUUID(),
                matchId = matchId,
                sequence = next,
                awardedSide = side,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun undoLastPoint(matchId: UUID) = scoreEventDao.deleteHighestSequence(matchId)

    /** Manual server override, scoped to the current game index only. */
    suspend fun setServer(match: MatchEntity, playerId: UUID, currentGameIndex: Int) =
        matchDao.update(match.copy(manualServerOverridePlayerId = playerId, manualServerOverrideGameIndex = currentGameIndex))

    /** The only way live score is ever read — always recomputed from the event log, never cached. */
    suspend fun currentState(match: MatchEntity): MatchState {
        val participants = participantDao.getForMatch(match.id)
        val sideA = participants.filter { it.side == Side.A }.sortedBy { it.teamOrder }
        val sideB = participants.filter { it.side == Side.B }.sortedBy { it.teamOrder }

        val config = MatchConfig(
            type = match.type,
            sideAPlayers = sideA.map { toPlayerRef(it.playerId) },
            sideBPlayers = sideB.map { toPlayerRef(it.playerId) },
            firstToGames = match.firstToGames,
            deuceMode = match.deuceMode,
            startingServerPlayerId = match.startingServerPlayerId,
            manualServerOverridePlayerId = match.manualServerOverridePlayerId,
            manualServerOverrideGameIndex = match.manualServerOverrideGameIndex
        )
        val events = scoreEventDao.getForMatch(match.id).map { it.awardedSide }
        return TennisScoringEngine.state(events, config)
    }

    /** Live games score, reactive to every point tapped — used by the Home mabar card. */
    fun observeGamesScore(match: MatchEntity): Flow<Pair<Int, Int>> =
        combine(participantDao.observeForMatch(match.id), scoreEventDao.observeForMatch(match.id)) { participants, events ->
            val sideA = participants.filter { it.side == Side.A }.sortedBy { it.teamOrder }
            val sideB = participants.filter { it.side == Side.B }.sortedBy { it.teamOrder }
            val config = MatchConfig(
                type = match.type,
                sideAPlayers = sideA.map { PlayerRef(it.playerId, "") },
                sideBPlayers = sideB.map { PlayerRef(it.playerId, "") },
                firstToGames = match.firstToGames,
                deuceMode = match.deuceMode,
                startingServerPlayerId = match.startingServerPlayerId,
                manualServerOverridePlayerId = match.manualServerOverridePlayerId,
                manualServerOverrideGameIndex = match.manualServerOverrideGameIndex
            )
            val state = TennisScoringEngine.state(events.map { it.awardedSide }, config)
            state.gamesA to state.gamesB
        }

    private suspend fun toPlayerRef(playerId: UUID): PlayerRef {
        val player = playerDao.getById(playerId)
        return PlayerRef(playerId, player?.name ?: "")
    }

    suspend fun isFinishable(match: MatchEntity): Boolean = currentState(match).outcome is MatchOutcome.Completed

    /**
     * Completes the match: snapshots the final score, deletes the point-by-point
     * log (only draft/live matches keep one), folds the result into every
     * participant's running stats, and releases them back to available.
     */
    suspend fun finishMatch(match: MatchEntity): Boolean {
        val state = currentState(match)
        val outcome = state.outcome as? MatchOutcome.Completed ?: return false
        val finishedAt = System.currentTimeMillis()

        matchDao.update(
            match.copy(
                status = MatchStatus.COMPLETED,
                finalScoreA = state.finalScoreA,
                finalScoreB = state.finalScoreB,
                winnerSide = outcome.winner,
                finishedAt = finishedAt,
                displayOrder = 0 // queue position only matters for drafts; history sorts by finishedAt
            )
        )
        scoreEventDao.deleteAllForMatch(match.id)
        adjustStats(match.id, state.finalScoreA, state.finalScoreB, outcome.winner, sign = 1, endedAt = finishedAt)

        val participants = participantDao.getForMatch(match.id)
        releaseToAvailable(match.sessionId, participants.map { it.playerId })
        return true
    }

    /**
     * Ends a draft or live match with a final games score typed by the host (e.g. court time ran
     * out). Equal scores are a draw: counts as played with games, but no win or loss. 0-0 is rejected.
     */
    suspend fun finishWithScore(match: MatchEntity, scoreA: Int, scoreB: Int): Boolean {
        val current = matchDao.getById(match.id) ?: return false
        if (current.status != MatchStatus.DRAFT && current.status != MatchStatus.LIVE) return false
        if (scoreA < 0 || scoreB < 0 || (scoreA == 0 && scoreB == 0)) return false
        val participants = participantDao.getForMatch(current.id)
        if (participants.size != current.type.requiredPlayerCount) return false

        val winner = winnerFor(scoreA, scoreB)
        val finishedAt = System.currentTimeMillis()
        db.withTransaction {
            matchDao.update(
                current.copy(
                    status = MatchStatus.COMPLETED,
                    finalScoreA = scoreA,
                    finalScoreB = scoreB,
                    winnerSide = winner,
                    finishedAt = finishedAt,
                    displayOrder = 0
                )
            )
            scoreEventDao.deleteAllForMatch(current.id)
            adjustStats(current.id, scoreA, scoreB, winner, sign = 1, endedAt = finishedAt)
            // Only a live match held its players as PLAYING; a draft leaves Ready status alone.
            if (current.status == MatchStatus.LIVE) releaseToAvailable(current.sessionId, participants.map { it.playerId })
        }
        return true
    }

    private fun winnerFor(scoreA: Int, scoreB: Int): Side? = when {
        scoreA > scoreB -> Side.A
        scoreB > scoreA -> Side.B
        else -> null
    }

    /** sign = +1 to apply a result, -1 to subtract it (used when editing an already-completed match). */
    private suspend fun adjustStats(matchId: UUID, scoreA: Int, scoreB: Int, winner: Side?, sign: Int, endedAt: Long?) {
        val match = matchDao.getById(matchId) ?: return
        val participants = participantDao.getForMatch(matchId)
        for (p in participants) {
            val sp = sessionPlayerDao.getForSessionAndPlayer(match.sessionId, p.playerId) ?: continue
            val won = p.side == winner
            val lost = winner != null && !won // a draw (null winner) is neither
            val gamesWonDelta = if (p.side == Side.A) scoreA else scoreB
            val gamesLostDelta = if (p.side == Side.A) scoreB else scoreA
            sessionPlayerDao.update(
                sp.copy(
                    matchesPlayed = sp.matchesPlayed + sign,
                    wins = sp.wins + if (won) sign else 0,
                    losses = sp.losses + if (lost) sign else 0,
                    points = sp.points + if (won) sign * 3 else 0,
                    gamesWon = sp.gamesWon + sign * gamesWonDelta,
                    gamesLost = sp.gamesLost + sign * gamesLostDelta,
                    lastMatchEndedAt = if (sign > 0) endedAt else sp.lastMatchEndedAt
                )
            )
        }
    }

    /** Manual after-the-fact match entry (no live scoring), still folded into stats. */
    suspend fun recordCompletedMatch(
        sessionId: UUID,
        type: MatchType,
        sideAPlayerIds: List<UUID>,
        sideBPlayerIds: List<UUID>,
        scoreA: Int,
        scoreB: Int,
        deuceMode: DeuceMode,
        firstToGames: Int
    ): MatchEntity {
        val winner = winnerFor(scoreA, scoreB)
        val finishedAt = System.currentTimeMillis()
        val match = MatchEntity(
            id = UUID.randomUUID(),
            sessionId = sessionId,
            type = type,
            status = MatchStatus.COMPLETED,
            startedAt = null,
            finishedAt = finishedAt,
            deuceAdvantageEnabled = deuceMode == DeuceMode.ADVANTAGE,
            oneInOneOut = deuceMode == DeuceMode.ONE_IN_OUT,
            firstToGames = firstToGames,
            startingServerPlayerId = null,
            winnerSide = winner,
            finalScoreA = scoreA,
            finalScoreB = scoreB,
            manualServerOverridePlayerId = null,
            manualServerOverrideGameIndex = null
        )
        matchDao.insert(match)
        val entities = sideAPlayerIds.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.A, i) } +
            sideBPlayerIds.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.B, i) }
        participantDao.insertAll(entities)
        for (id in sideAPlayerIds + sideBPlayerIds) {
            ensureRegistered(sessionId, id, SessionPlayerState.AVAILABLE)
        }
        adjustStats(match.id, scoreA, scoreB, winner, sign = 1, endedAt = finishedAt)
        return match
    }

    /**
     * Edits an already-completed match's score and (optionally) its players: subtracts the old
     * result from the old participants' stats, swaps in the new roster if given, then re-applies.
     */
    suspend fun updateCompletedMatch(
        match: MatchEntity,
        newScoreA: Int,
        newScoreB: Int,
        newSideA: List<UUID>? = null,
        newSideB: List<UUID>? = null
    ) {
        if (match.status != MatchStatus.COMPLETED) return
        adjustStats(match.id, match.finalScoreA ?: 0, match.finalScoreB ?: 0, match.winnerSide, sign = -1, endedAt = null)

        if (newSideA != null && newSideB != null) {
            participantDao.deleteForMatch(match.id)
            val entities = newSideA.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.A, i) } +
                newSideB.mapIndexed { i, id -> MatchParticipantEntity(UUID.randomUUID(), match.id, id, Side.B, i) }
            participantDao.insertAll(entities)
            for (id in newSideA + newSideB) {
                ensureRegistered(match.sessionId, id, SessionPlayerState.AVAILABLE)
            }
        }

        val newWinner = winnerFor(newScoreA, newScoreB)
        val updated = match.copy(finalScoreA = newScoreA, finalScoreB = newScoreB, winnerSide = newWinner)
        matchDao.update(updated)
        adjustStats(match.id, newScoreA, newScoreB, newWinner, sign = 1, endedAt = match.finishedAt)
    }

    /** [orderedIds] is the wanted history order (M1 first): the matches trade their time slots. */
    suspend fun reorderCompletedMatches(orderedIds: List<UUID>) = db.withTransaction {
        val matches = orderedIds.mapNotNull { matchDao.getById(it) }
        val slots = matches.sortedBy { it.playedAt }
        matches.zip(slots).forEach { (m, slot) ->
            matchDao.update(m.copy(startedAt = slot.startedAt, finishedAt = slot.finishedAt))
        }
    }

    suspend fun abandonMatch(match: MatchEntity) {
        matchDao.update(match.copy(status = MatchStatus.ABANDONED))
        val participants = participantDao.getForMatch(match.id)
        releaseToAvailable(match.sessionId, participants.map { it.playerId })
        scoreEventDao.deleteAllForMatch(match.id)
    }

    /**
     * Abandoning from live scoring retires the match for good (no score, no stats), so the next
     * draft in the queue moves up into the live slot. If the queue is empty, Home's
     * ensureNextDraftMatch supplies a fresh empty draft.
     */
    suspend fun abandonLiveMatch(match: MatchEntity) {
        if (match.status != MatchStatus.LIVE) return
        abandonMatch(match)
    }

    fun observeMatches(sessionId: UUID): Flow<List<MatchEntity>> = matchDao.observeForSession(sessionId)
    fun observeMatch(matchId: UUID): Flow<MatchEntity?> = matchDao.observeById(matchId)
    fun observeParticipants(matchId: UUID): Flow<List<MatchParticipantEntity>> = participantDao.observeForMatch(matchId)
    fun observeScoreEvents(matchId: UUID) = scoreEventDao.observeForMatch(matchId)

    private fun dayTruncated(millis: Long): Long {
        val dayMs = 24L * 60 * 60 * 1000
        return (millis / dayMs) * dayMs
    }
}

/** rankedByStanding: players with matchesPlayed > 0, sorted by points desc, winRate desc, gameDifference desc, name asc. */
fun List<SessionPlayerEntity>.rankedByStanding(nameFor: (UUID) -> String): List<SessionPlayerEntity> =
    filter { it.matchesPlayed > 0 }
        .sortedWith(
            compareByDescending<SessionPlayerEntity> { it.points }
                .thenByDescending { it.winRate }
                .thenByDescending { it.gameDifference }
                .thenBy { nameFor(it.playerId) }
        )

val SessionPlayerEntity.winRate: Double
    get() = if (wins + losses == 0) 0.0 else wins.toDouble() / (wins + losses)

val SessionPlayerEntity.gameDifference: Int
    get() = gamesWon - gamesLost

/** careerTotals: sum of stats across every SessionPlayer row a Player has ever had. */
fun List<SessionPlayerEntity>.careerTotals(): SessionPlayerEntity? {
    if (isEmpty()) return null
    val totalMatches = sumOf { it.matchesPlayed }
    if (totalMatches == 0) return null
    return SessionPlayerEntity(
        id = UUID.randomUUID(),
        sessionId = first().sessionId,
        playerId = first().playerId,
        state = SessionPlayerState.REGISTERED,
        matchesPlayed = totalMatches,
        wins = sumOf { it.wins },
        losses = sumOf { it.losses },
        points = sumOf { it.points },
        gamesWon = sumOf { it.gamesWon },
        gamesLost = sumOf { it.gamesLost },
        lastMatchEndedAt = mapNotNull { it.lastMatchEndedAt }.maxOrNull()
    )
}
