package com.matchpoint.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class TennisScoringEngineTest {

    private fun player() = PlayerRef(UUID.randomUUID(), "p")

    @Test
    fun `doubles server order does not crash when starter's side is short a player`() {
        val starter = player()
        val config = MatchConfig(
            type = MatchType.DOUBLES,
            sideAPlayers = listOf(starter), // malformed: doubles side missing its partner
            sideBPlayers = listOf(player(), player()),
            firstToGames = 6,
            deuceMode = DeuceMode.ADVANTAGE,
            startingServerPlayerId = starter.id
        )

        // Must not throw NoSuchElementException (regression: crashed live scoring/finish flow).
        val state = TennisScoringEngine.state(replaying = emptyList(), config = config)
        assertEquals(starter.id, state.currentServerPlayerId)
    }

    @Test
    fun `doubles server order does not crash when other side is short a player`() {
        val starter = player()
        val partner = player()
        val config = MatchConfig(
            type = MatchType.DOUBLES,
            sideAPlayers = listOf(starter, partner),
            sideBPlayers = listOf(player()), // malformed: only one opponent
            firstToGames = 6,
            deuceMode = DeuceMode.ADVANTAGE,
            startingServerPlayerId = starter.id
        )

        val state = TennisScoringEngine.state(replaying = emptyList(), config = config)
        assertEquals(starter.id, state.currentServerPlayerId)
    }

    @Test
    fun `well-formed doubles config cycles through all four players`() {
        val a1 = player(); val a2 = player(); val b1 = player(); val b2 = player()
        val config = MatchConfig(
            type = MatchType.DOUBLES,
            sideAPlayers = listOf(a1, a2),
            sideBPlayers = listOf(b1, b2),
            firstToGames = 6,
            deuceMode = DeuceMode.ADVANTAGE,
            startingServerPlayerId = a1.id
        )

        // Win 4 games in a row (4 points each replay burst) to advance through the server order.
        val winners = List(4 * 4) { Side.A }
        val expectedServers = listOf(a1.id, b1.id, a2.id, b2.id)
        for (game in 0 until 4) {
            val state = TennisScoringEngine.state(replaying = winners.take(game * 4), config = config)
            assertEquals(expectedServers[game], state.currentServerPlayerId)
        }
    }

    @Test
    fun `no starting server means no current server`() {
        val config = MatchConfig(
            type = MatchType.SINGLES,
            sideAPlayers = listOf(player()),
            sideBPlayers = listOf(player()),
            firstToGames = 6,
            deuceMode = DeuceMode.ADVANTAGE,
            startingServerPlayerId = null
        )

        val state = TennisScoringEngine.state(replaying = emptyList(), config = config)
        assertNull(state.currentServerPlayerId)
    }

    // ---- 40-40 modes. Side A (singles) serves game 1. "AAABBB" = A,A,A,B,B,B point winners.

    private fun play(mode: DeuceMode, points: String, firstTo: Int = 6): MatchState {
        val a = player(); val b = player()
        val config = MatchConfig(MatchType.SINGLES, listOf(a), listOf(b), firstTo, mode, startingServerPlayerId = a.id)
        return TennisScoringEngine.state(points.map { if (it == 'A') Side.A else Side.B }, config)
    }

    private fun MatchState.games() = gamesA to gamesB

    @Test
    fun `one in - server scores twice in a row wins the game`() {
        assertEquals(1 to 0, play(DeuceMode.ONE_IN_OUT, "AAABBBAA").games())
    }

    @Test
    fun `one out - receiver scores twice in a row wins the game`() {
        assertEquals(0 to 1, play(DeuceMode.ONE_IN_OUT, "AAABBBBB").games())
    }

    @Test
    fun `one in then receiver answers goes to sudden death, next point decides`() {
        val atSuddenDeath = play(DeuceMode.ONE_IN_OUT, "AAABBBAB")
        assertEquals(0 to 0, atSuddenDeath.games())
        assertEquals(DeuceNote.SUDDEN_DEATH, atSuddenDeath.gameDisplay.note)
        assertEquals(1 to 0, play(DeuceMode.ONE_IN_OUT, "AAABBBABA").games())
        assertEquals(0 to 1, play(DeuceMode.ONE_IN_OUT, "AAABBBABB").games())
    }

    @Test
    fun `one out then server answers also goes to sudden death`() {
        assertEquals(0 to 0, play(DeuceMode.ONE_IN_OUT, "AAABBBBA").games())
        assertEquals(1 to 0, play(DeuceMode.ONE_IN_OUT, "AAABBBBAA").games())
    }

    @Test
    fun `one in and one out are labelled from the server's side`() {
        assertEquals(DeuceNote.ONE_IN, play(DeuceMode.ONE_IN_OUT, "AAABBBA").gameDisplay.note)
        assertEquals(DeuceNote.ONE_OUT, play(DeuceMode.ONE_IN_OUT, "AAABBBB").gameDisplay.note)
    }

    @Test
    fun `one in out wins normally before 40-40`() {
        assertEquals(1 to 0, play(DeuceMode.ONE_IN_OUT, "AAAA").games())
        assertEquals(0 to 1, play(DeuceMode.ONE_IN_OUT, "AABBBB").games())
    }

    @Test
    fun `sudden death mode - next point at 40-40 wins`() {
        assertEquals(0 to 0, play(DeuceMode.SUDDEN_DEATH, "AAABBB").games())
        assertEquals(DeuceNote.SUDDEN_DEATH, play(DeuceMode.SUDDEN_DEATH, "AAABBB").gameDisplay.note)
        assertEquals(0 to 1, play(DeuceMode.SUDDEN_DEATH, "AAABBBB").games())
    }

    @Test
    fun `advantage mode still needs two clear points`() {
        assertEquals(0 to 0, play(DeuceMode.ADVANTAGE, "AAABBBAB").games())
        assertEquals(1 to 0, play(DeuceMode.ADVANTAGE, "AAABBBAA").games())
    }
}
