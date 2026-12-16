package com.matchpoint.app.ui.navigation

import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.matchpoint.app.R
import com.matchpoint.app.backup.BackupService
import com.matchpoint.app.data.AppPreferences
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.home.HomeScreen
import com.matchpoint.app.ui.home.MatchSettingsScreen
import com.matchpoint.app.ui.home.SessionRosterScreen
import com.matchpoint.app.ui.match.LiveMatchScreen
import com.matchpoint.app.ui.match.MatchCompleteScreen
import com.matchpoint.app.ui.match.SelectPlayersScreen
import com.matchpoint.app.ui.matches.MatchDetailScreen
import com.matchpoint.app.ui.matches.MatchesListScreen
import com.matchpoint.app.ui.matches.RecordMatchScreen
import com.matchpoint.app.ui.matches.SessionHistoryDetailScreen
import com.matchpoint.app.ui.players.PlayerProfileScreen
import com.matchpoint.app.ui.players.PlayersListScreen
import com.matchpoint.app.ui.settings.SettingsScreen
import com.matchpoint.app.ui.theme.LocalCourtTheme
import com.matchpoint.app.wear.WearEngineManager
import java.util.UUID

private fun tabs(theme: com.matchpoint.app.ui.theme.CourtTheme) = listOf(
    BottomNavItem(Routes.HOME, "Home", theme.tabHomeActive, theme.tabHomeInactive),
    BottomNavItem(Routes.MATCHES, "Matches", theme.tabMatchesActive, theme.tabMatchesInactive),
    BottomNavItem(Routes.PLAYERS, "Players", theme.tabPlayersActive, theme.tabPlayersInactive),
    BottomNavItem(Routes.SETTINGS, "Settings", theme.tabSettingsActive, theme.tabSettingsInactive)
)

