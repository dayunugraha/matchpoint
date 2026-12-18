package com.matchpoint.app.ui.match

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.CircleShape
import com.matchpoint.app.ui.theme.SmoothCorner
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.matchpoint.app.domain.Side
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.Theme
import com.matchpoint.app.ui.theme.themeTitle
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SelectPlayersScreen(
    repository: SessionRepository,
    matchId: UUID,
    initialSide: String,
    onSaved: () -> Unit,
    onBack: () -> Unit
) {
    val viewModel: SelectPlayersViewModel = viewModel(factory = SelectPlayersViewModel.Factory(repository, matchId, initialSide))
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Player Selection", style = themeTitle(18.sp), color = Theme.textPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Theme.textPrimary)
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.save(onSaved) }, enabled = state.canSave) {
                        Text("Save", color = if (state.canSave) Theme.accent else Theme.textSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            Text(
                "Side A: ${state.sideACount}/${state.requiredPerSide} · Side B: ${state.sideBCount}/${state.requiredPerSide}",
                fontFamily = GoogleSans,
                fontSize = 13.sp,
                color = Theme.textPrimary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            if (state.players.isEmpty()) {
                Text("No players in this mabar yet. Add them from Manage Players.", fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Text("Tap a ready player to assign a side. Ready status is set on Home.", fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                LazyColumn {
                    items(state.players, key = { it.id }) { player ->
                        PlayerRow(
                            player = player,
                            onClick = { viewModel.togglePlayer(player.id) }
                        )
                        HorizontalDivider(color = Theme.cardBorder)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerRow(player: SelectablePlayer, onClick: () -> Unit) {
    val assigned = player.side != null
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = player.ready || assigned, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (assigned) Theme.accent.copy(alpha = 0.16f) else Color.Transparent)
                .border(1.dp, if (assigned) Theme.accent else Theme.cardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (assigned) Text(player.side!!.name, fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Theme.accent)
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                player.name,
                fontFamily = GoogleSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = if (!player.ready) Theme.textSecondary else if (assigned) Theme.accent else Theme.textPrimary
            )
            Text(if (player.onCourt) "Playing now" else if (player.ready) "Ready" else "Not ready", fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary)
        }
    }
}
