package com.matchpoint.app.ui.match

import com.matchpoint.app.BuildConfig
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.matchpoint.app.ui.theme.GhostButton
import com.matchpoint.app.ui.theme.SmoothCorner
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.matchpoint.app.R
import com.matchpoint.app.audio.SoundEffects
import com.matchpoint.app.domain.MatchOutcome
import com.matchpoint.app.domain.MatchState
import com.matchpoint.app.domain.DeuceNote
import com.matchpoint.app.domain.PointDisplay
import com.matchpoint.app.domain.Side
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.theme.DangerTextButton
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.LocalCourtTheme
import com.matchpoint.app.ui.theme.PrimaryButton
import com.matchpoint.app.ui.theme.Theme
import com.matchpoint.app.ui.theme.themeScore
import com.matchpoint.app.ui.theme.themeTitle
import com.matchpoint.app.wear.RemoteCommandHandler
import com.matchpoint.app.wear.WatchEvent
import com.matchpoint.app.wear.WearConnectionState
import com.matchpoint.app.wear.WearEngineManager
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveMatchScreen(
    repository: SessionRepository,
    matchId: UUID,
    wearEngineManager: WearEngineManager,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onAbandoned: () -> Unit
) {
    val viewModel: LiveMatchViewModel = viewModel(factory = LiveMatchViewModel.Factory(repository, matchId))
    val state by viewModel.uiState.collectAsState()
    var serverMenuOpen by remember { mutableStateOf(false) }
    var showAbandonDialog by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }
    var showScoreDialog by remember { mutableStateOf(false) }
    var showEndDialog by remember { mutableStateOf(false) }
    var abandonFromEnd by remember { mutableStateOf(false) }
    // Only shown once the MIXIO remote's left/right/heart has been used, so touch-only users
    // don't see an always-highlighted first chip.
    var showSfxSelection by remember { mutableStateOf(false) }

    // Keep the phone screen on while scoring. The phone is usually in a bag during play, and a
    // sleeping phone stops receiving commands from the Huawei Watch remote.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Bind hardware volume keys (incl. Bluetooth "camera shutter" remotes) to scoring
    // only while this screen is on screen; MainActivity falls back to normal volume otherwise.
    DisposableEffect(matchId) {
        VolumeKeyBridge.onVolumeUp = { if (!showFinishDialog && !showAbandonDialog && !showScoreDialog && !showEndDialog) viewModel.recordPoint(Side.A) }
        VolumeKeyBridge.onVolumeDown = { if (!showFinishDialog && !showAbandonDialog && !showScoreDialog && !showEndDialog) viewModel.recordPoint(Side.B) }
        onDispose { VolumeKeyBridge.clear() }
    }

    // MIXIO Bluetooth remote (its Photo 1 arrives as a volume key, handled here rather than
    // by the generic volume mapping above). Same lifecycle as the volume keys; every action calls into the existing ViewModel. While a confirmation
    // dialog is up, Heart confirms it, Up cancels it, and scoring buttons are ignored so a
    // stray press can't change the score behind it.
    val currentOnFinishedForRemote by rememberUpdatedState(onFinished)
    val currentOnAbandonedForRemote by rememberUpdatedState(onAbandoned)
    DisposableEffect(matchId) {
        val dialogOpen = { showFinishDialog || showAbandonDialog || showScoreDialog || showEndDialog }
        MixioRemoteBridge.onPhoto1 = { if (!dialogOpen()) viewModel.recordPoint(Side.A) }
        MixioRemoteBridge.onPhoto2 = { if (!dialogOpen()) viewModel.recordPoint(Side.B) }
        MixioRemoteBridge.onUp = {
            when {
                showFinishDialog -> showFinishDialog = false
                showAbandonDialog -> showAbandonDialog = false
                showEndDialog -> showEndDialog = false
                showScoreDialog -> showScoreDialog = false
                else -> viewModel.undoLastPoint()
            }
        }
        MixioRemoteBridge.onDown = { if (!dialogOpen()) showAbandonDialog = true }
        MixioRemoteBridge.onLeft = {
            if (!dialogOpen()) {
                showSfxSelection = true
                viewModel.selectPreviousSoundFx()
            }
        }
        MixioRemoteBridge.onRight = {
            if (!dialogOpen()) {
                showSfxSelection = true
                viewModel.selectNextSoundFx()
            }
        }
        MixioRemoteBridge.onHeart = {
            when {
                showFinishDialog -> {
                    showFinishDialog = false
                    viewModel.finish(currentOnFinishedForRemote)
                }
                showAbandonDialog -> {
                    showAbandonDialog = false
                    viewModel.abandon(currentOnAbandonedForRemote)
                }
                // Once the score is final Heart stops playing sound FX and instead opens the
                // Finish dialog (press Heart again to confirm) — the remote can't long-press.
                showEndDialog || showScoreDialog -> Unit
                viewModel.uiState.value?.score?.outcome is MatchOutcome.Completed -> showFinishDialog = true
                else -> {
                    showSfxSelection = true
                    viewModel.playSelectedSoundFx()
                }
            }
        }
        onDispose { MixioRemoteBridge.clear() }
    }

    // Same lifecycle as VolumeKeyBridge above: only this screen acts on watch remote
    // commands, and only while it's on screen. Every callback calls into the existing
    // ViewModel; the watch only ever receives state back, it never computes any.
    val connection by wearEngineManager.connectionState.collectAsState()
    val soundFxIndex by viewModel.selectedSoundFxIndex.collectAsState()
    val currentOnFinished by rememberUpdatedState(onFinished)
    val currentOnAbandoned by rememberUpdatedState(onAbandoned)
    var finishRequested by remember { mutableStateOf(false) }

    DisposableEffect(matchId) {
        var completionSent = false
        if (BuildConfig.PERSONAL_FEATURES) wearEngineManager.connect()
        RemoteCommandHandler.onPointA = { viewModel.recordPoint(Side.A) }
        RemoteCommandHandler.onPointB = { viewModel.recordPoint(Side.B) }
        RemoteCommandHandler.onPrevious = { viewModel.undoLastPoint() }
        RemoteCommandHandler.onSoundFxPlay = { index ->
            WatchSoundEffects.getOrNull(index)?.let { viewModel.playSoundEffect(it.filename) }
        }
        // The watch just opened and wants everything: resend the full current state.
        RemoteCommandHandler.onSync = {
            wearEngineManager.sendToWatch(WatchEvent.MatchStatus(live = true).encode())
            wearEngineManager.sendToWatch(WatchEvent.SoundFxList(WatchSoundEffects.map { it.title }).encode())
            viewModel.uiState.value?.let { ui ->
                wearEngineManager.sendToWatch(WatchEvent.Players(ui.sideANames, ui.sideBNames).encode())
                wearEngineManager.sendToWatch(ui.score.toWatchEvent().encode())
            }
        }
        // Android decides whether the match may finish (same rule as the on-screen button);
        // the watch's Finish is only a request. The watch asks its own confirmation first.
        RemoteCommandHandler.onFinishMatch = {
            val ui = viewModel.uiState.value
            val outcome = ui?.score?.outcome
            if (ui != null && outcome is MatchOutcome.Completed) {
                finishRequested = true
                viewModel.finish {
                    completionSent = true
                    wearEngineManager.sendToWatch(
                        WatchEvent.MatchComplete(
                            ui.score.gamesA, ui.score.gamesB, outcome.winner,
                            if (outcome.winner == Side.A) ui.sideANames else ui.sideBNames
                        ).encode()
                    )
                    currentOnFinished()
                }
            } else {
                wearEngineManager.sendToWatch(WatchEvent.Error("FINISH_NOT_ALLOWED").encode())
            }
        }
        // Same action as the on-screen Abandon; the watch asks its own confirmation first.
        // Leaving the screen sends MATCH_STATUS|IDLE (onDispose below).
        RemoteCommandHandler.onAbandonMatch = { viewModel.abandon { currentOnAbandoned() } }
        onDispose {
            RemoteCommandHandler.clear()
            if (!completionSent) wearEngineManager.sendToWatch(WatchEvent.MatchStatus(live = false).encode())
        }
    }

    // Push phone state to the watch. Keyed on `connection` so everything is re-sent when the
    // watch (re)connects. Score is skipped once finish was requested: completion may reset the
    // derived score, and the watch should keep showing the final result.
    LaunchedEffect(connection) {
        if (connection == WearConnectionState.CONNECTED) {
            wearEngineManager.sendToWatch(WatchEvent.MatchStatus(live = true).encode())
            wearEngineManager.sendToWatch(WatchEvent.SoundFxList(WatchSoundEffects.map { it.title }).encode())
        }
    }
    LaunchedEffect(connection, state?.sideANames, state?.sideBNames) {
        val ui = state
        if (connection == WearConnectionState.CONNECTED && ui != null) {
            wearEngineManager.sendToWatch(WatchEvent.Players(ui.sideANames, ui.sideBNames).encode())
        }
    }
    LaunchedEffect(connection, state?.score) {
        val score = state?.score
        if (connection == WearConnectionState.CONNECTED && score != null && !finishRequested) {
            wearEngineManager.sendToWatch(score.toWatchEvent().encode())
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Live Scoring", style = themeTitle(18.sp), color = Theme.textPrimary) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Theme.textPrimary)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        val ui = state
        if (ui == null) {
            Column(modifier = Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.Center) {
                Text("Loading...", color = Theme.textSecondary, fontFamily = GoogleSans, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            return@Scaffold
        }

        val isFinishable = ui.score.outcome is MatchOutcome.Completed
        val serverName = ui.allParticipants.firstOrNull { it.first == ui.score.currentServerPlayerId }?.second ?: "—"

        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                Box(modifier = Modifier.padding(vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(SmoothCorner(8.dp))
                            .border(1.dp, Theme.cardBorder, SmoothCorner(8.dp))
                            .clickable { serverMenuOpen = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Image(
                            painter = painterResource(LocalCourtTheme.current.staticTennisBall),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Serving: $serverName",
                            fontFamily = GoogleSans,
                            fontSize = 13.sp,
                            color = Theme.textPrimary,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Theme.textPrimary, modifier = Modifier.height(16.dp))
                    }
                    DropdownMenu(expanded = serverMenuOpen, onDismissRequest = { serverMenuOpen = false }) {
                        ui.allParticipants.forEach { (id, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { viewModel.setServer(id); serverMenuOpen = false })
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ScoreHalf(
                        names = ui.sideANames,
                        games = ui.score.gamesA,
                        point = ui.score.gameDisplay.pointsA,
                        note = ui.score.gameDisplay.note?.takeIf { it == DeuceNote.SUDDEN_DEATH || ui.score.pointsA > ui.score.pointsB },
                        isLit = ui.lastScoredSide == Side.A,
                        tapEnabled = !isFinishable,
                        // Undo always removes the single last event regardless of which
                        // side's button is tapped — both stay clickable from either side.
                        undoEnabled = ui.hasHistory,
                        onTap = { viewModel.recordPoint(Side.A) },
                        onUndo = { viewModel.undoLastPoint() },
                        modifier = Modifier.weight(1f)
                    )
                    ScoreHalf(
                        names = ui.sideBNames,
                        games = ui.score.gamesB,
                        point = ui.score.gameDisplay.pointsB,
                        note = ui.score.gameDisplay.note?.takeIf { it == DeuceNote.SUDDEN_DEATH || ui.score.pointsB > ui.score.pointsA },
                        isLit = ui.lastScoredSide == Side.B,
                        tapEnabled = !isFinishable,
                        undoEnabled = ui.hasHistory,
                        onTap = { viewModel.recordPoint(Side.B) },
                        onUndo = { viewModel.undoLastPoint() },
                        modifier = Modifier.weight(1f)
                    )
                }

                SoundEffectRow(
                    selectedIndex = if (showSfxSelection) soundFxIndex else null,
                    onPlay = { viewModel.playSoundEffect(it) }
                )

            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            ) {
                BottomActionButton("End match", filled = false, enabled = true, modifier = Modifier.weight(1f)) { showEndDialog = true }
                BottomActionButton("Finish match", filled = true, enabled = isFinishable, modifier = Modifier.weight(1f)) { showFinishDialog = true }
            }
        }
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("Finish match?") },
            text = {
                MixioDialogInterceptor()
                Text("Confirm the final score and winner before completing this match.")
            },
            confirmButton = { TextButton(onClick = { showFinishDialog = false; viewModel.finish(onFinished) }) { Text("Finish match") } },
            dismissButton = { TextButton(onClick = { showFinishDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEndDialog) {
        EndMatchDialog(
            onClose = { showEndDialog = false },
            onEnterScore = { showEndDialog = false; showScoreDialog = true },
            onAbandon = { showEndDialog = false; abandonFromEnd = true; showAbandonDialog = true }
        )
    }

    val scoring = state
    if (showScoreDialog && scoring != null) {
        com.matchpoint.app.ui.common.FinalScoreDialog(
            sideANames = scoring.sideANames,
            sideBNames = scoring.sideBNames,
            initialA = scoring.score.gamesA,
            initialB = scoring.score.gamesB,
            onDismiss = { showScoreDialog = false },
            onConfirm = { a, b -> showScoreDialog = false; viewModel.finishWithScore(a, b, onFinished) }
        )
    }

    if (showAbandonDialog) {
        AlertDialog(
            onDismissRequest = { showAbandonDialog = false; abandonFromEnd = false },
            title = { Text("Abandon this match?") },
            text = {
                MixioDialogInterceptor()
                Text("This match won't count toward the leaderboard, wins, or losses. The next match in the queue will move up to Live Match.")
            },
            confirmButton = { TextButton(onClick = { showAbandonDialog = false; abandonFromEnd = false; viewModel.abandon(onAbandoned) }) { Text("Abandon Match", color = Theme.danger) } },
            dismissButton = { TextButton(onClick = { showAbandonDialog = false; if (abandonFromEnd) showEndDialog = true; abandonFromEnd = false }) { Text(if (abandonFromEnd) "Cancel" else "Keep Playing") } }
        )
    }
}

@Composable
private fun ScoreHalf(
    names: List<String>,
    games: Int,
    point: PointDisplay,
    note: DeuceNote?,
    isLit: Boolean,
    tapEnabled: Boolean,
    undoEnabled: Boolean,
    onTap: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(SmoothCorner(Theme.cornerRadius))
            .background(if (isLit) Theme.accent.copy(alpha = 0.1f) else Theme.cardFill)
            .border(if (isLit) 2.dp else 1.dp, if (isLit) Theme.accent else Theme.cardBorder, SmoothCorner(Theme.cornerRadius))
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(enabled = tapEnabled, onClick = onTap),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(names.joinToString("\n"), style = themeTitle(16.sp), color = Theme.textPrimary, textAlign = TextAlign.Center)
                Text("$games", style = themeTitle(22.sp), color = Theme.textSecondary, modifier = Modifier.padding(top = 8.dp))
                Text(pointLabel(point), style = themeScore(56.sp), color = Theme.accent, modifier = Modifier.padding(top = 8.dp))
            }
            // Overlaid (not in the column) so showing it never shifts the score.
            note?.let {
                Text(
                    it.label.uppercase(),
                    fontFamily = GoogleSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = Theme.accent,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                )
            }
        }
        HorizontalDivider(color = Theme.cardBorder)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = undoEnabled, onClick = onUndo)
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                tint = if (undoEnabled) Theme.textSecondary else Theme.textSecondary.copy(alpha = 0.35f)
            )
        }
    }
}

