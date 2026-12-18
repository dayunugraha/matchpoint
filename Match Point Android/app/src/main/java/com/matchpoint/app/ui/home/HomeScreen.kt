package com.matchpoint.app.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.matchpoint.app.data.playedAt
import com.matchpoint.app.data.deuceMode
import com.matchpoint.app.ui.theme.SmoothCorner
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.matchpoint.app.R
import com.matchpoint.app.data.AppPreferences
import com.matchpoint.app.domain.MatchStatus
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.theme.GhostButton
import com.matchpoint.app.ui.theme.GlassCard
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.LocalCourtTheme
import com.matchpoint.app.ui.theme.PrimaryButton
import com.matchpoint.app.ui.theme.StatusPill
import com.matchpoint.app.ui.theme.Theme
import com.matchpoint.app.ui.theme.themeScore
import com.matchpoint.app.ui.theme.themeTitle
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun HomeScreen(
    repository: SessionRepository,
    preferences: AppPreferences,
    updateBanner: @Composable () -> Unit,
    onOpenLive: (UUID) -> Unit,
    onOpenSelectPlayers: (UUID, String) -> Unit,
    onOpenMatchDetail: (UUID) -> Unit,
    onOpenMatchSettings: (UUID) -> Unit,
    onOpenSessionRoster: (UUID) -> Unit
) {
    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory(repository, preferences))
    val state by viewModel.uiState.collectAsState()
    val userName by preferences.userName.collectAsState()

    // After a match finishes there's no draft left; set up the next (empty) one right away
    // instead of asking the user to.
    val activeSessionId = state.activeSession?.id
    val needsNextMatch = activeSessionId != null && state.liveMatch == null && state.draftMatch == null
    LaunchedEffect(activeSessionId, needsNextMatch) {
        if (needsNextMatch) viewModel.ensureNextMatch()
    }

    var showStartSheet by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var customDialog by remember { mutableStateOf(false) }
    var confirmRegenerate by remember { mutableStateOf(false) }
    val session = state.activeSession
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.statusBars.only(WindowInsetsSides.Top),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    containerColor = Theme.accent,
                    contentColor = Theme.accentText,
                    snackbarData = data
                )
            }
        }
    ) { snackbarPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(snackbarPadding).padding(horizontal = 16.dp)) {
        if (session == null) {
            updateBanner()
            HomeHeader(userName)
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    Image(
                        painter = painterResource(LocalCourtTheme.current.homeMabarIllustration),
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .fillMaxWidth()
                            .heightIn(max = 305.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
                    PrimaryButton(text = "Create new mabar", onClick = { showStartSheet = true })
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                }
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Column {
                        // Hidden while a match is live so the host isn't distracted.
                        if (state.liveMatch == null) updateBanner()
                        HomeHeader(userName)
                    }
                }
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SmoothCorner(Theme.cornerRadius))
                            .background(Theme.cardFill)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            SpinningTennisBall()

                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.name, style = themeTitle(20.sp), color = Theme.textPrimary)
                                Text(
                                    DateFormat.getDateInstance(DateFormat.FULL).format(Date(session.date)),
                                    fontFamily = GoogleSans,
                                    fontSize = 14.sp,
                                    color = Theme.textSecondary
                                )
                                if (session.startTime != null && session.endTime != null) {
                                    val timeFmt = remember { java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()) }
                                    Text(
                                        "${timeFmt.format(Date(session.startTime))} – ${timeFmt.format(Date(session.endTime))}",
                                        fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary
                                    )
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.size(36.dp).clip(CircleShape)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = "Mabar settings", tint = Theme.textSecondary, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                    DropdownMenuItem(text = { Text("Add/remove players") }, onClick = { menuExpanded = false; onOpenSessionRoster(session.id) })
                                    DropdownMenuItem(text = { Text("Create custom match") }, onClick = { menuExpanded = false; customDialog = true })
                                    if (state.hasPlannedPlayers) {
                                        DropdownMenuItem(text = { Text("Re-generate matches") }, enabled = state.canGenerate, onClick = { menuExpanded = false; confirmRegenerate = true })
                                    }
                                    val settingsTarget = state.liveMatch ?: state.draftMatch
                                    if (settingsTarget != null) {
                                        DropdownMenuItem(text = { Text("Match settings") }, onClick = { menuExpanded = false; onOpenMatchSettings(settingsTarget.match.id) })
                                    }
                                    DropdownMenuItem(text = { Text("End session") }, onClick = { menuExpanded = false; showEndDialog = true })
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile(icon = Icons.Default.Groups, label = "Mode", value = if (session.preferredMatchType == com.matchpoint.app.domain.MatchType.DOUBLES) "Doubles" else "Singles", modifier = Modifier.weight(1f))
                            StatTile(icon = Icons.Default.Flag, label = "Format", value = "First to ${session.preferredFirstToGames}", modifier = Modifier.weight(1f))
                            val defaultDeuce by preferences.defaultDeuceMode.collectAsState()
                            StatTile(
                                icon = Icons.Default.SwapHoriz,
                                label = "Deuce",
                                value = ((state.liveMatch ?: state.draftMatch)?.match?.deuceMode ?: defaultDeuce).shortLabel,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Players is open on a brand-new mabar (host marks who arrived) and folds as soon as
                        // matches are generated, so the live match stays the main thing.
                        var playersOpen by remember { mutableStateOf<Boolean?>(null) }
                        val open = playersOpen ?: state.isFresh
                        val players: @Composable () -> Unit = {
                            PlayersSection(state, viewModel, open) { playersOpen = !open }
                        }
                        if (state.isFresh) players()
                        MatchesSection(
                            state = state,
                            repository = repository,
                            onOpenSelectPlayers = onOpenSelectPlayers,
                            onOpenLive = onOpenLive,
                            viewModel = viewModel,
                            customDialog = customDialog,
                            onCustomDialog = { customDialog = it },
                            confirmRegenerate = confirmRegenerate,
                            onConfirmRegenerate = { confirmRegenerate = it },
                            onGenerated = { playersOpen = false },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.currentSnackbarData?.dismiss(); snackbarHostState.showSnackbar(msg) } }
                        )
                        if (state.suggestRegenerate) {
                            PlayersChangedCard(
                                enabled = state.canGenerate,
                                onDisabledClick = { scope.launch { snackbarHostState.currentSnackbarData?.dismiss(); snackbarHostState.showSnackbar("Mark at least ${state.draftType.requiredPlayerCount} players as Ready to generate matches") } },
                                onConfirm = { viewModel.generateMatches(); playersOpen = false }
                            )
                        }
                        if (!state.isFresh) players()
                    }
                }

                item { ScoreboardSection(state, onOpenMatchDetail, onOpenLive) }
            }
        }
    }

    if (showStartSheet) {
        StartSessionSheet(
            viewModel = viewModel,
            onDismiss = { showStartSheet = false },
            onCreated = {
                scope.launch { snackbarHostState.showSnackbar("Mabar created — let's hit the court!") }
            }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            title = { Text("End this mabar?") },
            text = { Text("Any proposed-but-not-started match will be discarded. History and leaderboard stay.") },
            confirmButton = { TextButton(onClick = { viewModel.endSession(); showEndDialog = false }) { Text("End") } },
            dismissButton = { TextButton(onClick = { showEndDialog = false }) { Text("Cancel") } }
        )
    }
    }
}

