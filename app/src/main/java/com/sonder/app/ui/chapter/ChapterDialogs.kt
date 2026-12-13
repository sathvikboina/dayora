package com.sonder.app.ui.chapter

import com.sonder.app.ui.theme.SonderTheme
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.sonder.app.chapter.ChapterAnalytics
import com.sonder.app.chapter.ChapterDetailState
import com.sonder.app.chapter.MindShareItem
import com.sonder.app.chapter.MindTrend
import com.sonder.app.chapter.MoodSlice
import com.sonder.app.chapter.PolaritySelection
import com.sonder.app.chapter.PulseSegment
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.mood.Mood
import com.sonder.app.ui.components.MomentPhotoStrip
import com.sonder.app.ui.components.PhotoThumbnail
import com.sonder.app.ui.components.PhotoViewerDialog
import com.sonder.app.ui.components.ViewerPhoto
import com.sonder.app.ui.components.moodTileBrush
import com.sonder.app.ui.components.wash
import com.sonder.app.util.AudioNoteManager
import com.sonder.app.util.DateDisplayFormatter
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.ui.tooling.preview.Preview

@Composable
internal fun VaultPinDialog(
    onDismiss: () -> Unit,
    onUnlock: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open the private part") },
        text = {
            Column {
                Text("Enter the vault PIN to see Rain Room and Unsent Moments in this Chapter.")
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it
                        error = null
                    },
                    label = { Text("Vault PIN") },
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (!onUnlock(pin)) error = "That PIN didn't match."
            }) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun PinPolarityDialog(
    onDismiss: () -> Unit,
    onHigh: () -> Unit,
    onLow: () -> Unit,
    onAnchor: () -> Unit,
    onAutomatic: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pin this Moment") },
        text = {
            Column {
                Text("Give this Moment a place in the Chapter's shape.")
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onHigh) { Text("Pin as Chapter High") }
                TextButton(onClick = onLow) { Text("Pin as Chapter Low") }
                TextButton(onClick = onAnchor) { Text("Pin as the Anchor") }
                TextButton(onClick = onAutomatic) { Text("Use automatic polarity") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun EditChapterDialog(
    chapter: ChapterEntity,
    onDismiss: () -> Unit,
    onSave: (ChapterEntity) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember { mutableStateOf(chapter.title) }
    var color by remember { mutableStateOf(chapter.colorHex) }
    var pattern by remember { mutableStateOf(chapter.patternStyle) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit chapter") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text("Accent", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("8A7A66", "5E7D69", "B4702A", "566784", "A45A6E").forEach { hex ->
                        FilterChip(
                            selected = color == hex,
                            onClick = { color = hex },
                            label = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(
                                            Color(android.graphics.Color.parseColor("#$hex")),
                                            RoundedCornerShape(8.dp)
                                        )
                                )
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Underline pattern", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ChapterEntity.PATTERN_SOLID to "Solid",
                        ChapterEntity.PATTERN_DASHED to "Dashed",
                        ChapterEntity.PATTERN_DOTTED to "Dotted"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = pattern == value,
                            onClick = { pattern = value },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete chapter", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            chapter.copy(
                                title = title.trim(),
                                colorHex = color,
                                patternStyle = pattern
                            )
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this chapter?") },
            text = { Text("The Moments stay in your vault; only the frame is removed.") },
            confirmButton = {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
            }
        )
    }
}

@Composable
internal fun MissingChapter(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("This chapter is no longer here.", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onBack) { Text("Go back") }
    }
}

@Composable
internal fun SectionLabel(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f)
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MutedText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f)
    )
}

internal fun highlighted(text: String, term: String?) = buildAnnotatedString {
    if (term.isNullOrBlank()) {
        append(text)
        return@buildAnnotatedString
    }
    val source = text.lowercase()
    val target = term.lowercase()
    var index = source.indexOf(target)
    var cursor = 0
    while (index >= 0) {
        append(text.substring(cursor, index))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(text.substring(index, index + target.length))
        }
        cursor = index + target.length
        index = source.indexOf(target, cursor)
    }
    append(text.substring(cursor))
}

internal fun timeLabel(moment: MomentEntity): String {
    val zone = runCatching { ZoneId.of(moment.timezoneId) }.getOrDefault(ZoneId.systemDefault())
    val time = Instant.ofEpochMilli(moment.createdAt).atZone(zone).toLocalTime()
    return "%02d:%02d".format(time.hour, time.minute)
}

internal fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

internal fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Preview(showBackground = true)
@Composable
private fun SectionLabelPreview() {
    SonderTheme {
        SectionLabel(
            title = "Chapter Pulse",
            subtitle = "Mood & moment cadence"
        )
    }
}
