package com.sonder.app.ui.threads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonder.app.data.local.entity.EmergentDayWeather
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.ui.ThreadSummary
import com.sonder.app.ui.components.DayWeatherMarker
import com.sonder.app.ui.components.ScreenHeader
import com.sonder.app.util.DateDisplayFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreadsScreen(
    threads: List<ThreadSummary>,
    noticedThreads: List<ThreadSummary>,
    allMoments: List<MomentEntity>,
    initialFilterNormalized: String?,
    searchMatches: List<MomentEntity>,
    onSearch: (String) -> Unit,
    onRenameSpark: (String, String, String?) -> Unit,
    onMergeSpark: (String, String) -> Unit,
    onSetSparkKind: (String, String) -> Unit,
    onConfirmNoticed: (ThreadSummary) -> Unit,
    onDismissNoticed: (ThreadSummary) -> Unit,
    onOpenMoment: (MomentEntity) -> Unit,
    onOpenSettings: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember(initialFilterNormalized) { mutableStateOf(initialFilterNormalized) }
    var renameTarget by remember { mutableStateOf<ThreadSummary?>(null) }
    var mergeTarget by remember { mutableStateOf<ThreadSummary?>(null) }
    var kindTarget by remember { mutableStateOf<ThreadSummary?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }

    val momentsById = remember(allMoments) { allMoments.associateBy { it.id } }
    val visible = threads.filter { filter == null || it.normalizedName == filter }
    val searching = query.isNotBlank()

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(18.dp))
            ScreenHeader(
                title = "Threads",
                subtitle = "The people and things that keep returning.",
                onSettings = onOpenSettings
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onSearch(it)
                },
                label = { Text("Search your moments and Sparks") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        if (searching) {
            item {
                Text(
                    if (searchMatches.isEmpty()) "NO MATCHES" else "MATCHES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                )
            }
            items(searchMatches.size) { index ->
                val moment = searchMatches[index]
                MomentCard(
                    moment = moment,
                    onClick = { onOpenMoment(moment) }
                )
            }
            if (searchMatches.isEmpty()) {
                item {
                    Text(
                        "Try a word you wrote, or a Spark you kept.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        }

        if (!searching && filter != null) {
            item {
                AssistChip(onClick = { filter = null }, label = { Text("Show all threads") })
            }
        }

        if (!searching && noticedThreads.isNotEmpty()) {
            item {
                Text(
                    "WE NOTICED · RECURRING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                )
            }
            items(noticedThreads.size) { index ->
                val thread = noticedThreads[index]
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            thread.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "In ${thread.count} separate moments · not a Spark yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { onConfirmNoticed(thread) }) {
                                Text("Keep as a Spark")
                            }
                            TextButton(onClick = { onDismissNoticed(thread) }) {
                                Text("Never suggest")
                            }
                            if (thread.momentIds.isNotEmpty()) {
                                TextButton(onClick = {
                                    momentsById[thread.momentIds.first()]?.let(onOpenMoment)
                                }) { Text("See latest") }
                            }
                        }
                    }
                }
            }
        }

        if (!searching) {
            item {
                Text(
                    "YOUR SPARKS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                )
            }
        }

        if (visible.isEmpty() && !searching) {
            item {
                Text(
                    "Sparks appear here once you keep them. Select a word while " +
                        "writing, or keep something we notice recurring.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            }
        }

        items(visible.size) { index ->
            val thread = visible[index]
            val isExpanded = expanded == thread.normalizedName
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expanded = if (isExpanded) null else thread.normalizedName
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                thread.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${thread.count} ${if (thread.count == 1) "moment" else "moments"} · " +
                                    "last ${DateDisplayFormatter.isoToDisplayString(thread.lastSeenIso)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                        Text(
                            MomentTagEntity.kindLabel(thread.tagType),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            modifier = Modifier
                                .clickable { kindTarget = thread }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }

                    if (isExpanded) {
                        Spacer(modifier = Modifier.height(8.dp))
                        thread.recentExcerpts.forEach { (date, excerpt) ->
                            Text(
                                "$date — $excerpt",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (thread.momentIds.isNotEmpty()) {
                                TextButton(onClick = {
                                    momentsById[thread.momentIds.first()]?.let(onOpenMoment)
                                }) { Text("Open latest") }
                            }
                            TextButton(onClick = { renameTarget = thread }) { Text("Rename") }
                            TextButton(onClick = { kindTarget = thread }) { Text("Badge") }
                            TextButton(onClick = { mergeTarget = thread }) { Text("Merge") }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(28.dp)) }
    }

    renameTarget?.let { thread ->
        RenameDialog(
            thread = thread,
            onDismiss = { renameTarget = null },
            onRename = { newName ->
                renameTarget = null
                onRenameSpark(thread.normalizedName, newName, thread.tagType)
            }
        )
    }

    mergeTarget?.let { thread ->
        MergeDialog(
            thread = thread,
            others = threads.filter { it.normalizedName != thread.normalizedName },
            onDismiss = { mergeTarget = null },
            onMerge = { target ->
                mergeTarget = null
                onMergeSpark(thread.normalizedName, target.normalizedName)
            }
        )
    }

    kindTarget?.let { thread ->
        KindDialog(
            thread = thread,
            onDismiss = { kindTarget = null },
            onPick = { kind ->
                kindTarget = null
                onSetSparkKind(thread.normalizedName, kind)
            }
        )
    }
}

@Composable
private fun MomentCard(moment: MomentEntity, onClick: () -> Unit) {
    val weather = EmergentDayWeather.derive(listOf(moment))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DayWeatherMarker(weather = weather, size = 22.dp)
        Spacer(modifier = Modifier.size(10.dp))
        Column {
            Text(
                moment.bodyText?.takeIf { it.isNotBlank() } ?: "Voice note",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2
            )
            Text(
                DateDisplayFormatter.isoToDisplayString(moment.localDate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun RenameDialog(
    thread: ThreadSummary,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember { mutableStateOf(thread.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename \"${thread.name}\"") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("New name") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "This changes the Spark in every moment it appears in. " +
                        "Renaming onto an existing Spark merges the two.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onRename(name.trim()) }
            ) { Text("Rename everywhere") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KindDialog(
    thread: ThreadSummary,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What is \"${thread.name}\"?") },
        text = {
            Column {
                Text(
                    "The badge is only a label. Changing it never splits the thread.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MomentTagEntity.kinds.forEach { kind ->
                        FilterChip(
                            selected = thread.tagType == kind,
                            onClick = { onPick(kind) },
                            label = { Text(MomentTagEntity.kindLabel(kind)) }
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun MergeDialog(
    thread: ThreadSummary,
    others: List<ThreadSummary>,
    onDismiss: () -> Unit,
    onMerge: (ThreadSummary) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge \"${thread.name}\" into…") },
        text = {
            Column {
                if (others.isEmpty()) {
                    Text("No other threads to merge into yet.")
                } else {
                    others.forEach { other ->
                        Text(
                            "${other.name} (${other.count})",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onMerge(other) }
                                .padding(vertical = 10.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