@Composable
private fun HomeHeader(userName: String?) {
    Column(modifier = Modifier.padding(top = 24.dp, bottom = 4.dp)) {
        Image(
            painter = painterResource(LocalCourtTheme.current.logoImage),
            contentDescription = "Match Point",
            modifier = Modifier.heightIn(max = 46.dp).padding(bottom = 8.dp)
        )
        Text(greetingTitle(userName), style = themeTitle(30.sp), color = Theme.textPrimary)
        Text("Time to hit the court.", fontFamily = GoogleSans, fontSize = 14.sp, color = Theme.textSecondary, modifier = Modifier.padding(top = 2.dp))
    }
}

/** "Good morning/afternoon/evening, <name>." — same hour thresholds as the iOS app's HomeView. */
private fun greetingTitle(name: String?): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val salutation = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    // Installs that registered before the name was stored fall back to the owner's name in the personal edition.
    val who = name ?: if (com.matchpoint.app.BuildConfig.PERSONAL_FEATURES) "Dayu" else null
    return if (who != null) "$salutation, $who." else "$salutation."
}

@Composable
private fun StatTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(SmoothCorner(12.dp))
            .background(Theme.cardFill)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Theme.accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(15.dp))
        }
        Text(value, fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Theme.textPrimary, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
        Text(label, fontFamily = GoogleSans, fontSize = 11.sp, color = Theme.textSecondary, maxLines = 1)
    }
}

