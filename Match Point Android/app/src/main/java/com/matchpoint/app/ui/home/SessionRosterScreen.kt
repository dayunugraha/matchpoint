package com.matchpoint.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import com.matchpoint.app.ui.theme.SmoothCorner
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.matchpoint.app.domain.SessionPlayerState
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.theme.GlassCard
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.Theme
import com.matchpoint.app.ui.theme.themeTitle
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionRosterScreen(
    repository: SessionRepository,
    sessionId: UUID,
    onBack: () -> Unit
) {
    val viewModel: SessionRosterViewModel = viewModel(factory = SessionRosterViewModel.Factory(repository, sessionId))
    val state by viewModel.uiState.collectAsState()
    var newName by remember { mutableStateOf("") }
    var pendingRemoval by remember { mutableStateOf<Pair<com.matchpoint.app.data.SessionPlayerEntity, Int>?>(null) }

    pendingRemoval?.let { (sp, draftCount) ->
        val name = state.roster.firstOrNull { it.sessionPlayer.id == sp.id }?.name ?: "this player"
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Remove $name?") },
            text = {
                Text(
                    if (draftCount > 0) "$name will be removed from this mabar. Draft matches that include them will be emptied and need to be re-generated."
                    else "$name will be removed from this mabar."
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.remove(sp); pendingRemoval = null }) { Text("Remove", color = Theme.danger) } },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Cancel") } }
        )
    }

    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<UUID>()) }
    if (picking) {
        androidx.activity.compose.BackHandler { picking = false }
        com.matchpoint.app.ui.home.PlayerPickerStep(
            players = state.unregisteredRosterPlayers,
            selected = picked,
            onToggle = { id -> picked = if (id in picked) picked - id else picked + id },
            onAddNew = { n -> viewModel.addRosterPlayer(n) { id -> picked = picked + id } },
            onBack = { picking = false },
            required = null,
            canCreate = picked.isNotEmpty(),
            onCreate = { viewModel.addPlayers(picked); picking = false },
            title = "Add players",
            caption = "Pick who else is joining. They are added as Not ready, so mark them Ready on Home when they arrive.",
            actionLabel = { n -> if (n > 0) "Add $n ${if (n == 1) "player" else "players"}" else "Add players" },
            modifier = Modifier.fillMaxSize().statusBarsPadding()
        )
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Add/remove players", style = themeTitle(18.sp), color = Theme.textPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Theme.textPrimary) }
                },
                actions = {
                    TextButton(onClick = onBack) { Text("Done", color = Theme.accent) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState())) {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("IN THIS MABAR (${state.roster.size})", fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Theme.textSecondary)
                Text(
                    "+ Add players", fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Theme.accent,
                    modifier = Modifier.clip(SmoothCorner(8.dp)).clickable { picked = emptySet(); picking = true }.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (state.roster.isEmpty()) {
                Text("No players yet. Tap + Add players.", fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary)
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        state.roster.forEachIndexed { index, rp ->
                            val locked = rp.sessionPlayer.playerId in state.lockedPlayerIds || rp.sessionPlayer.matchesPlayed > 0
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rp.name, fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Theme.textPrimary)
                                    Text(
                                        if (rp.sessionPlayer.state == SessionPlayerState.PLAYING) "Playing" else if (locked) "Already played" else stateLabel(rp.sessionPlayer.state),
                                        fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary
                                    )
                                }
                                if (!locked) IconButton(onClick = { viewModel.draftMatchCount(rp.sessionPlayer) { n -> pendingRemoval = rp.sessionPlayer to n } }) {
                                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove ${rp.name}", tint = Theme.danger)
                                }
                            }
                            if (index < state.roster.size - 1) HorizontalDivider(color = Theme.cardBorder)
                        }
                    }
                }
            }
        }
    }
}

private fun stateLabel(state: SessionPlayerState): String = when (state) {
    SessionPlayerState.REGISTERED -> "Not ready"
    SessionPlayerState.AVAILABLE -> "Ready"
    SessionPlayerState.PLAYING -> "Playing"
    SessionPlayerState.WAITING -> "Waiting"
}
