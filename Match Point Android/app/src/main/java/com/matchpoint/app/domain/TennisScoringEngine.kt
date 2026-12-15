package com.matchpoint.app.domain

import java.util.UUID

/**
 * Pure scoring engine. `state()` is the single source of truth: it takes the
 * entire ordered point-winner log plus config and re-derives the full match
 * state on every call — callers must never cache/store this, always recompute
 * from the event log so nothing can drift out of sync.
 */
object TennisScoringEngine {

    fun state(replaying: List<Side>, config: MatchConfig): MatchState {
        val serverOrder = serverOrder(config)

        var gamesA = 0
        var gamesB = 0
        var pointsA = 0
        var pointsB = 0
        var outcome: MatchOutcome = MatchOutcome.InProgress

        for (side in replaying) {
            if (outcome != MatchOutcome.InProgress) break

            if (side == Side.A) pointsA++ else pointsB++

            val gameWinner = gameWinner(pointsA, pointsB, config.deuceMode)
            if (gameWinner != null) {
                if (gameWinner == Side.A) gamesA++ else gamesB++
                pointsA = 0
                pointsB = 0

                outcome = when {
                    gamesA >= config.firstToGames -> MatchOutcome.Completed(Side.A)
                    gamesB >= config.firstToGames -> MatchOutcome.Completed(Side.B)
                    else -> MatchOutcome.InProgress
                }
            }
        }

        val gamesCompleted = gamesA + gamesB
        val currentServer = currentServer(serverOrder, gamesCompleted, config)
        val serverSide = when (currentServer) {
            null -> null
            in config.sideAPlayers.map { it.id } -> Side.A
            in config.sideBPlayers.map { it.id } -> Side.B
            else -> null
        }

        return MatchState(
            gamesA = gamesA,
            gamesB = gamesB,
            pointsA = pointsA,
            pointsB = pointsB,
            currentServerPlayerId = currentServer,
            gameDisplay = gameDisplay(pointsA, pointsB, config.deuceMode, serverSide),
            outcome = outcome
        )
    }

    /** Whether awarding the next point to a given score would win the game — used by
     * AudioEventMapper to detect "match point" without replaying the whole event log. */
    fun pointOutcome(pointsA: Int, pointsB: Int, mode: DeuceMode): Side? = gameWinner(pointsA, pointsB, mode)

    private fun gameWinner(pointsA: Int, pointsB: Int, mode: DeuceMode): Side? = when (mode) {
        DeuceMode.ADVANTAGE -> when {
            pointsA >= 4 && pointsA - pointsB >= 2 -> Side.A
            pointsB >= 4 && pointsB - pointsA >= 2 -> Side.B
            else -> null
        }
        DeuceMode.SUDDEN_DEATH -> when {
            pointsA >= 4 -> Side.A
            pointsB >= 4 -> Side.B
            else -> null
        }
        // From 40-40 the first scorer needs one more point in a row (5-3 / 5-4 ends it); if the
        // other side answers it's 4-4 and the next point decides — so only 5 points can win from deuce.
        DeuceMode.ONE_IN_OUT -> when {
            pointsA >= 4 && (pointsB <= 2 || pointsA >= 5) -> Side.A
            pointsB >= 4 && (pointsA <= 2 || pointsB >= 5) -> Side.B
            else -> null
        }
    }

    fun gameDisplay(pointsA: Int, pointsB: Int, mode: DeuceMode, serverSide: Side? = null): GameDisplay {
        if (pointsA < 3 || pointsB < 3) {
            return GameDisplay(
                pointsA = pointDisplayFor(pointsA),
                pointsB = pointDisplayFor(pointsB),
                isDeuce = false,
                advantageSide = null
            )
        }

        // Both sides have reached 3+ points ("deuce territory").
        val fortyAll = { isDeuce: Boolean, note: DeuceNote? ->
            GameDisplay(PointDisplay.FORTY, PointDisplay.FORTY, isDeuce = isDeuce, advantageSide = null, note = note)
        }
        when (mode) {
            DeuceMode.SUDDEN_DEATH -> return fortyAll(false, DeuceNote.SUDDEN_DEATH)
            DeuceMode.ONE_IN_OUT -> return when {
                pointsA == 3 && pointsB == 3 -> fortyAll(true, null)
                pointsA == pointsB -> fortyAll(false, DeuceNote.SUDDEN_DEATH)
                else -> {
                    val leader = if (pointsA > pointsB) Side.A else Side.B
                    fortyAll(false, serverSide?.let { if (it == leader) DeuceNote.ONE_IN else DeuceNote.ONE_OUT })
                }
            }
            DeuceMode.ADVANTAGE -> Unit
        }

        return when {
            pointsA == pointsB -> fortyAll(true, null)
            pointsA > pointsB -> GameDisplay(
                pointsA = PointDisplay.ADVANTAGE,
                pointsB = PointDisplay.FORTY,
                isDeuce = false,
                advantageSide = Side.A
            )
            else -> GameDisplay(
                pointsA = PointDisplay.FORTY,
                pointsB = PointDisplay.ADVANTAGE,
                isDeuce = false,
                advantageSide = Side.B
            )
        }
    }

    private fun pointDisplayFor(points: Int): PointDisplay = when (points) {
        0 -> PointDisplay.LOVE
        1 -> PointDisplay.FIFTEEN
        2 -> PointDisplay.THIRTY
        else -> PointDisplay.FORTY
    }

    /** Fixed cyclic serving order, computed once from the starting server + side compositions. */
    private fun serverOrder(config: MatchConfig): List<UUID> {
        val starter = config.startingServerPlayerId ?: return emptyList()
        val starterOnSideA = config.sideAPlayers.any { it.id == starter }
        val starterSide = if (starterOnSideA) config.sideAPlayers else config.sideBPlayers
        val otherSide = if (starterOnSideA) config.sideBPlayers else config.sideAPlayers

        // Defensive against malformed configs (e.g. a side momentarily short a player during an
        // edit) — state() is on the hot reactive path for every score/participant change, so it
        // must never throw; better to degrade the serve order than crash the whole app.
        return when (config.type) {
            MatchType.SINGLES -> listOfNotNull(starter, otherSide.firstOrNull()?.id)
            MatchType.DOUBLES -> listOfNotNull(
                starter,
                otherSide.getOrNull(0)?.id,
                starterSide.firstOrNull { it.id != starter }?.id,
                otherSide.getOrNull(1)?.id
            )
        }
    }

    private fun currentServer(order: List<UUID>, gamesCompleted: Int, config: MatchConfig): UUID? {
        if (config.manualServerOverridePlayerId != null &&
            config.manualServerOverrideGameIndex == gamesCompleted
        ) {
            return config.manualServerOverridePlayerId
        }
        if (order.isEmpty()) return null
        return order[gamesCompleted % order.size]
    }
}
