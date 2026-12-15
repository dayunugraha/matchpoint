package com.matchpoint.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Games-score entry for ending a match by hand. Ties are allowed (draw); 0-0 is not. */
@Composable
fun FinalScoreDialog(
    sideANames: List<String>,
    sideBNames: List<String>,
    initialA: Int,
    initialB: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    var a by remember { mutableStateOf(initialA) }
    var b by remember { mutableStateOf(initialB) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Final score") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScoreStepper(sideANames.joinToString(" - "), a) { a = it }
                ScoreStepper(sideBNames.joinToString(" - "), b) { b = it }
                Text(
                    when {
                        a == 0 && b == 0 -> "Enter the games score."
                        a == b -> "Draw: counts as played, no win or loss."
                        else -> "Winner: ${(if (a > b) sideANames else sideBNames).joinToString(" - ")}"
                    },
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = { TextButton(enabled = a > 0 || b > 0, onClick = { onConfirm(a, b) }) { Text("Finish match") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ScoreStepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(value - 1) }, enabled = value > 0) {
            Icon(Icons.Default.Remove, contentDescription = "Less games for $label")
        }
        Text("$value", fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.width(32.dp))
        IconButton(onClick = { onChange(value + 1) }, enabled = value < 99) {
            Icon(Icons.Default.Add, contentDescription = "More games for $label")
        }
    }
}