/** How many chip rows are visible before "Show all" is needed — keeps the score court, not
 * this list, the dominant element on screen, matching iOS's `collapsedSoundEffectLines`. */
private const val CollapsedSoundEffectCount = 6

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundEffectRow(selectedIndex: Int?, onPlay: (String) -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    val visible = if (showAll) SoundEffects else SoundEffects.take(CollapsedSoundEffectCount)

    // The remote can step the selection past the collapsed rows; reveal it so it's visible.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex != null && selectedIndex >= CollapsedSoundEffectCount) showAll = true
    }

    Column(modifier = Modifier.padding(top = 16.dp, bottom = 16.dp)) {
        Text(
            "SOUND FX",
            fontFamily = GoogleSans,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            color = Theme.textSecondary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visible.forEach { effect ->
                SoundReactionChip(
                    title = effect.title,
                    selected = selectedIndex != null && SoundEffects[selectedIndex] == effect,
                    onClick = { onPlay(effect.filename) }
                )
            }
        }
        Row(
            modifier = Modifier
                .padding(top = 8.dp)
                .clickable { showAll = !showAll },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(if (showAll) "Hide" else "Show all", fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Theme.accent)
            Icon(
                if (showAll) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = Theme.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun SoundReactionChip(title: String, selected: Boolean, onClick: () -> Unit) {
    var flashed by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Text(
        title,
        fontFamily = GoogleSans,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 13.sp,
        color = if (flashed) Theme.accentText else Theme.textPrimary,
        modifier = Modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (flashed) Theme.accent else Theme.cardFill)
            .border(
                if (selected) 2.dp else 1.dp,
                if (flashed || selected) Theme.accent else Theme.cardBorder,
                androidx.compose.foundation.shape.CircleShape
            )
            .clickable {
                onClick()
                flashed = true
                scope.launch {
                    kotlinx.coroutines.delay(200)
                    flashed = false
                }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
}

private fun pointLabel(point: PointDisplay): String = when (point) {
    PointDisplay.LOVE -> "0"
    PointDisplay.FIFTEEN -> "15"
    PointDisplay.THIRTY -> "30"
    PointDisplay.FORTY -> "40"
    PointDisplay.ADVANTAGE -> "Ad"
}

@Composable
private fun MixioDialogInterceptor() {
    val view = LocalView.current
    SideEffect { (view.parent as? DialogWindowProvider)?.window?.interceptMixioRemote() }
}

/** The Sound FX offered on the watch: all of them, in the same order as on the phone. The watch
 * has [WATCH_SOUND_FX_SLOTS] slots (see live.js on the watch). */
private const val WATCH_SOUND_FX_SLOTS = 24
private val WatchSoundEffects = SoundEffects.take(WATCH_SOUND_FX_SLOTS)

private fun MatchState.toWatchEvent() = WatchEvent.ScoreUpdate(
    gamesA, gamesB, gameDisplay.pointsA, gameDisplay.pointsB,
    (outcome as? MatchOutcome.Completed)?.winner
)

/** "End match" choices: enter the final score, abandon, or close. Spec: match-point-end-match-dialog-spec.md. */
@Composable
private fun EndMatchDialog(onClose: () -> Unit, onEnterScore: () -> Unit, onAbandon: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MixioDialogInterceptor()
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(androidx.compose.ui.graphics.lerp(Theme.backgroundBottom, Color.White, 0.1f))
                .padding(24.dp)
        ) {
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd).size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFFC6C5CE))
                }
            }
            Image(
                painter = painterResource(R.drawable.end_match_illustration),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Text("End this match?", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(12.dp))
            Text(
                "Enter the final score or abandon this match without recording a result.",
                fontSize = 14.sp, color = Color(0xFFC6C5CE)
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                BottomActionButton("Abandon match", filled = false, enabled = true, danger = true, modifier = Modifier.weight(1f), onClick = onAbandon)
                BottomActionButton("Enter final score", filled = true, enabled = true, modifier = Modifier.weight(1f), onClick = onEnterScore)
            }
        }
    }
}

/** Same-size pair for the sticky bottom bar (Ghost/Primary differ slightly in height and type size). */
@Composable
private fun BottomActionButton(text: String, filled: Boolean, enabled: Boolean, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val shape = SmoothCorner(14.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .then(
                if (filled) Modifier.background(if (enabled) Theme.accent else Theme.accent.copy(alpha = 0.35f))
                else Modifier.border(1.5.dp, if (danger) Theme.danger else Theme.cardBorder, shape)
            )
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(text, style = themeTitle(16.sp), color = if (filled) Theme.accentText else if (danger) Theme.danger else Theme.textPrimary)
    }
}
