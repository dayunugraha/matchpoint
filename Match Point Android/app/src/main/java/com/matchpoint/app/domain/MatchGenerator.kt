package com.matchpoint.app.domain

import java.util.UUID
import kotlin.random.Random

/** Pure, fair-random matchup proposer. No side effects, no DB access. */
object MatchGenerator {

    fun generate(
        type: MatchType,
        eligible: List<EligiblePlayer>,
        history: PairingHistory,
        rng: Random = Random.Default
    ): GeneratedProposal? {
        val required = type.requiredPlayerCount
        if (eligible.size < required) return null

        // 1. Priority sort: fewer matchesPlayed first; ties by lastMatchEndedAt
        //    ascending, with "never played" (null) sorting first.
        val prioritized = eligible.sortedWith(
            compareBy(
                { it.matchesPlayed },
                { it.lastMatchEndedAt ?: Long.MIN_VALUE }
            )
        )

        // 2. Widen the pool slightly beyond the strict minimum and shuffle it,
        //    so near-equal-priority candidates get randomized.
        val poolSize = minOf(eligible.size, required + 2)
        val pool = prioritized.take(poolSize).shuffled(rng)

        // 3. Take the first `required` players from the shuffled pool.
        val chosen = pool.take(required).map { it.player }

        return when (type) {
            MatchType.SINGLES -> GeneratedProposal(
                type = type,
                sideA = listOf(chosen[0]),
                sideB = listOf(chosen[1])
            )
            MatchType.DOUBLES -> bestDoublesSplit(chosen, history)
        }
    }

    /**
     * Plans [rounds] back-to-back matches among [eligible] (the Ready players).
     *
     * Fairness: whoever has played least (planned rounds included) must play, so totals never
     * differ by more than 1 and newly-ready players come first. Rotation: among the players who
     * may fill the remaining slots, the lineup and team split with the fewest repeated partners
     * (weighted heavily) and opponents are chosen, and avoiding back-to-back rounds breaks ties.
     * Empty when there are not enough players for one match.
     */
    fun plan(
        type: MatchType,
        eligible: List<EligiblePlayer>,
        history: PairingHistory,
        rounds: Int,
        rng: Random = Random.Default
    ): List<GeneratedProposal> {
        val required = type.requiredPlayerCount
        if (eligible.size < required) return emptyList()

        val played = eligible.associate { it.player.id to it.matchesPlayed }.toMutableMap()
        val partnerSeen = history.partnerPairs.associateWith { 1 }.toMutableMap()
        val opponentSeen = history.opponentPairs.associateWith { 1 }.toMutableMap()
        var previous = emptySet<UUID>()

        return (0 until rounds).map {
            // Lowest-count groups are forced in; the first group that doesn't fully fit is the free pool.
            val groups = eligible.shuffled(rng).groupBy { played.getValue(it.player.id) }.toSortedMap().values
            val fixed = mutableListOf<PlayerRef>()
            var pool = emptyList<PlayerRef>()
            for (g in groups) {
                if (fixed.size + g.size <= required) fixed += g.map { p -> p.player }
                else { pool = g.map { p -> p.player }; break }
            }

            var best: GeneratedProposal? = null
            var bestScore = Int.MAX_VALUE
            for (extra in combinations(pool, required - fixed.size)) {
                val chosen = fixed + extra
                for ((sideA, sideB) in splits(type, chosen)) {
                    var score = chosen.count { c -> c.id in previous } * 2
                    for (side in listOf(sideA, sideB)) if (side.size == 2) score += 10 * (partnerSeen[setOf(side[0].id, side[1].id)] ?: 0)
                    for (x in sideA) for (y in sideB) score += 3 * (opponentSeen[setOf(x.id, y.id)] ?: 0)
                    if (score < bestScore) { bestScore = score; best = GeneratedProposal(type, sideA, sideB) }
                }
            }
            val pick = best!!
            for (side in listOf(pick.sideA, pick.sideB)) if (side.size == 2) partnerSeen.merge(setOf(side[0].id, side[1].id), 1, Int::plus)
            for (x in pick.sideA) for (y in pick.sideB) opponentSeen.merge(setOf(x.id, y.id), 1, Int::plus)
            val on = (pick.sideA + pick.sideB).map { p -> p.id }
            on.forEach { id -> played[id] = played.getValue(id) + 1 }
            previous = on.toSet()
            pick
        }
    }

    private fun splits(type: MatchType, c: List<PlayerRef>): List<Pair<List<PlayerRef>, List<PlayerRef>>> = when (type) {
        MatchType.SINGLES -> listOf(listOf(c[0]) to listOf(c[1]))
        MatchType.DOUBLES -> listOf(
            listOf(c[0], c[1]) to listOf(c[2], c[3]),
            listOf(c[0], c[2]) to listOf(c[1], c[3]),
            listOf(c[0], c[3]) to listOf(c[1], c[2])
        )
    }

    private fun <T> combinations(items: List<T>, k: Int): List<List<T>> {
        if (k == 0) return listOf(emptyList())
        if (items.size < k) return emptyList()
        return combinations(items.drop(1), k - 1).map { listOf(items.first()) + it } + combinations(items.drop(1), k)
    }

    private fun bestDoublesSplit(chosen: List<PlayerRef>, history: PairingHistory): GeneratedProposal {
        val (p0, p1, p2, p3) = chosen

        val splits = listOf(
            listOf(p0, p1) to listOf(p2, p3),
            listOf(p0, p2) to listOf(p1, p3),
            listOf(p0, p3) to listOf(p1, p2)
        )

        val best = splits.minByOrNull { (sideA, sideB) -> pairingScore(sideA, sideB, history) }!!

        return GeneratedProposal(
            type = MatchType.DOUBLES,
            sideA = best.first,
            sideB = best.second
        )
    }

    private fun pairingScore(sideA: List<PlayerRef>, sideB: List<PlayerRef>, history: PairingHistory): Int {
        var score = 0
        if (setOf(sideA[0].id, sideA[1].id) in history.partnerPairs) score++
        if (setOf(sideB[0].id, sideB[1].id) in history.partnerPairs) score++
        for (a in sideA) {
            for (b in sideB) {
                if (setOf(a.id, b.id) in history.opponentPairs) score++
            }
        }
        return score
    }
}