/** Flip to false to bring back the old spinning ball (kept for comparison). */
private const val STATIC_TENNIS_BALL = true

/** Continuously spinning 3D tennis ball in an accent circle — matches the iOS session card header. */
@Composable
private fun SpinningTennisBall() {
    val transition = rememberInfiniteTransition(label = "ball")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(6000, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "angle"
    )
    Box(
        modifier = Modifier.size(50.dp).clip(CircleShape).background(Theme.accent),
        contentAlignment = Alignment.Center
    ) {
        if (STATIC_TENNIS_BALL) {
            Image(
                painter = painterResource(LocalCourtTheme.current.staticTennisBall),
                contentDescription = null,
                modifier = Modifier.size(44.dp)
            )
        } else {
            Image(
                painter = painterResource(LocalCourtTheme.current.spinningTennisBall),
                contentDescription = null,
                modifier = Modifier.size(32.dp).rotate(angle)
            )
        }
    }
}

/** Dot with an expanding ring; the ring only runs while a match is actually live. */
@Composable
private fun PulsingDot(pulsing: Boolean) {
    val t = rememberInfiniteTransition(label = "pulse")
    val progress by t.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "ring"
    )
    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
        if (pulsing) {
            Box(
                Modifier
                    .size(20.dp)
                    .graphicsLayer { scaleX = 0.4f + 0.6f * progress; scaleY = 0.4f + 0.6f * progress; alpha = 0.6f * (1f - progress) }
                    .clip(CircleShape)
                    .background(Theme.accent)
            )
        }
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (pulsing) Theme.accent else Theme.textSecondary.copy(alpha = 0.5f)))
    }
}

/** Pulsing placeholder shaped like the match frame, shown while matches are generated. */
@Composable
private fun MatchesSkeleton() {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.05f, targetValue = 0.14f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha"
    )
    val bar = Theme.textPrimary.copy(alpha = pulse)
    HeroFrame {
        Box(Modifier.width(90.dp).height(12.dp).clip(CircleShape).background(bar))
        Box(Modifier.fillMaxWidth().height(86.dp).clip(SmoothCorner(14.dp)).background(bar))
        Box(Modifier.fillMaxWidth().height(48.dp).clip(SmoothCorner(14.dp)).background(bar))
        Box(Modifier.align(Alignment.CenterHorizontally).width(120.dp).height(12.dp).clip(CircleShape).background(bar))
    }
}

