package com.matchpoint.app.domain

enum class SessionStatus { DRAFT, ACTIVE, ENDED }

enum class SessionPlayerState { REGISTERED, AVAILABLE, PLAYING, WAITING }

enum class MatchType(val requiredPlayerCount: Int) {
    SINGLES(2),
    DOUBLES(4)
}

enum class MatchStatus { DRAFT, LIVE, COMPLETED, ABANDONED }

enum class Side {
    A, B;

    val opposite: Side
        get() = if (this == A) B else A
}

enum class PointDisplay { LOVE, FIFTEEN, THIRTY, FORTY, ADVANTAGE }

/** What happens at 40-40. ADVANTAGE = win by 2; ONE_IN_OUT = see TennisScoringEngine; SUDDEN_DEATH = next point wins. */
enum class DeuceMode(val label: String, val shortLabel: String, val description: String) {
    ADVANTAGE("Deuce & Advantage", "Advantage", "Win by 2 clear points at 40-40"),
    ONE_IN_OUT("One in / One out", "One in/out", "Win 2 in a row from 40-40, otherwise sudden death"),
    SUDDEN_DEATH("Sudden death", "Sudden death", "The next point at 40-40 wins the game");

    companion object {
        fun fromFlags(advantageEnabled: Boolean, oneInOneOut: Boolean): DeuceMode =
            if (advantageEnabled) ADVANTAGE else if (oneInOneOut) ONE_IN_OUT else SUDDEN_DEATH
    }
}

/** Extra context shown during the 40-40 phase of ONE_IN_OUT / SUDDEN_DEATH games. */
enum class DeuceNote(val label: String) { ONE_IN("One in"), ONE_OUT("One out"), SUDDEN_DEATH("Sudden death") }
