package com.matchpoint.app.ui.update

import com.matchpoint.app.ui.theme.PrimaryButton
import androidx.compose.material.icons.outlined.ArrowCircleUp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matchpoint.app.backend.UpdateState
import com.matchpoint.app.ui.theme.GoogleSans
import com.matchpoint.app.ui.theme.SmoothCorner
import com.matchpoint.app.ui.theme.Theme

/**
 * Non-mandatory update notice: on Home with a close badge ([onClose]), in Settings without one.
 */
@Composable
fun UpdateNotice(
    update: UpdateState.UpdateAvailable,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .clip(SmoothCorner(20.dp))
                .background(Theme.cardFill)
                .padding(16.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.matchpoint.app.ui.theme.LocalCourtTheme.current.updateIcon),
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Hey, there's an update", fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Theme.textPrimary)
                Text("A fresh update is ready. Let's go!", fontFamily = GoogleSans, fontSize = 12.sp, color = Theme.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
            Text(
                "Update",
                fontFamily = GoogleSans, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Theme.accentText,
                modifier = Modifier
                    .clip(SmoothCorner(10.dp))
                    .background(Theme.accent)
                    .clickable(onClickLabel = "Update to ${update.versionName}", onClick = onUpdate)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        if (onClose != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.lerp(Theme.backgroundTop, androidx.compose.ui.graphics.Color.White, 0.12f))
                    .clickable(onClick = onClose)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Theme.textSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** The Settings version: always there until updated, with the release notes. */
@Composable
fun UpdateCard(update: UpdateState.UpdateAvailable, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(SmoothCorner(20.dp))
            .background(Theme.cardFill)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowCircleUp, contentDescription = null, tint = Theme.accent, modifier = Modifier.size(22.dp))
            Text("What's new in Match Point", fontFamily = GoogleSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Theme.textPrimary, modifier = Modifier.padding(start = 10.dp))
        }
        Text("Here's what's new in this update:", fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary, modifier = Modifier.padding(top = 12.dp))
        update.releaseNotes?.lines()?.filter { it.isNotBlank() }?.forEach { line ->
            Text("– " + line.trim().removePrefix("-").trim(), fontFamily = GoogleSans, fontSize = 13.sp, color = Theme.textSecondary, modifier = Modifier.padding(top = 8.dp))
        }
        PrimaryButton(text = "Update", modifier = Modifier.padding(top = 14.dp), onClick = onUpdate)
    }
}
