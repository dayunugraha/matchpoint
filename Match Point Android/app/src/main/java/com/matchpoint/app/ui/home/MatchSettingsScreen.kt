package com.matchpoint.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import com.matchpoint.app.ui.theme.ThemedSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.matchpoint.app.repository.SessionRepository
import com.matchpoint.app.ui.theme.GlassCard
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.Theme
import com.matchpoint.app.ui.theme.themeTitle
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchSettingsScreen(
    repository: SessionRepository,
    matchId: UUID,
    onBack: () -> Unit
) {
    val viewModel: MatchSettingsViewModel = viewModel(factory = MatchSettingsViewModel.Factory(repository, matchId))
    val state by viewModel.uiState.collectAsState()
    val session by androidx.compose.runtime.produceState<com.matchpoint.app.data.SessionEntity?>(null, state.match?.sessionId) {
        state.match?.sessionId?.let { id -> repository.observeSession(id).collect { value = it } }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var editing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Match Settings", style = themeTitle(18.sp), color = Theme.textPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Theme.textPrimary) }
                },
                actions = {
                    TextButton(onClick = { viewModel.save(onBack) }) { Text("Done", color = Theme.accent) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            session?.let { s ->
                Text("MABAR", fontFamily = GoogleSans, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 11.sp, color = Theme.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                GlassCard(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp).clickable { editing = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.name, fontFamily = GoogleSans, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 16.sp, color = Theme.textPrimary)
                            Text(java.text.DateFormat.getDateInstance().format(java.util.Date(s.date)), fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary)
                            if (s.startTime != null && s.endTime != null) {
                                val timeFmt = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
                                Text("${timeFmt.format(java.util.Date(s.startTime))} – ${timeFmt.format(java.util.Date(s.endTime))}", fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary)
                            }
                        }
                        Icon(Icons.Default.Edit, contentDescription = "Edit mabar", tint = Theme.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (editing) com.matchpoint.app.ui.common.EditSessionDetailsDialog(
                    initialName = s.name,
                    initialDate = s.date,
                    initialStartTime = s.startTime,
                    initialEndTime = s.endTime,
                    onDismiss = { editing = false },
                    onSave = { name, date, start, end ->
                        scope.launch { repository.updateSessionDetails(s, name, date, start, end) }
                        editing = false
                    }
                )
            }
            Text("SCORING AT 40–40", fontFamily = GoogleSans, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 11.sp, color = Theme.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                com.matchpoint.app.ui.common.DeuceModePicker(selected = state.deuceMode, onSelect = { viewModel.setDeuceMode(it) })
            }
        }
    }
}