@Composable
fun RootNavGraph(
    repository: SessionRepository,
    preferences: AppPreferences,
    backupService: BackupService,
    wearEngineManager: WearEngineManager,
    registrationRepository: com.matchpoint.app.backend.RegistrationRepository,
    /** A non-mandatory update to advertise, or null. */
    update: com.matchpoint.app.backend.UpdateState.UpdateAvailable?,
    onUpdate: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in Routes.bottomTabs
    val tabs = tabs(LocalCourtTheme.current)

    val dismissedUpdate by preferences.dismissedUpdate.collectAsState()
    val seenUpdate by preferences.seenUpdate.collectAsState()
    androidx.compose.runtime.LaunchedEffect(currentRoute, update?.versionCode) {
        if (currentRoute == Routes.SETTINGS && update != null) preferences.markUpdateSeen(update.versionCode)
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // Slides away (and back) with the screen change instead of popping out.
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(300)) { it } + fadeIn(tween(300)),
                exit = slideOutVertically(tween(250)) { it } + fadeOut(tween(200))
            ) {
                BottomNavBar(
                    items = tabs,
                    selectedRoute = currentRoute,
                    dotRoute = Routes.SETTINGS.takeIf { update != null && update.versionCode > seenUpdate },
                    onSelect = { route ->
                        navController.navigate(route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME
        ) {
            // Only tab screens are padded for the bottom bar. A screen padded here would be resized
            // while the bar slides in/out, so the live scoreboard's buttons jumped on Back.
            val tabModifier = Modifier.padding(bottom = padding.calculateBottomPadding())
            composable(
                Routes.HOME,
                // Home recedes while the live scoreboard rises over it, and comes back the same way.
                exitTransition = {
                    if (targetState.destination.route == Routes.LIVE_MATCH) {
                        fadeOut(tween(250)) + scaleOut(targetScale = 0.94f, animationSpec = tween(350, easing = FastOutSlowInEasing))
                    } else null
                },
                popEnterTransition = {
                    if (initialState.destination.route == Routes.LIVE_MATCH) {
                        fadeIn(tween(300)) + scaleIn(initialScale = 0.94f, animationSpec = tween(350, easing = FastOutSlowInEasing))
                    } else null
                }
            ) {
                Box(tabModifier) { HomeScreen(
                    repository = repository,
                    preferences = preferences,
                    updateBanner = {
                        if (update != null && update.versionCode > dismissedUpdate) {
                            com.matchpoint.app.ui.update.UpdateNotice(update, onUpdate, onClose = { preferences.dismissUpdate(update.versionCode) })
                        }
                    },
                    onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                    onOpenSelectPlayers = { matchId, side -> navController.navigate(Routes.selectPlayers(matchId, side)) },
                    onOpenMatchDetail = { navController.navigate(Routes.matchDetail(it)) },
                    onOpenMatchSettings = { navController.navigate(Routes.matchSettings(it)) },
                    onOpenSessionRoster = { navController.navigate(Routes.sessionRoster(it)) }
                ) }
            }
            composable(
                route = Routes.MATCH_SETTINGS,
                arguments = listOf(navArgument("matchId") { type = NavType.StringType })
            ) { entry ->
                val matchId = UUID.fromString(entry.arguments?.getString("matchId"))
                MatchSettingsScreen(repository = repository, matchId = matchId, onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.SESSION_ROSTER,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { entry ->
                val sessionId = UUID.fromString(entry.arguments?.getString("sessionId"))
                SessionRosterScreen(repository = repository, sessionId = sessionId, onBack = { navController.popBackStack() })
            }
            composable(Routes.MATCHES) {
                Box(tabModifier) { MatchesListScreen(
                    repository = repository,
                    onOpenSessionHistory = { navController.navigate(Routes.sessionHistory(it)) }
                ) }
            }
            composable(Routes.PLAYERS) {
                Box(tabModifier) { PlayersListScreen(
                    repository = repository,
                    onOpenProfile = { navController.navigate(Routes.playerProfile(it)) }
                ) }
            }
            composable(Routes.SETTINGS) {
                Box(tabModifier) { SettingsScreen(preferences = preferences, backupService = backupService, wearEngineManager = wearEngineManager, registrationRepository = registrationRepository,
                    updateCard = {
                        if (update != null) com.matchpoint.app.ui.update.UpdateCard(update, onUpdate, modifier = Modifier.padding(bottom = 20.dp))
                    }) }
            }
            composable(
                route = Routes.LIVE_MATCH,
                arguments = listOf(navArgument("matchId") { type = NavType.StringType }),
                enterTransition = {
                    fadeIn(tween(350)) +
                        scaleIn(initialScale = 0.92f, animationSpec = tween(450, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(450, easing = FastOutSlowInEasing)) { it / 10 }
                },
                exitTransition = { fadeOut(tween(250)) },
                popExitTransition = {
                    fadeOut(tween(250)) +
                        scaleOut(targetScale = 0.94f, animationSpec = tween(350)) +
                        slideOutVertically(tween(350)) { it / 10 }
                }
            ) { entry ->
                val matchId = UUID.fromString(entry.arguments?.getString("matchId"))
                LiveMatchScreen(
                    repository = repository,
                    matchId = matchId,
                    wearEngineManager = wearEngineManager,
                    onBack = { navController.popBackStack() },
                    onFinished = {
                        navController.navigate(Routes.matchComplete(matchId)) {
                            popUpTo(Routes.HOME)
                        }
                    },
                    onAbandoned = {
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                )
            }
            composable(
                route = Routes.MATCH_COMPLETE,
                arguments = listOf(navArgument("matchId") { type = NavType.StringType })
            ) { entry ->
                val matchId = UUID.fromString(entry.arguments?.getString("matchId"))
                MatchCompleteScreen(
                    repository = repository,
                    matchId = matchId,
                    onContinue = { navController.popBackStack(Routes.HOME, inclusive = false) }
                )
            }
            composable(
                route = Routes.SELECT_PLAYERS,
                arguments = listOf(
                    navArgument("matchId") { type = NavType.StringType },
                    navArgument("side") { type = NavType.StringType }
                )
            ) { entry ->
                val matchId = UUID.fromString(entry.arguments?.getString("matchId"))
                val side = entry.arguments?.getString("side") ?: "ANY"
                SelectPlayersScreen(
                    repository = repository,
                    matchId = matchId,
                    initialSide = side,
                    onSaved = { navController.popBackStack() },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.SESSION_HISTORY,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { entry ->
                val sessionId = UUID.fromString(entry.arguments?.getString("sessionId"))
                SessionHistoryDetailScreen(
                    repository = repository,
                    sessionId = sessionId,
                    onOpenMatchDetail = { navController.navigate(Routes.matchDetail(it)) },
                    onAddMatch = { navController.navigate(Routes.recordMatch(sessionId)) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.MATCH_DETAIL,
                arguments = listOf(navArgument("matchId") { type = NavType.StringType })
            ) { entry ->
                val matchId = UUID.fromString(entry.arguments?.getString("matchId"))
                MatchDetailScreen(
                    repository = repository,
                    matchId = matchId,
                    onEdit = { sessionId -> navController.navigate(Routes.recordMatch(sessionId, matchId)) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.RECORD_MATCH,
                arguments = listOf(
                    navArgument("sessionId") { type = NavType.StringType },
                    navArgument("matchId") { type = NavType.StringType }
                )
            ) { entry ->
                val sessionId = UUID.fromString(entry.arguments?.getString("sessionId"))
                val matchIdArg = entry.arguments?.getString("matchId")
                val existingMatchId = if (matchIdArg == Routes.RECORD_MATCH_NEW) null else UUID.fromString(matchIdArg)
                RecordMatchScreen(
                    repository = repository,
                    sessionId = sessionId,
                    existingMatchId = existingMatchId,
                    onSaved = { navController.popBackStack() },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.PLAYER_PROFILE,
                arguments = listOf(navArgument("playerId") { type = NavType.StringType })
            ) { entry ->
                val playerId = UUID.fromString(entry.arguments?.getString("playerId"))
                PlayerProfileScreen(
                    repository = repository,
                    playerId = playerId,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
