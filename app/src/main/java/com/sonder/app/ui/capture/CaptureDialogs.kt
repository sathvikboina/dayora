package com.sonder.app.ui.capture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sonder.app.spark.SparkDraft
import com.sonder.app.spark.SparkKind
import com.sonder.app.ui.theme.SonderTheme
import java.time.LocalDate

@Composable
internal fun SparkEditDialog(
    initialName: String,
    initialKind: String,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var kind by remember { mutableStateOf(initialKind) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("This Spark") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "What is it?",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MomentTagEntity.kinds.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(MomentTagEntity.kindLabel(option)) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    "The badge is just a label. One Spark is one thread, even if you change it.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = onRemove) {
                    Text("Remove from this moment", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, kind) }) { Text("Keep") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun PhotoCaptionDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var caption by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("A few words about this photo") },
        text = {
            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(160) },
                label = { Text("Note (optional)") },
                placeholder = { Text("The light on the terrace") },
                minLines = 2,
                maxLines = 4
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(caption.trim()) }) { Text("Keep note") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SealEnvelopeDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSeal: (LocalDate, String) -> Unit
) {
    var hint by remember { mutableStateOf("") }
    var showPicker by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = today.plusDays(30)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Seal until later") },
        text = {
            Column {
                Text(
                    "This moment stays unreadable until the date you choose. " +
                        "A quiet notification will appear that morning.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("A hint (optional)") },
                    placeholder = { Text("Open after finals") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7L, 30L, 90L).forEach { days ->
                        AssistChip(
                            onClick = { chosen = today.plusDays(days) },
                            label = { Text("+$days days") }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = { showPicker = true }) {
                    Text(
                        chosen?.let { "Open on ${DateDisplayFormatter.toDisplayString(it)}" }
                            ?: "Choose a date…"
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = chosen ?: Instant.ofEpochMilli(
                        pickerState.selectedDateMillis
                            ?: System.currentTimeMillis() + 30L * 86_400_000L
                    ).atZone(ZoneId.systemDefault()).toLocalDate()
                    onSeal(target, hint.trim())
                }
            ) { Text("Seal it") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        chosen = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                    }
                    showPicker = false
                }) { Text("Use date") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

private val defaultSparks = listOf(
    "Friends",
    "Family",
    "Myself",
    "Peace",
    "Good Food",
    "Small Win",
    "Outdoors",
    "Learning",
    "Just Felt Good"
)



@Preview(showBackground = true)
@Composable
private fun ToggleRowPreview() {
    SonderTheme {
        ToggleRow(
            title = "Keep in Rain Room",
            subtitle = "Private space, hidden from Home & Calendar",
            checked = true,
            onCheckedChange = {}
        )
    }
}
