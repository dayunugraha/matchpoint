package com.matchpoint.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class MatchGeneratorPlanTest {
    private fun players(n: Int, played: Map<Int, Int> = emptyMap()) =
        (0 until n).map { EligiblePlayer(PlayerRef(UUID.randomUUID(), "P$it"), played[it] ?: 0, null) }
    private val none = PairingHistory(emptySet(), emptySet())

    @Test fun `five rounds, totals never differ by more than one`() {
        for (n in 4..9) {
            val e = players(n)
            val plan = MatchGenerator.plan(MatchType.DOUBLES, e, none, 5)
            assertEquals(5, plan.size)
            val counts = plan.flatMap { it.sideA + it.sideB }.groupingBy { it.id }.eachCount()
            val all = e.map { counts[it.player.id] ?: 0 }
            assertTrue("n=$n $all", all.max() - all.min() <= 1)
            plan.forEach { assertEquals(4, (it.sideA + it.sideB).map { p -> p.id }.toSet().size) }
        }
    }

    @Test fun `newly ready player with fewer matches is picked first`() {
        val e = players(5, played = mapOf(0 to 3, 1 to 3, 2 to 3, 3 to 3))
        val first = MatchGenerator.plan(MatchType.DOUBLES, e, none, 1).single()
        assertTrue(e[4].player in first.sideA + first.sideB)
    }

    @Test fun `singles plan and too few players`() {
        assertEquals(5, MatchGenerator.plan(MatchType.SINGLES, players(2), none, 5).size)
        assertTrue(MatchGenerator.plan(MatchType.DOUBLES, players(3), none, 5).isEmpty())
    }

    @Test fun `partners rotate - no repeated partner in 5 rounds of 8 players`() {
        repeat(50) { seed ->
            val plan = MatchGenerator.plan(MatchType.DOUBLES, players(8), none, 5, kotlin.random.Random(seed))
            val pairs = plan.flatMap { listOf(setOf(it.sideA[0].id, it.sideA[1].id), setOf(it.sideB[0].id, it.sideB[1].id)) }
            assertEquals("seed $seed", pairs.size, pairs.toSet().size)
        }
    }

    @Test fun `thirty rounds stay balanced`() {
        for (n in listOf(4, 6, 7, 11, 14)) {
            val e = players(n)
            val plan = MatchGenerator.plan(MatchType.DOUBLES, e, none, 30)
            assertEquals(30, plan.size)
            val counts = plan.flatMap { it.sideA + it.sideB }.groupingBy { it.id }.eachCount()
            val all = e.map { counts[it.player.id] ?: 0 }
            assertTrue("n=$n $all", all.max() - all.min() <= 1)
        }
    }
}
