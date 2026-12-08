package com.sonder.app.ui.chapter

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

private enum class StreamMode(val label: String) { ALL("All"), ARTIFACTS("Artifacts"), PRIVATE("Private") }

/**
 * One Chapter, read as a living thing: a mood pulse you can tap, a ceiling and
 * floor you can pin, its own recurring Sparks, and the Moments underneath.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ChapterDetailScreen(
    chapterId: Long,
    details: ChapterDetailState?,
    dayMoods: Map<String, List<Mood>>,
    photosByMoment: Map<Long, List<MomentPhotoEntity>>,
    vaultPinConfigured: Boolean,
    vaultUnlocked: Boolean,
    onBack: () -> Unit,
    onEditMoment: (MomentEntity) -> Unit,
    onEditChapter: (ChapterEntity) -> Unit,
    onCloseChapter: (ChapterEntity) -> Unit,
    onDeleteChapter: (ChapterEntity) -> Unit,
    onSetChapterCover: (ChapterEntity, Uri) -> Unit,
    onShareChapterRecap: (ChapterEntity) -> Unit,
    onUnlockVault: (String) -> Boolean,
    onPinPolarity: (Long, Long?, Long?) -> Unit,
    onClearPolarity: (Long) -> Unit
) {
    if (details == null) {
        MissingChapter(onBack)
        return
    }
    val chapter = details.chapter
    val context = LocalContext.current
    val audio = remember { AudioNoteManager(context) }
    var mode by remember(chapterId) { mutableStateOf(StreamMode.ALL) }
    var pulseFilter by remember(chapterId) { mutableStateOf<PulseSegment?>(null) }
    var sparkFilter by remember(chapterId) { mutableStateOf<MindShareItem?>(null) }
    var pinTarget by remember { mutableStateOf<MomentEntity?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var showPinGate by remember { mutableStateOf(false) }
    var viewingCover by remember { mutableStateOf(false) }
    var photoViewerIndex by remember { mutableStateOf<Int?>(null) }
    var playingFile by remember { mutableStateOf<String?>(null) }
    var playbackPosition by remember { mutableLongStateOf(0L) }
    var playbackDuration by remember { mutableLongStateOf(0L) }

    val activity = remember(context) { context.findActivity() }
    val privateVisible = mode == StreamMode.PRIVATE && vaultUnlocked
    DisposableEffect(privateVisible, activity) {
        val window = activity?.window
        if (privateVisible) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (privateVisible) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    DisposableEffect(Unit) { onDispose { audio.release() } }

    val coverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onSetChapterCover(chapter, uri) }

    LaunchedEffect(playingFile) {
        while (playingFile != null) {
            if (!audio.isPlaying()) {
                playingFile = null
                playbackPosition = 0L
                break
            }
            playbackPosition = audio.playbackPositionMs().toLong()
            playbackDuration = audio.playbackDurationMs().toLong()
            delay(200)
        }
    }

    val chapterPhotos = details.visibleMoments.flatMap { photosByMoment[it.id].orEmpty() }
    val filteredMoments = details.visibleMoments.filter { moment ->
        val pulseOk = pulseFilter?.let {
            moment.localDate >= it.startIso && moment.localDate <= it.endIso
        } ?: true
        val sparkOk = sparkFilter?.let { moment.id in it.momentIds } ?: true
        pulseOk && sparkOk
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(14.dp))
            ChapterHeader(
                chapter = chapter,
                coverPhoto = chapter.coverPhotoUri,
                onBack = onBack,
                onEdit = { showEdit = true },
                onClose = { onCloseChapter(chapter) },
                onRecap = { onShareChapterRecap(chapter) },
                onCover = {
                    coverPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onViewCover = { viewingCover = true }
            )
        }

        item {
            SectionLabel("PULSE", "Tap a segment to narrow the stream.")
            PulseStrip(
                segments = details.pulse,
                scale = details.pulseScale,
                selected = pulseFilter,
                onSelect = { segment ->
                    pulseFilter = if (pulseFilter == segment) null else segment
                }
            )
        }

        item {
            SectionLabel(
                "POLARITY",
                when {
                    details.polarity.manual -> "Pinned by you. Long-press a Moment to change it."
                    details.polarity.isAnchor -> "One honest anchor, not a forced pair."
                    else -> "The Chapter's ceiling and floor."
                }
            )
            PolarityBlock(
                polarity = details.polarity,
                moodsByDate = dayMoods,
                onOpen = onEditMoment
            )
        }

        item {
            SectionLabel(
                "MIND SHARE",
                if (details.mindShare.isEmpty()) {
                    "Sparks and recurring words will gather here."
                } else {
                    "Sparks and words that keep returning in this Chapter."
                }
            )
            if (details.mindShare.isEmpty()) {
                MutedText("No repeated Sparks here yet.")
            } else {
                MindShareStrip(
                    items = details.mindShare,
                    selected = sparkFilter,
                    onSelect = { item ->
                        sparkFilter = if (sparkFilter?.normalized == item.normalized) null else item
                    }
                )
            }
        }

        item {
            MoodRatioBlock(ratio = details.moodRatio, quietLine = details.quiet.line())
        }

        if (pulseFilter != null || sparkFilter != null) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pulseFilter?.let { pulse ->
                        FilterChip(
                            selected = true,
                            onClick = { pulseFilter = null },
                            label = {
                                Text(
                                    "Pulse · ${pulse.label}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                    sparkFilter?.let { spark ->
                        FilterChip(
                            selected = true,
                            onClick = { sparkFilter = null },
                            label = {
                                Text(
                                    "Spark · ${spark.name}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StreamMode.entries.forEach { entry ->
                    if (entry == StreamMode.PRIVATE && details.privateMoments.isEmpty()) return@forEach
                    FilterChip(
                        selected = mode == entry,
                        onClick = { mode = entry },
                        label = {
                            Text(
                                when (entry) {
                                    StreamMode.PRIVATE ->
                                        "Private · ${details.privateMoments.size}"
                                    else -> entry.label
                                },
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }

        when (mode) {
            StreamMode.ALL -> {
                if (filteredMoments.isEmpty()) {
                    item { MutedText("No Moments match these lenses.") }
                } else {
                    items(filteredMoments.size, key = { filteredMoments[it].id }) { index ->
                        val moment = filteredMoments[index]
                        MomentStreamCard(
                            moment = moment,
                            moods = dayMoods[moment.localDate].orEmpty(),
                            highlight = sparkFilter?.name,
                            photos = photosByMoment[moment.id].orEmpty(),
                            onClick = { onEditMoment(moment) },
                            onLongClick = { pinTarget = moment }
                        )
                    }
                }
            }

            StreamMode.ARTIFACTS -> {
                if (chapterPhotos.isEmpty() && details.quiet.voiceCount == 0) {
                    item { MutedText("No photos or voice notes in this Chapter yet.") }
                }
                if (chapterPhotos.isNotEmpty()) {
                    item { SectionLabel("PHOTOS", "${chapterPhotos.size} kept here.") }
                    chapterPhotos.chunked(3).forEach { rowPhotos ->
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowPhotos.forEach { photo ->
                                    val index = chapterPhotos.indexOf(photo)
                                    PhotoThumbnail(
                                        fileName = photo.fileName,
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f),
                                        maxDimension = 420,
                                        onClick = { photoViewerIndex = index }
                                    )
                                }
                                repeat(3 - rowPhotos.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                val voiceMoments = details.visibleMoments.filter { it.audioFileName != null }
                if (voiceMoments.isNotEmpty()) {
                    item { SectionLabel("VOICE NOTES", "${voiceMoments.size} to listen to.") }
                    items(voiceMoments.size, key = { "voice-${voiceMoments[it].id}" }) { index ->
                        val moment = voiceMoments[index]
                        VoiceNoteRow(
                            moment = moment,
                            isPlaying = playingFile == moment.audioFileName,
                            positionMs = if (playingFile == moment.audioFileName) playbackPosition else 0L,
                            durationMs = if (playingFile == moment.audioFileName && playbackDuration > 0) {
                                playbackDuration
                            } else {
                                moment.audioDurationMs ?: 0L
                            },
                            onToggle = {
                                val file = moment.audioFileName ?: return@VoiceNoteRow
                                if (playingFile == file) {
                                    audio.stopPlayback()
                                    playingFile = null
                                } else {
                                    playbackPosition = 0L
                                    playbackDuration = moment.audioDurationMs ?: 0L
                                    playingFile = file
                                    audio.play(file) {
                                        playingFile = null
                                        playbackPosition = 0L
                                    }
                                }
                            },
                            onSeek = { fraction ->
                                val duration = (if (playbackDuration > 0) playbackDuration
                                else moment.audioDurationMs ?: 0L)
                                val target = (duration * fraction).toInt()
                                audio.seekPlaybackTo(target)
                                playbackPosition = target.toLong()
                            }
                        )
                    }
                }
            }

            StreamMode.PRIVATE -> {
                if (vaultPinConfigured && !vaultUnlocked) {
                    item {
                        PrivateGate(count = details.privateMoments.size) { showPinGate = true }
                    }
                } else if (details.privateMoments.isEmpty()) {
                    item { MutedText("Nothing private in this Chapter.") }
                } else {
                    items(details.privateMoments.size, key = { "private-${details.privateMoments[it].id}" }) { index ->
                        val moment = details.privateMoments[index]
                        MomentStreamCard(
                            moment = moment,
                            moods = dayMoods[moment.localDate].orEmpty(),
                            highlight = null,
                            photos = photosByMoment[moment.id].orEmpty(),
                            onClick = { onEditMoment(moment) },
                            onLongClick = { pinTarget = moment }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(30.dp)) }
    }

    photoViewerIndex?.let { index ->
        PhotoViewerDialog(
            photos = chapterPhotos.map { ViewerPhoto(fileName = it.fileName, caption = it.caption) },
            initialIndex = index,
            onDismiss = { photoViewerIndex = null }
        )
    }
    if (viewingCover) {
        PhotoViewerDialog(
            photos = listOf(ViewerPhoto(fileName = chapter.coverPhotoUri)),
            initialIndex = 0,
            onDismiss = { viewingCover = false }
        )
    }

    if (showEdit) {
        EditChapterDialog(
            chapter = chapter,
            onDismiss = { showEdit = false },
            onSave = {
                showEdit = false
                onEditChapter(it)
            },
            onDelete = {
                showEdit = false
                onDeleteChapter(chapter)
            }
        )
    }

    pinTarget?.let { moment ->
        PinPolarityDialog(
            onDismiss = { pinTarget = null },
            onHigh = {
                val low = details.polarity.low?.id
                pinTarget = null
                onPinPolarity(chapter.id, moment.id, low)
            },
            onLow = {
                val high = details.polarity.high?.id
                pinTarget = null
                onPinPolarity(chapter.id, high, moment.id)
            },
            onAnchor = {
                pinTarget = null
                onPinPolarity(chapter.id, moment.id, moment.id)
            },
            onAutomatic = {
                pinTarget = null
                onClearPolarity(chapter.id)
            }
        )
    }

    if (showPinGate) {
        VaultPinDialog(
            onDismiss = { showPinGate = false },
            onUnlock = { pin ->
                val ok = onUnlockVault(pin)
                if (ok) showPinGate = false
                ok
            }
        )
    }
}

@Composable
private fun ChapterHeader(
    chapter: ChapterEntity,
    coverPhoto: String?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onClose: () -> Unit,
    onRecap: () -> Unit,
    onCover: () -> Unit,
    onViewCover: () -> Unit
) {
    val accent = runCatching {
        Color(android.graphics.Color.parseColor("#${chapter.colorHex}"))
    }.getOrDefault(Color(0xFF8A7A66))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    chapter.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${DateDisplayFormatter.isoToDisplayString(chapter.startDate)} → " +
                        (chapter.endDate?.let { DateDisplayFormatter.isoToDisplayString(it) }
                            ?: "ongoing"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .background(accent.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    if (chapter.endDate == null) "ACTIVE" else "CLOSED",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent
                )
            }
        }
        if (coverPhoto != null) {
            PhotoThumbnail(
                fileName = coverPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                maxDimension = 1200,
                onClick = onViewCover
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            OutlinedButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Edit", maxLines = 1)
            }
            if (chapter.endDate == null) {
                OutlinedButton(onClick = onClose) { Text("Close chapter", maxLines = 1) }
            }
            OutlinedButton(onClick = onRecap) { Text("Recap", maxLines = 1) }
            OutlinedButton(onClick = onCover) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(if (coverPhoto == null) "Cover" else "Change cover", maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PulseStrip(
    segments: List<PulseSegment>,
    scale: com.sonder.app.chapter.PulseScale,
    selected: PulseSegment?,
    onSelect: (PulseSegment) -> Unit
) {
    if (segments.isEmpty()) {
        MutedText("The Chapter has no span yet.")
        return
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val maxCount = segments.maxOf { it.momentCount }.coerceAtLeast(1)
    Column {
        Text(
            when (scale) {
                com.sonder.app.chapter.PulseScale.DAY -> "One segment = one day"
                com.sonder.app.chapter.PulseScale.WEEK -> "One segment = one week"
                com.sonder.app.chapter.PulseScale.MONTH -> "One segment = one month"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            segments.forEach { segment ->
                val isSelected = selected == segment
                val shape = RoundedCornerShape(4.dp)
                val ratio = segment.momentCount.toFloat() / maxCount
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .combinedClickable(
                            onClick = { onSelect(segment) },
                            onLongClick = { onSelect(segment) }
                        ),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(
                                if (segment.silent) 0.42f else (0.30f + ratio * 0.70f)
                                    .coerceIn(0.30f, 1f)
                            )
                            .alpha(if (segment.silent) 0.75f else 0.55f + ratio * 0.45f)
                            .then(
                                if (segment.silent) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.28f),
                                        shape = shape
                                    )
                                } else {
                                    val brush = segment.moods.take(2)
                                        .takeIf { it.isNotEmpty() }
                                        ?.let { moodTileBrush(it, dark) }
                                    if (brush != null) {
                                        Modifier.background(
                                            brush,
                                            shape
                                        )
                                    } else {
                                        Modifier.background(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            shape
                                        )
                                    }
                                }
                            )
                            .then(
                                if (isSelected) Modifier.border(
                                    2.dp,
                                    MaterialTheme.colorScheme.primary,
                                    shape
                                ) else Modifier
                            )
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                segments.first().startIso.let { DateDisplayFormatter.isoToDisplayString(it) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                segments.last().endIso.let { DateDisplayFormatter.isoToDisplayString(it) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PolarityBlock(
    polarity: PolaritySelection,
    moodsByDate: Map<String, List<Mood>>,
    onOpen: (MomentEntity) -> Unit
) {
    when {
        polarity.anchor != null -> {
            PolarityCard(
                label = if (polarity.manual) "ANCHOR · PINNED" else "ANCHOR",
                moment = polarity.anchor,
                mood = moodsByDate[polarity.anchor.localDate].orEmpty(),
                onClick = { onOpen(polarity.anchor) }
            )
        }
        polarity.high != null && polarity.low != null -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    PolarityCard(
                        label = "HIGH",
                        moment = polarity.high,
                        mood = moodsByDate[polarity.high.localDate].orEmpty(),
                        onClick = { onOpen(polarity.high) }
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    PolarityCard(
                        label = "LOW",
                        moment = polarity.low,
                        mood = moodsByDate[polarity.low.localDate].orEmpty(),
                        onClick = { onOpen(polarity.low) }
                    )
                }
            }
        }
        else -> MutedText("Add a few more Moments and the Chapter's shape will appear.")
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PolarityCard(
    label: String,
    moment: MomentEntity,
    mood: List<Mood>,
    onClick: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val brush = mood.take(2).takeIf { it.isNotEmpty() }?.let { moodTileBrush(it, dark) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = mood.firstOrNull()?.wash(dark)?.copy(alpha = 0.32f)
                ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                moment.bodyText?.takeIf { it.isNotBlank() }
                    ?: if (moment.audioFileName != null) "A voice note" else "A quiet Moment",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "${DateDisplayFormatter.isoToDisplayString(moment.localDate)} · ${timeLabel(moment)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MindShareStrip(
    items: List<MindShareItem>,
    selected: MindShareItem?,
    onSelect: (MindShareItem) -> Unit
) {
    val maxCount = items.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEach { item ->
            FilterChip(
                selected = selected?.normalized == item.normalized,
                onClick = { onSelect(item) },
                modifier = Modifier.widthIn(max = 230.dp),
                leadingIcon = {
                    if (item.trend != MindTrend.NONE) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                    RoundedCornerShape(3.dp)
                                )
                        )
                    } else {
                        Text(
                            MomentTagEntity.kindLabel(item.kind).take(1),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                label = {
                    val trend = when (item.trend) {
                        MindTrend.EARLY -> "early"
                        MindTrend.LATE -> "late"
                        MindTrend.CONSTANT -> "all along"
                        MindTrend.NONE -> null
                    }
                    Text(
                        buildString {
                            append(item.name)
                            append(" · ")
                            append(item.count)
                            if (trend != null) {
                                append(" · ")
                                append(trend)
                            }
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (item.count >= maxCount - 1 && item.count > 1) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        }
                    )
                }
            )
        }
    }
}

@Composable
private fun MoodRatioBlock(ratio: List<MoodSlice>, quietLine: String) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (ratio.isEmpty()) {
            MutedText("No mood marks in this Chapter.")
        } else {
            Text(
                "MOOD RATIO",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp)),
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                ratio.forEach { slice ->
                    Box(
                        modifier = Modifier
                            .weight(slice.fraction.coerceAtLeast(0.005f))
                            .fillMaxHeight()
                            .background(slice.mood.wash(dark), RoundedCornerShape(5.dp))
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ratio.forEach { slice ->
                    Text(
                        "${slice.mood.label} ${(slice.fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f),
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            quietLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.54f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MomentStreamCard(
    moment: MomentEntity,
    moods: List<Mood>,
    highlight: String?,
    photos: List<MomentPhotoEntity>,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val brush = moods.take(2).takeIf { it.isNotEmpty() }?.let { moodTileBrush(it, dark) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                brush ?: androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    )
                ),
                RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val text = moment.bodyText?.takeIf { it.isNotBlank() }
                ?: if (moment.audioFileName != null) "A voice note" else "A quiet Moment"
            Text(
                text = highlighted(text, highlight),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                listOfNotNull(
                    DateDisplayFormatter.isoToDisplayString(moment.localDate),
                    timeLabel(moment),
                    "Rain".takeIf { moment.isRainRoom },
                    "Unsent".takeIf { moment.isUnsent },
                    "Voice".takeIf { moment.audioFileName != null }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (photos.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                MomentPhotoStrip(photos = photos, thumbSize = 44)
            }
        }
    }
}

@Composable
private fun VoiceNoteRow(
    moment: MomentEntity,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggle: () -> Unit,
    onSeek: (Float) -> Unit
) {
    val duration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggle) {
                Icon(
                    if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice note" else "Play voice note"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    DateDisplayFormatter.isoToDisplayString(moment.localDate) + " · " + timeLabel(moment),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Slider(
                    value = fraction,
                    onValueChange = onSeek,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                formatDuration(if (isPlaying) positionMs else durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PrivateGate(count: Int, onUnlock: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null)
            Spacer(modifier = Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("$count Rain Room / Unsent", fontWeight = FontWeight.SemiBold)
                Text(
                    "This part of the Chapter stays hidden until you unlock it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                )
            }
            TextButton(onClick = onUnlock) { Text("Unlock") }
        }
    }
}

@Composable
private fun VaultPinDialog(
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
private fun PinPolarityDialog(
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
private fun EditChapterDialog(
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
private fun MissingChapter(onBack: () -> Unit) {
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
private fun SectionLabel(title: String, subtitle: String) {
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
private fun MutedText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f)
    )
}

private fun highlighted(text: String, term: String?) = buildAnnotatedString {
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

private fun timeLabel(moment: MomentEntity): String {
    val zone = runCatching { ZoneId.of(moment.timezoneId) }.getOrDefault(ZoneId.systemDefault())
    val time = Instant.ofEpochMilli(moment.createdAt).atZone(zone).toLocalTime()
    return "%02d:%02d".format(time.hour, time.minute)
}

private fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

private fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