/** The one highlighted box on the mabar card: the match that is live or about to start. */
@Composable
private fun HeroFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(SmoothCorner(18.dp))
            .background(Theme.accent.copy(alpha = 0.08f))
            .border(1.5.dp, Theme.accent.copy(alpha = 0.7f), SmoothCorner(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** Mabar roster with a Ready / Not ready switch per player, A–Z. */
@Composable
private fun PlayersSection(state: HomeUiState, viewModel: HomeViewModel, open: Boolean, onToggle: () -> Unit) {
    val players = state.roster.sortedBy { it.name.lowercase() }
    Column(modifier = Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(SmoothCorner(8.dp)).clickable(onClick = onToggle).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "PLAYERS · ${state.readyCount}/${players.size} READY",
                fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Theme.textSecondary
            )
            var showHint by remember { mutableStateOf(false) }
            Box {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = "About ready players",
                    tint = Theme.textSecondary,
                    modifier = Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).clickable { showHint = !showHint }
                )
                if (showHint) {
                    androidx.compose.ui.window.Popup(
                        alignment = Alignment.TopStart,
                        offset = androidx.compose.ui.unit.IntOffset(0, 72),
                        onDismissRequest = { showHint = false }
                    ) {
                        Text(
                            "Mark at least ${state.draftType.requiredPlayerCount} players as Ready to generate matches.",
                            fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textPrimary,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .clip(SmoothCorner(12.dp))
                                .background(androidx.compose.ui.graphics.lerp(Theme.backgroundBottom, Color.White, 0.14f))
                                .border(1.dp, Theme.cardBorder, SmoothCorner(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Icon(
                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (open) "Hide players" else "Show players",
                tint = Theme.textSecondary, modifier = Modifier.size(20.dp)
            )
        }
        if (!open) return@Column
        if (players.isEmpty()) {
            Text("No players yet. Use Add/remove players to add some.", fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary)
        }
        players.forEach { p ->
            val playing = p.sessionPlayer.state == com.matchpoint.app.domain.SessionPlayerState.PLAYING
            val ready = p.sessionPlayer.state != com.matchpoint.app.domain.SessionPlayerState.REGISTERED
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(p.name, fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Theme.textPrimary)
                    Text(
                        if (playing) "Playing" else if (ready) "Ready" else "Not ready",
                        fontFamily = GoogleSans, fontSize = 12.sp,
                        color = if (ready) Theme.accent else Theme.textSecondary
                    )
                }
                com.matchpoint.app.ui.theme.ThemedSwitch(
                    checked = ready,
                    enabled = !playing,
                    onCheckedChange = { viewModel.setPlayerReady(p.sessionPlayer.playerId, it) }
                )
            }
        }
    }
}

/** "A - B  vs  C - D" on one line; when it doesn't fit, "A - B vs" above "C - D". */
@Composable
private fun MatchupNames(sideA: String, sideB: String, hasPlayers: Boolean, modifier: Modifier = Modifier) {
    var stacked by remember(sideA, sideB) { mutableStateOf(false) }
    Text(
        if (!hasPlayers) "No players yet" else if (stacked) "$sideA vs\n$sideB" else "$sideA  vs  $sideB",
        fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Theme.textPrimary,
        maxLines = if (stacked) 2 else 1,
        softWrap = stacked,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        onTextLayout = { if (!stacked && (it.didOverflowWidth || it.hasVisualOverflow)) stacked = true },
        modifier = modifier
    )
}

/** Full, untruncated view of an upcoming match, with the actions that live in its menu. */
@Composable
private fun MatchPreviewDialog(draft: MatchUi, onDismiss: () -> Unit, onEdit: () -> Unit, onFinish: () -> Unit, onRemove: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(SmoothCorner(24.dp))
                .background(androidx.compose.ui.graphics.lerp(Theme.backgroundBottom, Color.White, 0.1f))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next match", style = themeTitle(18.sp), color = Theme.textPrimary)
                if (draft.match.isCustom) Box(modifier = Modifier.padding(start = 8.dp)) { CustomLabel() }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit players", tint = Theme.accent, modifier = Modifier.size(18.dp))
                }
            }
            MatchLineup(sideANames = draft.sideANames, sideBNames = draft.sideBNames, fullNames = true)
            PrimaryButton(text = "Finish with final score", enabled = draft.isReadyToStart, onClick = onFinish)
            GhostButton(text = "Remove", onClick = onRemove)
        }
    }
}

