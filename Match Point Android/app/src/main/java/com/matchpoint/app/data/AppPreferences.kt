package com.matchpoint.app.data

import android.content.Context
import com.matchpoint.app.domain.DeuceMode
import com.matchpoint.app.domain.MatchType
import com.matchpoint.app.ui.theme.CourtTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small key-value store for match defaults — ported from the iOS app's @AppStorage settings. */
class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("match_point_prefs", Context.MODE_PRIVATE)

    private val _defaultMatchType = MutableStateFlow(readMatchType())
    val defaultMatchType: StateFlow<MatchType> = _defaultMatchType

    private val _defaultDeuceMode = MutableStateFlow(readDeuceMode())
    val defaultDeuceMode: StateFlow<DeuceMode> = _defaultDeuceMode

    private val _announcerEnabled = MutableStateFlow(prefs.getBoolean(KEY_ANNOUNCER, true))
    val announcerEnabled: StateFlow<Boolean> = _announcerEnabled

    /** Name/email entered on the welcome screen (editable in Settings). Null when never stored. */
    private val _userName = MutableStateFlow(prefs.getString(KEY_USER_NAME, null)?.takeIf { it.isNotBlank() })
    val userName: StateFlow<String?> = _userName
    private val _userEmail = MutableStateFlow(prefs.getString(KEY_USER_EMAIL, null)?.takeIf { it.isNotBlank() })
    val userEmail: StateFlow<String?> = _userEmail

    fun setUserProfile(name: String, email: String?) {
        val n = name.trim(); val m = email?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().putString(KEY_USER_NAME, n).putString(KEY_USER_EMAIL, m).apply()
        _userName.value = n.takeIf { it.isNotEmpty() }
        _userEmail.value = m
    }

    /** versionCode of the update whose Home banner was closed / whose Settings card was seen. */
    private val _dismissedUpdate = MutableStateFlow(prefs.getInt(KEY_UPDATE_DISMISSED, 0))
    val dismissedUpdate: StateFlow<Int> = _dismissedUpdate
    private val _seenUpdate = MutableStateFlow(prefs.getInt(KEY_UPDATE_SEEN, 0))
    val seenUpdate: StateFlow<Int> = _seenUpdate

    fun dismissUpdate(versionCode: Int) {
        prefs.edit().putInt(KEY_UPDATE_DISMISSED, versionCode).apply()
        _dismissedUpdate.value = versionCode
    }

    fun markUpdateSeen(versionCode: Int) {
        prefs.edit().putInt(KEY_UPDATE_SEEN, versionCode).apply()
        _seenUpdate.value = versionCode
    }

    /** Whether the Next match list on Home is expanded; stays as the user left it until they toggle it. */
    private val _nextMatchOpen = MutableStateFlow(prefs.getBoolean(KEY_NEXT_MATCH_OPEN, false))
    val nextMatchOpen: StateFlow<Boolean> = _nextMatchOpen

    fun setNextMatchOpen(open: Boolean) {
        prefs.edit().putBoolean(KEY_NEXT_MATCH_OPEN, open).apply()
        _nextMatchOpen.value = open
    }

    private val _courtTheme = MutableStateFlow(readCourtTheme())
    val courtTheme: StateFlow<CourtTheme> = _courtTheme

    fun setCourtTheme(theme: CourtTheme) {
        prefs.edit().putString(KEY_COURT_THEME, theme.name).apply()
        _courtTheme.value = theme
    }

    private fun readCourtTheme(): CourtTheme =
        prefs.getString(KEY_COURT_THEME, null)?.let { runCatching { CourtTheme.valueOf(it) }.getOrNull() }
            ?: CourtTheme.ROLAND_GARROS

    fun setDefaultMatchType(type: MatchType) {
        prefs.edit().putString(KEY_MATCH_TYPE, type.name).apply()
        _defaultMatchType.value = type
    }

    fun setDefaultDeuceMode(mode: DeuceMode) {
        prefs.edit().putString(KEY_DEUCE_MODE, mode.name).apply()
        _defaultDeuceMode.value = mode
    }

    // Falls back to the old on/off switch for installs that predate the 3-way mode.
    private fun readDeuceMode(): DeuceMode =
        prefs.getString(KEY_DEUCE_MODE, null)?.let { runCatching { DeuceMode.valueOf(it) }.getOrNull() }
            ?: DeuceMode.fromFlags(prefs.getBoolean(KEY_DEUCE, false), false)

    fun setAnnouncerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANNOUNCER, enabled).apply()
        _announcerEnabled.value = enabled
    }

    private fun readMatchType(): MatchType =
        prefs.getString(KEY_MATCH_TYPE, null)?.let { runCatching { MatchType.valueOf(it) }.getOrNull() }
            ?: MatchType.DOUBLES

    companion object {
        private const val KEY_MATCH_TYPE = "default_match_type"
        private const val KEY_DEUCE = "default_deuce_advantage_enabled"
        private const val KEY_DEUCE_MODE = "default_deuce_mode"
        private const val KEY_ANNOUNCER = "announcer_enabled"
        private const val KEY_UPDATE_DISMISSED = "update_dismissed_code"
        private const val KEY_UPDATE_SEEN = "update_seen_code"
        private const val KEY_NEXT_MATCH_OPEN = "next_match_open"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_COURT_THEME = "selected_theme"
    }
}