@Composable
private fun CustomLabel() {
    Text(
        "Custom",
        fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = Theme.accent,
        modifier = Modifier.clip(SmoothCorner(6.dp)).background(Theme.accent.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun RegenerateDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Re-generate matches?") },
        text = { Text("Upcoming matches will be replaced with a new set, including ones you edited. Custom, live and finished matches stay.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Re-generate") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Shown when the Ready list no longer matches the upcoming matches, so re-generating isn't hidden in a menu. */
@Composable
private fun PlayersChangedCard(enabled: Boolean, onDisabledClick: () -> Unit, onConfirm: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clip(SmoothCorner(14.dp)).background(Theme.accent.copy(alpha = 0.12f)).padding(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Player list changed", fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Theme.textPrimary)
            Text("Update the upcoming matches.", fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary)
        }
        Text(
            "Re-generate",
            fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Theme.accentText,
            modifier = Modifier
                .alpha(if (enabled) 1f else 0.5f)
                .clip(SmoothCorner(10.dp))
                .background(Theme.accent)
                .clickable { if (enabled) confirm = true else onDisabledClick() }
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
    if (confirm) RegenerateDialog(onDismiss = { confirm = false }, onConfirm = { confirm = false; onConfirm() })
}

/**
 * The match area of the mabar card: one framed box holding the live match (or, when idle, the
 * match about to start) with its CTA, plus a folded "See next match" list of the next 5 drafts.
 * Re-generate and Custom match are in the mabar settings menu. A brand-new mabar (no drafts
 * filled yet) shows just the Generate / Custom buttons instead.
 */
@Composable
private fun MatchesSection(
    state: HomeUiState,
    repository: SessionRepository,
    onOpenSelectPlayers: (UUID, String) -> Unit,
    onOpenLive: (UUID) -> Unit,
    viewModel: HomeViewModel,
    customDialog: Boolean,
    onCustomDialog: (Boolean) -> Unit,
    confirmRegenerate: Boolean,
    onConfirmRegenerate: (Boolean) -> Unit,
    onGenerated: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val nextOpen by viewModel.preferences.nextMatchOpen.collectAsState()
    var scoring by remember { mutableStateOf<MatchUi?>(null) }
    var previewId by remember { mutableStateOf<UUID?>(null) }
    var confirmAbandon by remember { mutableStateOf<MatchUi?>(null) }
    val required = state.draftType.requiredPlayerCount

    val generate = { if (state.hasPlannedPlayers) onConfirmRegenerate(true) else { viewModel.generateMatches(); onGenerated() } }
    val live = state.liveMatch
    val top = if (live == null) state.drafts.firstOrNull() else null
    val queue = (if (live == null) state.drafts.drop(1) else state.drafts).take(5)

    val generating by viewModel.generating.collectAsState()
    androidx.compose.animation.Crossfade(
        targetState = generating,
        animationSpec = androidx.compose.animation.core.tween(300),
        label = "matches"
    ) { busy ->
        if (busy) MatchesSkeleton() else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    if (state.isFresh) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PrimaryButton(
                text = "Generate matches",
                enabled = state.canGenerate,
                onDisabledClick = { onShowMessage("Mark at least $required players as Ready to generate matches") },
                onClick = generate
            )
            GhostButton(text = "Create custom match", onClick = { onCustomDialog(true) })
        }
    } else {
        val main = live ?: top
        if (main != null) {
            val score by androidx.compose.runtime.produceState<Pair<Int, Int>?>(initialValue = null, main.match.id, live != null) {
                if (live != null) repository.observeGamesScore(main.match).collect { value = it }
            }
            HeroFrame {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(pulsing = live != null)
                        Text("LIVE MATCH", style = themeTitle(15.sp), color = Theme.textPrimary)
                        if (main.match.isCustom) CustomLabel()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        var menuOpen by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                                Icon(Icons.Default.MoreHoriz, contentDescription = "Match options", tint = Theme.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (live != null) {
                                    DropdownMenuItem(text = { Text("Finish with final score") }, onClick = { menuOpen = false; scoring = live })
                                    DropdownMenuItem(text = { Text("Abandon match", color = Theme.danger) }, onClick = { menuOpen = false; confirmAbandon = live })
                                } else if (top != null) {
                                    DropdownMenuItem(text = { Text("Edit match") }, onClick = { menuOpen = false; onOpenSelectPlayers(top.match.id, "ANY") })
                                    DropdownMenuItem(text = { Text("Finish with final score") }, enabled = top.isReadyToStart, onClick = { menuOpen = false; scoring = top })
                                    if (state.drafts.size > 1) {
                                        DropdownMenuItem(text = { Text("Remove match", color = Theme.danger) }, onClick = { menuOpen = false; viewModel.removeDraft(top.match) })
                                    }
                                }
                            }
                        }
                    }
                }
                if (live != null) {
                    MatchLineup(sideANames = main.sideANames, sideBNames = main.sideBNames, scoreA = score?.first, scoreB = score?.second)
                    PrimaryButton(text = "Continue Scoring", onClick = { onOpenLive(main.match.id) })
                } else {
                    MatchLineup(
                        sideANames = main.sideANames,
                        sideBNames = main.sideBNames,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    PrimaryButton(
                        text = "Start mabar now",
                        enabled = main.isReadyToStart,
                        onClick = { viewModel.startMatch(main.match, onStarted = onOpenLive) }
                    )
                }

                if (queue.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).clip(SmoothCorner(8.dp)).clickable { viewModel.preferences.setNextMatchOpen(!nextOpen) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("Next match", style = themeTitle(16.sp), color = Theme.textPrimary)
                        Icon(
                            if (nextOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null, tint = Theme.textPrimary, modifier = Modifier.size(20.dp)
                        )
                    }
                    if (nextOpen) {
                        queue.forEach { draft ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(SmoothCorner(14.dp))
                                    .background(Theme.backgroundTop.copy(alpha = 0.45f))
                                    .border(1.dp, Theme.cardBorder, SmoothCorner(14.dp))
                                    .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp)
                            ) {
                                Row(modifier = Modifier.weight(1f).clickable { previewId = draft.match.id }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (draft.match.isCustom) CustomLabel()
                                    MatchupNames(
                                        sideA = draft.sideANames.joinToString(" - "),
                                        sideB = draft.sideBNames.joinToString(" - "),
                                        hasPlayers = draft.hasAnyPlayers
                                    )
                                }
                                var rowMenu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { rowMenu = true }, modifier = Modifier.size(32.dp).clip(CircleShape)) {
                                        Icon(Icons.Default.MoreHoriz, contentDescription = "Match options", tint = Theme.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                        DropdownMenuItem(text = { Text("Edit") }, onClick = { rowMenu = false; onOpenSelectPlayers(draft.match.id, "ANY") })
                                        DropdownMenuItem(text = { Text("Finish with final score") }, enabled = draft.isReadyToStart, onClick = { rowMenu = false; scoring = draft })
                                        DropdownMenuItem(text = { Text("Remove", color = Theme.danger) }, onClick = { rowMenu = false; viewModel.removeDraft(draft.match) })
                                    }
                                }
                            }
                        }
                        val regenTint = Theme.textPrimary.copy(alpha = if (state.canGenerate) 1f else 0.4f)
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SmoothCorner(14.dp))
                                .clickable { if (state.canGenerate) generate() else onShowMessage("Mark at least $required players as Ready to generate matches") }
                                .padding(vertical = 13.dp)
                        ) {
                            Icon(androidx.compose.ui.res.painterResource(com.matchpoint.app.R.drawable.ic_regenerate), contentDescription = null, tint = regenTint, modifier = Modifier.size(16.dp))
                            Text("Re-generate matches", style = themeTitle(15.sp), color = regenTint, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
        }
    }
    confirmAbandon?.let { m ->
        AlertDialog(
            onDismissRequest = { confirmAbandon = null },
            title = { Text("Abandon this match?") },
            text = { Text("The match is discarded without recording a result.") },
            confirmButton = { TextButton(onClick = { confirmAbandon = null; viewModel.abandonMatch(m.match) }) { Text("Abandon", color = Theme.danger) } },
            dismissButton = { TextButton(onClick = { confirmAbandon = null }) { Text("Cancel") } }
        )
    }
    state.drafts.firstOrNull { it.match.id == previewId }?.let { d ->
        MatchPreviewDialog(
            draft = d,
            onDismiss = { previewId = null },
            onEdit = { previewId = null; onOpenSelectPlayers(d.match.id, "ANY") },
            onFinish = { previewId = null; scoring = d },
            onRemove = { previewId = null; viewModel.removeDraft(d.match) }
        )
    }
    scoring?.let { m ->
        com.matchpoint.app.ui.common.FinalScoreDialog(
            sideANames = m.sideANames,
            sideBNames = m.sideBNames,
            initialA = 0,
            initialB = 0,
            onDismiss = { scoring = null },
            onConfirm = { a, b -> scoring = null; viewModel.finishWithScore(m.match, a, b) }
        )
    }
    if (confirmRegenerate) {
        RegenerateDialog(
            onDismiss = { onConfirmRegenerate(false) },
            onConfirm = { onConfirmRegenerate(false); viewModel.generateMatches(); onGenerated() }
        )
    }
    if (customDialog) {
        AlertDialog(
            onDismissRequest = { onCustomDialog(false) },
            title = { Text("Custom match") },
            text = { Text("Add an empty match, then pick its players and sides.") },
            confirmButton = {
                TextButton(onClick = {
                    onCustomDialog(false)
                    viewModel.addCustomMatch(com.matchpoint.app.domain.MatchType.DOUBLES) { onOpenSelectPlayers(it, "ANY") }
                }) { Text("Doubles (4)") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onCustomDialog(false)
                    viewModel.addCustomMatch(com.matchpoint.app.domain.MatchType.SINGLES) { onOpenSelectPlayers(it, "ANY") }
                }) { Text("Singles (2)") }
            }
        )
    }
}


/** Side-by-side TEAM A / VS(or score) / TEAM B card — matches iOS's `matchLineup`. */
@Composable
private fun MatchLineup(
    sideANames: List<String>,
    sideBNames: List<String>,
    scoreA: Int? = null,
    scoreB: Int? = null,
    onSelectSideA: (() -> Unit)? = null,
    onSelectSideB: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    fullNames: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(SmoothCorner(14.dp))
            .background(Theme.backgroundTop.copy(alpha = 0.45f))
            .border(1.dp, Theme.cardBorder, SmoothCorner(14.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TeamLineup(title = "TEAM A", names = sideANames, trailing = false, modifier = Modifier.weight(1f), onTap = onSelectSideA, fullNames = fullNames)
        Box {
            if (scoreA != null && scoreB != null) {
                Row(
                    modifier = Modifier
                        .clip(SmoothCorner(50))
                        .background(Theme.backgroundTop.copy(alpha = 0.6f))
                        .border(1.dp, Theme.cardBorder, SmoothCorner(50))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("$scoreA", style = themeTitle(19.sp), color = if (scoreA >= scoreB) Theme.accent else Theme.textSecondary)
                    Text("–", style = themeTitle(19.sp), color = Theme.textSecondary)
                    Text("$scoreB", style = themeTitle(19.sp), color = if (scoreB >= scoreA) Theme.accent else Theme.textSecondary)
                }
            } else {
                Box(
                    modifier = Modifier.size(32.dp).clip(CircleShape).background(Theme.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text("VS", fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Theme.accentText)
                }
            }
        }
        TeamLineup(title = "TEAM B", names = sideBNames, trailing = true, modifier = Modifier.weight(1f), onTap = onSelectSideB, fullNames = fullNames)
    }
}

@Composable
private fun TeamLineup(title: String, names: List<String>, trailing: Boolean, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null, fullNames: Boolean = false) {
    val alignment = if (trailing) Alignment.End else Alignment.Start
    Column(
        modifier = modifier
            .let { if (onTap != null) it.clickable(onClick = onTap) else it },
        horizontalAlignment = alignment
    ) {
        Text(
            title, fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = Theme.textSecondary,
            textAlign = if (trailing) TextAlign.End else TextAlign.Start
        )
        if (names.isNotEmpty()) {
            Text(
                names.joinToString("\n"),
                fontFamily = GoogleSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = Theme.textPrimary,
                maxLines = if (fullNames) Int.MAX_VALUE else 2,
                textAlign = if (trailing) TextAlign.End else TextAlign.Start,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                if (!trailing) {
                    Icon(Icons.Default.PersonAddAlt, contentDescription = null, tint = if (onTap != null) Theme.accent else Theme.textSecondary, modifier = Modifier.size(14.dp))
                }
                Text(
                    "Select Player",
                    fontFamily = GoogleSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = if (onTap != null) Theme.accent else Theme.textSecondary
                )
                if (trailing) {
                    Icon(Icons.Default.PersonAddAlt, contentDescription = null, tint = if (onTap != null) Theme.accent else Theme.textSecondary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun ScoreboardSection(state: HomeUiState, onOpenMatchDetail: (UUID) -> Unit, onOpenLive: (UUID) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SCOREBOARD", fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Theme.textSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SmoothCorner(10.dp))
                .background(Theme.cardFill)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf("Standings", "Matches").forEachIndexed { index, label ->
                val selected = tab == index
                Text(
                    label,
                    fontFamily = GoogleSans,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp,
                    color = if (selected) Theme.textPrimary else Theme.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(SmoothCorner(8.dp))
                        .background(if (selected) Theme.textPrimary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { tab = index }
                        .padding(vertical = 7.dp)
                )
            }
        }
        if (tab == 0) {
            if (state.standings.isEmpty()) {
                ScoreboardEmptyState("No standings yet in this mabar.")
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    state.standings.forEachIndexed { index, sp ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${index + 1} ${sp.name}", fontFamily = GoogleSans, fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, color = Theme.textPrimary)
                            Text("${sp.sessionPlayer.wins}-${sp.sessionPlayer.losses} · ${sp.sessionPlayer.points}pt", fontFamily = GoogleSans, fontSize = 12.sp, color = if (index == 0) Theme.accent else Theme.textSecondary)
                        }
                    }
                }
            }
        } else {
            val ordered = state.matches.filter { it.match.status == MatchStatus.LIVE || it.match.status == MatchStatus.COMPLETED }
                .sortedBy { it.match.playedAt }
            if (ordered.isEmpty()) {
                ScoreboardEmptyState("No matches yet in this mabar.")
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    ordered.forEachIndexed { i, m ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (m.match.status == MatchStatus.LIVE) onOpenLive(m.match.id) else onOpenMatchDetail(m.match.id)
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "M${i + 1}  ${m.sideANames.joinToString(" - ")} vs ${m.sideBNames.joinToString(" - ")}",
                                fontFamily = GoogleSans,
                                fontSize = 13.sp,
                                color = Theme.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (m.match.status == MatchStatus.LIVE) {
                                StatusPill(text = "LIVE", filled = true)
                            } else {
                                Text("${m.match.finalScoreA}-${m.match.finalScoreB}", fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreboardEmptyState(message: String) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painter = painterResource(LocalCourtTheme.current.scoreboardEmptyIllustration),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
        )
        Text(
            message,
            fontFamily = GoogleSans,
            fontSize = 13.sp,
            color = Theme.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}
