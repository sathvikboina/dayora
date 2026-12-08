package com.sonder.app.ui.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.chapter.ChapterAnalytics
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.mood.Mood
import com.sonder.app.spark.RecurrenceSuggester
import com.sonder.app.spark.SparkContext
import com.sonder.app.spark.SparkText
import com.sonder.app.util.AudioNoteManager
import com.sonder.app.util.DateDisplayFormatter
import com.sonder.app.util.PhotoVaultManager
import com.sonder.app.ui.components.MoodBar
import com.sonder.app.ui.components.PhotoThumbnail
import com.sonder.app.ui.components.PhotoViewerDialog
import com.sonder.app.ui.components.ViewerPhoto
import com.sonder.app.ui.components.wash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class PhotoSlot(
    val fileName: String? = null,
    val uriString: String? = null,
    val caption: String = ""
)

data class PhotoDraft(
    val fileName: String? = null,
    val uriString: String? = null,
    val caption: String = ""
)

data class CaptureDraft(
    val date: LocalDate,
    val bodyText: String,
    val moods: List<Mood> = emptyList(),
    val weatherScore: Float?,
    val countAsGood: Boolean,
    val sparks: Set<String>,
    /** Kind per normalized Spark string, so a badge you changed is kept. */
    val sparkKinds: Map<String, String> = emptyMap(),
    val isUnsent: Boolean,
    val audioFileName: String?,
    val audioDurationMs: Long?,
    val photos: List<PhotoDraft> = emptyList(),
    /**
     * Chapters the user kept this Moment in. Null means the sheet had no
     * Chapter section (for example a sealed envelope), so memberships are left
     * untouched.
     */
    val chapterIds: Set<Long>? = null,
    val sealUntilDate: LocalDate? = null,
    val sealHint: String? = null
)

/**
 * The Capture sheet carries a discrete mood bar: one mood, or two blended in
 * tap order. The full-height ambient gradient follows the selection, and the
 * text field keeps its own vertical scroll without losing cursor selection.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaptureSheet(
    date: LocalDate,
    existing: MomentEntity?,
    existingSparks: Set<String> = emptySet(),
    existingTags: List<MomentTagEntity> = emptyList(),
    existingPhotos: List<MomentPhotoEntity> = emptyList(),
    sparkContext: SparkContext = SparkContext(),
    initialMoods: List<Mood> = emptyList(),
    chapters: List<ChapterEntity> = emptyList(),
    chapterOverrides: List<MomentChapterOverrideEntity> = emptyList(),
    forceRainRoom: Boolean = false,
    forceUnsent: Boolean = false,
    showSwipeHint: Boolean = false,
    onSwipeHintConsumed: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (CaptureDraft) -> Unit,
    onDismissNoticed: (String, String) -> Unit = { _, _ -> },
    onRenameSpark: (String, String, String?) -> Unit = { _, _, _ -> },
    onDelete: ((MomentEntity) -> Unit)? = null,
    onLetGo: ((MomentEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val audio = remember { AudioNoteManager(context) }
    var photoSlots by remember {
        mutableStateOf(existingPhotos.map { PhotoSlot(fileName = it.fileName, caption = it.caption.orEmpty()) })
    }
    var captionTarget by remember { mutableStateOf<Int?>(null) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    val audioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) audio.startRecording() }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && photoSlots.size < PhotoVaultManager.MAX_PHOTOS_PER_MOMENT) {
            photoSlots = photoSlots + PhotoSlot(uriString = uri.toString())
            captionTarget = photoSlots.lastIndex
        }
    }

    // Camera capture uses the system camera app, so Sonder needs no CAMERA
    // permission and no camera preview code of its own. The shot is copied into
    // the vault immediately, then the cache file is removed.
    val cameraScope = rememberCoroutineScope()
    // The name survives recreation (low memory in the camera app) so a shot is
    // never lost just because the capture sheet was recreated on return.
    var pendingCameraName by rememberSaveable { mutableStateOf<String?>(null) }
    // TakePicture() does not grant the camera app write access to the output
    // URI itself; without the explicit grant many camera apps fail with a
    // SecurityException and return "cancelled".
    val cameraContract = remember {
        object : ActivityResultContract<Uri, Boolean>() {
            override fun createIntent(context: Context, input: Uri): Intent =
                Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, input)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

            override fun parseResult(resultCode: Int, intent: Intent?): Boolean =
                resultCode == Activity.RESULT_OK
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(cameraContract) { success ->
        val name = pendingCameraName
        pendingCameraName = null
        val file = name?.let { File(File(context.cacheDir, "camera"), it) }
        if (!success || file == null || file.length() == 0L) {
            file?.delete()
        } else {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            cameraScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    val name = PhotoVaultManager(context).copyFromUri(uri)
                    file.delete()
                    name
                }
                if (saved != null &&
                    photoSlots.size < PhotoVaultManager.MAX_PHOTOS_PER_MOMENT
                ) {
                    photoSlots = photoSlots + PhotoSlot(fileName = saved)
                    captionTarget = photoSlots.lastIndex
                }
            }
        }
    }
    fun launchCamera() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val name = "${UUID.randomUUID()}.jpg"
        val file = File(dir, name)
        pendingCameraName = name
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        runCatching { cameraLauncher.launch(uri) }.onFailure {
            pendingCameraName = null
            file.delete()
        }
    }

    DisposableEffect(Unit) {
        onDispose { audio.release() }
    }

    val fallbackMood = Mood.fromScore(
        existing?.weatherScore ?: if (existing?.isRainRoom == true || forceRainRoom) -0.8f else null
    )
    var selectedMoods by remember {
        mutableStateOf(
            if (initialMoods.isNotEmpty()) initialMoods.take(2)
            else listOfNotNull(fallbackMood)
        )
    }
    var userChoseMood by remember { mutableStateOf(initialMoods.isNotEmpty()) }
    val isoDate = DateDisplayFormatter.toStorageIso(date)
    val todayIso = DateDisplayFormatter.toStorageIso(LocalDate.now())
    val initialChapterIds = remember(existing?.id, chapters, chapterOverrides, isoDate) {
        val overrides = chapterOverrides
            .filter { it.momentId == existing?.id }
            .associate { it.chapterId to it.isIncluded }
        chapters.filter { chapter ->
            overrides[chapter.id] ?: ChapterAnalytics.covers(chapter, isoDate, todayIso)
        }.mapTo(LinkedHashSet()) { it.id }
    }
    var selectedChapterIds by remember(existing?.id, chapters, isoDate) {
        mutableStateOf<Set<Long>>(initialChapterIds)
    }
    var bodyField by remember { mutableStateOf(TextFieldValue(existing?.bodyText.orEmpty())) }
    val bodyText = bodyField.text
    var selectedSparks by remember { mutableStateOf(existingSparks) }
    var sparkQuery by remember { mutableStateOf("") }
    var sparkKinds by remember {
        mutableStateOf(
            sparkContext.kindByNormalized + existingTags.associate {
                it.normalizedName to it.tagType
            }
        )
    }
    var editingSpark by remember { mutableStateOf<String?>(null) }
    var countAsGood by remember {
        mutableStateOf(existing?.countsAsGood ?: selectedMoods.contains(Mood.BRIGHT))
    }
    var isUnsent by remember { mutableStateOf(existing?.isUnsent ?: forceUnsent) }
    var audioFileName by remember { mutableStateOf(existing?.audioFileName) }
    var audioDurationMs by remember { mutableStateOf(existing?.audioDurationMs) }
    var recording by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var playbackMs by remember { mutableStateOf(0) }
    var playbackDurationMs by remember { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showLetGoConfirm by remember { mutableStateOf(false) }
    var showSealDialog by remember { mutableStateOf(false) }

    val weatherScore = Mood.scoreOf(selectedMoods)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val topTarget = when {
        selectedMoods.isEmpty() -> surface
        else -> {
            val mood = selectedMoods.first()
            lerp(surface, mood.wash(dark), if (mood == Mood.ORDINARY) 0.22f else 0.46f)
        }
    }
    val bottomTarget = when {
        selectedMoods.isEmpty() -> surfaceVariant
        selectedMoods.size == 1 -> {
            val mood = selectedMoods.first()
            lerp(surfaceVariant, mood.wash(dark), if (mood == Mood.ORDINARY) 0.30f else 0.60f)
        }
        else -> lerp(surfaceVariant, selectedMoods[1].wash(dark), 0.60f)
    }
    val topColor by animateColorAsState(
        targetValue = topTarget,
        animationSpec = tween(650),
        label = "mood_ambient_top"
    )
    val bottomColor by animateColorAsState(
        targetValue = bottomTarget,
        animationSpec = tween(650),
        label = "mood_ambient_bottom"
    )
    val onCanvas = MaterialTheme.colorScheme.onSurface

    LaunchedEffect(recording, paused) {
        while (recording && !paused) {
            recordSeconds = (audio.elapsedMs() / 1000L).toInt().coerceIn(0, 90)
            delay(250)
        }
    }

    LaunchedEffect(playing, audioFileName) {
        if (playing) {
            playbackDurationMs = audio.playbackDurationMs()
            while (playing) {
                playbackMs = audio.playbackPositionMs()
                if (playbackDurationMs <= 0) playbackDurationMs = audio.playbackDurationMs()
                delay(200)
            }
        } else {
            playbackMs = 0
        }
    }

    fun addSpark(raw: String) {
        val clean = raw.trim()
        if (clean.isBlank()) return
        val normalized = SparkText.normalize(clean)
        if (normalized.isBlank()) return
        if (selectedSparks.none { SparkText.normalize(it) == normalized }) {
            selectedSparks = selectedSparks + clean
        }
        if (sparkKinds[normalized] == null) {
            sparkKinds = sparkKinds + (
                normalized to (sparkContext.kindByNormalized[normalized]
                    ?: MomentTagEntity.TAG_TYPE_SPARK)
            )
        }
        sparkQuery = ""
    }

    // Recurrence is computed from saved Moments only; nothing is guessed from
    // capitalization and no observation is stored before you keep it.
    val suggestions = remember(bodyText, selectedSparks, sparkContext, existing?.id) {
        val known = selectedSparks.mapTo(HashSet()) { SparkText.normalize(it) }
        RecurrenceSuggester().suggest(
            text = bodyText,
            corpus = sparkContext.corpus,
            currentMomentId = existing?.id,
            known = known,
            dismissed = sparkContext.dismissed
        )
    }

    fun startRecording() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        audioFileName?.let { audio.deleteAudio(it) }
        audioFileName = null
        audioDurationMs = null
        if (audio.startRecording() != null) {
            recording = true
            paused = false
            recordSeconds = 0
        }
    }

    fun stopRecording() {
        val (name, duration) = audio.stopRecording()
        recording = false
        paused = false
        if (name != null) {
            audioFileName = name
            audioDurationMs = duration
        }
    }

    fun toggleMood(mood: Mood) {
        if (!userChoseMood) {
            userChoseMood = true
            if (showSwipeHint) onSwipeHintConsumed()
        }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        selectedMoods = when {
            mood == Mood.UNCLEAR ->
                if (selectedMoods == listOf(Mood.UNCLEAR)) emptyList() else listOf(Mood.UNCLEAR)
            selectedMoods.contains(Mood.UNCLEAR) -> listOf(mood)
            selectedMoods.contains(mood) -> selectedMoods.filterNot { it == mood }
            selectedMoods.size < 2 -> selectedMoods + mood
            // Keep the newest pair, preserving tap order for the diagonal split.
            else -> selectedMoods.drop(1) + mood
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 30.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                existing != null -> "This moment"
                                forceRainRoom -> "Something heavy"
                                else -> "A moment from today"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = onCanvas
                        )
                        Text(
                            text = DateDisplayFormatter.toDisplayString(date),
                            style = MaterialTheme.typography.bodyMedium,
                            color = onCanvas.copy(alpha = 0.65f)
                        )
                    }
                    IconButton(onClick = { showSealDialog = true }) {
                        Icon(
                            Icons.Outlined.MailOutline,
                            contentDescription = "Seal as an Open When envelope",
                            tint = onCanvas.copy(alpha = 0.75f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                // Discrete "4 + Blend" mood bar: tap one, tap a second to blend.
                MoodBar(
                    selected = selectedMoods,
                    onToggle = ::toggleMood,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = when {
                        userChoseMood && selectedMoods.isNotEmpty() ->
                            "You chose: " + selectedMoods.joinToString(" + ") { it.label }
                        selectedMoods.isEmpty() ->
                            "No mood chosen — that is a complete answer."
                        else ->
                            "A mood is waiting from this day. Change it or leave it."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = onCanvas.copy(alpha = 0.92f)
                )
                if (showSwipeHint) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "Tap a mood — tap a second to blend. The last pill is for days words don't fit.",
                        style = MaterialTheme.typography.labelSmall,
                        color = onCanvas.copy(alpha = 0.62f)
                    )
                }
                if (chapters.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "CHAPTERS",
                        style = MaterialTheme.typography.labelSmall,
                        color = onCanvas.copy(alpha = 0.58f)
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        chapters.forEach { chapter ->
                            val active = ChapterAnalytics.covers(chapter, isoDate, todayIso)
                            FilterChip(
                                selected = chapter.id in selectedChapterIds,
                                onClick = {
                                    selectedChapterIds = if (chapter.id in selectedChapterIds) {
                                        selectedChapterIds - chapter.id
                                    } else {
                                        selectedChapterIds + chapter.id
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (active) chapter.title else "${chapter.title} · pin",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.widthIn(max = 230.dp)
                            )
                        }
                    }
                    Text(
                        "Leave only the Chapters this Moment belongs to.",
                        style = MaterialTheme.typography.labelSmall,
                        color = onCanvas.copy(alpha = 0.55f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Text body
            OutlinedTextField(
                value = bodyField,
                onValueChange = { bodyField = it },
                placeholder = {
                    Text(
                        if (isUnsent) "What you will never send…" else "Let it out, however it comes…",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = surface.copy(alpha = 0.94f),
                    unfocusedContainerColor = surface.copy(alpha = 0.86f)
                ),
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 12
            )

            // Selecting a word is enough to make it a Spark.
            val selectedText = bodyField.selection
                .takeIf { !it.collapsed && it.end <= bodyField.text.length }
                ?.let { bodyField.text.substring(it.min, it.max).trim() }
                .orEmpty()
            if (selectedText.isNotEmpty() && selectedText.length <= 48) {
                Spacer(modifier = Modifier.height(6.dp))
                AssistChip(
                    onClick = {
                        addSpark(selectedText)
                        bodyField = bodyField.copy(
                            selection = TextRange(bodyField.selection.end)
                        )
                    },
                    label = { Text("＋ Make “$selectedText” a Spark") }
                )
            }

            // Audio note
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (recording) {
                    IconButton(onClick = { stopRecording() }) {
                        Icon(Icons.Outlined.Stop, contentDescription = "Stop recording")
                    }
                    IconButton(onClick = {
                        if (paused) {
                            audio.resumeRecording()
                            paused = false
                        } else {
                            audio.pauseRecording()
                            paused = true
                            recordSeconds = (audio.elapsedMs() / 1000L).toInt().coerceIn(0, 90)
                        }
                    }) {
                        Icon(
                            if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            contentDescription = if (paused) "Resume recording" else "Pause recording"
                        )
                    }
                    Text(
                        text = (if (paused) "Paused · " else "") +
                            "%d:%02d / 1:30".format(recordSeconds / 60, recordSeconds % 60),
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    IconButton(onClick = { startRecording() }) {
                        Icon(Icons.Outlined.Mic, contentDescription = "Record a voice note")
                    }
                    if (audioFileName != null) {
                        Text(
                            text = "Voice note · %d s".format((audioDurationMs ?: 0L) / 1000L),
                            style = MaterialTheme.typography.labelSmall
                        )
                        IconButton(onClick = {
                            if (playing) {
                                audio.stopPlayback()
                                playing = false
                            } else {
                                playing = true
                                audio.play(audioFileName!!) { playing = false }
                            }
                        }) {
                            Icon(
                                if (playing) Icons.Outlined.VolumeOff else Icons.Outlined.PlayArrow,
                                contentDescription = if (playing) "Stop playback" else "Play voice note"
                            )
                        }
                        TextButton(onClick = {
                            audio.stopPlayback()
                            playing = false
                            audioFileName?.let { audio.deleteAudio(it) }
                            audioFileName = null
                            audioDurationMs = null
                            playbackMs = 0
                        }) { Text("Remove") }
                    } else {
                        Text(
                            text = "Voice note (up to 90s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                }
            }

            if (playing && audioFileName != null) {
                val total = playbackDurationMs.coerceAtLeast(1)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "%d:%02d".format(
                            (playbackMs / 1000) / 60,
                            (playbackMs / 1000) % 60
                        ),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = (playbackMs.coerceIn(0, total)).toFloat(),
                        onValueChange = {
                            playbackMs = it.toInt()
                            audio.seekPlaybackTo(it.toInt())
                        },
                        valueRange = 0f..total.toFloat(),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Text(
                        text = "%d:%02d".format((total / 1000) / 60, (total / 1000) % 60),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // Photos (optional, up to 3)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PHOTOS · UP TO 3",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.weight(1f)
                )
                if (photoSlots.size < PhotoVaultManager.MAX_PHOTOS_PER_MOMENT) {
                    TextButton(onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }) {
                        Icon(
                            Icons.Outlined.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Library")
                    }
                    IconButton(onClick = { launchCamera() }) {
                        Icon(
                            Icons.Outlined.PhotoCamera,
                            contentDescription = "Take a photo",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            if (photoSlots.isEmpty()) {
                Text(
                    text = "A picture, and a few words about it. Entirely optional.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    photoSlots.forEachIndexed { index, slot ->
                        Column(modifier = Modifier.width(96.dp)) {
                            Box {
                                PhotoThumbnail(
                                    uriString = slot.uriString,
                                    fileName = slot.fileName,
                                    modifier = Modifier
                                        .size(width = 96.dp, height = 84.dp),
                                    maxDimension = 320,
                                    onClick = { viewerIndex = index }
                                )
                                IconButton(
                                    onClick = {
                                        photoSlots = photoSlots.filterIndexed { i, _ -> i != index }
                                    },
                                    modifier = Modifier.align(Alignment.TopEnd).size(26.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = "Remove photo",
                                        modifier = Modifier.size(16.dp),
                                        tint = Color.White
                                    )
                                }
                            }
                            TextButton(
                                onClick = { captionTarget = index },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = slot.caption.ifBlank { "Add a note" },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            // Sparks
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "WHO OR WHAT WAS IN IT?",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            val chips = (defaultSparks + existingTags.map { it.tagName }).distinct()
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                chips.forEach { spark ->
                    val selected = selectedSparks.any {
                        SparkText.normalize(it) == SparkText.normalize(spark)
                    }
                    val kind = sparkKinds[SparkText.normalize(spark)]
                        ?: MomentTagEntity.TAG_TYPE_SPARK
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (selected) {
                                editingSpark = selectedSparks.firstOrNull {
                                    SparkText.normalize(it) == SparkText.normalize(spark)
                                } ?: spark
                            } else {
                                addSpark(spark)
                            }
                        },
                        label = {
                            Text(
                                if (kind == MomentTagEntity.TAG_TYPE_SPARK) spark
                                else "$spark · ${MomentTagEntity.kindLabel(kind)}"
                            )
                        }
                    )
                }
            }
            Text(
                text = "Tap a chosen Spark to rename it, change its badge, or remove it here.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = sparkQuery,
                onValueChange = { sparkQuery = it.take(40) },
                label = { Text("Add someone or something") },
                placeholder = { Text("Start typing — your tags autocomplete") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            val autocomplete = remember(sparkQuery, existingTags, selectedSparks) {
                val query = sparkQuery.trim()
                if (query.isEmpty()) {
                    emptyList()
                } else {
                    (existingTags.map { it.tagName } + defaultSparks)
                        .distinct()
                        .filter { it.contains(query, ignoreCase = true) && it !in selectedSparks }
                        .take(5)
                }
            }
            if (autocomplete.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    autocomplete.forEach { suggestion ->
                        AssistChip(
                            onClick = { addSpark(suggestion) },
                            label = { Text(suggestion) }
                        )
                    }
                }
            } else if (sparkQuery.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                AssistChip(
                    onClick = { addSpark(sparkQuery) },
                    label = { Text("Add “${sparkQuery.trim()}”") }
                )
            }

            if (suggestions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "WE NOTICED · THIS KEEPS COMING BACK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = { addSpark(suggestion.text) },
                            label = {
                                Text(
                                    "${suggestion.text} · ${suggestion.momentCount} moments"
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Never suggest ${suggestion.text}",
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable {
                                            onDismissNoticed(
                                                suggestion.normalized,
                                                suggestion.text
                                            )
                                        }
                                )
                            }
                        )
                    }
                }
            }

            // Count + unsent
            Spacer(modifier = Modifier.height(16.dp))
            ToggleRow(
                title = "Count this as a good moment",
                subtitle = if (selectedMoods.contains(Mood.HEAVY)) "Heavy moments rest quietly in the Rain Room." else null,
                checked = countAsGood && !isUnsent,
                enabled = !isUnsent,
                onCheckedChange = { countAsGood = it }
            )
            ToggleRow(
                title = "Keep unsent",
                subtitle = "Private drawer — excluded from Home, counts and Threads.",
                checked = isUnsent,
                enabled = true,
                onCheckedChange = {
                    isUnsent = it
                    if (it) countAsGood = false
                }
            )

            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (existing != null && onDelete != null) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (existing != null && existing.isRainRoom && onLetGo != null &&
                    !existing.bodyText.isNullOrBlank()
                ) {
                    TextButton(onClick = { showLetGoConfirm = true }) { Text("Let it go") }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                Button(
                    onClick = {
                        if (recording) stopRecording()
                        val trimmed = bodyText.trim()
                        val hasVoice = audioFileName != null
                        if (trimmed.isBlank() && !hasVoice && selectedSparks.isEmpty()) return@Button
                        audio.stopPlayback()
                        onSave(
                            CaptureDraft(
                                date = date,
                                bodyText = trimmed,
                                moods = selectedMoods,
                                weatherScore = weatherScore,
                                countAsGood = countAsGood && !isUnsent,
                                sparks = selectedSparks,
                                sparkKinds = sparkKinds,
                                isUnsent = isUnsent,
                                audioFileName = audioFileName,
                                audioDurationMs = audioDurationMs,
                                photos = photoSlots.map {
                                    PhotoDraft(it.fileName, it.uriString, it.caption)
                                },
                                chapterIds = if (chapters.isNotEmpty()) selectedChapterIds else null
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        if (existing != null) "Update" else "Save",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this moment?") },
            text = { Text("This memory will be removed from your vault.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete?.invoke(existing)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Keep") }
            }
        )
    }

    if (showLetGoConfirm && existing != null) {
        AlertDialog(
            onDismissRequest = { showLetGoConfirm = false },
            title = { Text("Let this go?") },
            text = {
                Text(
                    "The words and any voice note will be cleared. Only the date " +
                        "and its quiet mark remain."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLetGoConfirm = false
                    onLetGo?.invoke(existing)
                }) { Text("Let it go") }
            },
            dismissButton = {
                TextButton(onClick = { showLetGoConfirm = false }) { Text("Keep it") }
            }
        )
    }

    if (showSealDialog) {
        SealEnvelopeDialog(
            initialText = bodyText,
            onDismiss = { showSealDialog = false },
            onSeal = seal@{ unlockDate, hint ->
                if (bodyText.isBlank() && audioFileName == null) {
                    showSealDialog = false
                    return@seal
                }
                showSealDialog = false
                onSave(
                    CaptureDraft(
                        date = date,
                        bodyText = bodyText.trim(),
                        moods = selectedMoods,
                        weatherScore = weatherScore,
                        countAsGood = false,
                        sparks = selectedSparks,
                        sparkKinds = sparkKinds,
                        isUnsent = false,
                        audioFileName = audioFileName,
                        audioDurationMs = audioDurationMs,
                        photos = photoSlots.map {
                            PhotoDraft(it.fileName, it.uriString, it.caption)
                        },
                        sealUntilDate = unlockDate,
                        sealHint = hint
                    )
                )
            }
        )
    }

    captionTarget?.let { index ->
        if (index in photoSlots.indices) {
            PhotoCaptionDialog(
                initial = photoSlots[index].caption,
                onDismiss = { captionTarget = null },
                onSave = { caption ->
                    photoSlots = photoSlots.mapIndexed { i, slot ->
                        if (i == index) slot.copy(caption = caption) else slot
                    }
                    captionTarget = null
                }
            )
        }
    }

    viewerIndex?.let { index ->
        if (photoSlots.isNotEmpty()) {
            PhotoViewerDialog(
                photos = photoSlots.map {
                    ViewerPhoto(
                        uriString = it.uriString,
                        fileName = it.fileName,
                        caption = it.caption
                    )
                },
                initialIndex = index,
                onDismiss = { viewerIndex = null }
            )
        }
    }

    editingSpark?.let { spark ->
        val oldNormalized = SparkText.normalize(spark)
        SparkEditDialog(
            initialName = spark,
            initialKind = sparkKinds[oldNormalized] ?: MomentTagEntity.TAG_TYPE_SPARK,
            onDismiss = { editingSpark = null },
            onRemove = {
                selectedSparks = selectedSparks.filterTo(HashSet()) {
                    SparkText.normalize(it) != oldNormalized
                }
                sparkKinds = sparkKinds - oldNormalized
                editingSpark = null
            },
            onSave = { newName, kind ->
                val clean = newName.trim().ifBlank { spark }
                val newNormalized = SparkText.normalize(clean)
                if (newNormalized != oldNormalized) {
                    onRenameSpark(oldNormalized, clean, kind)
                }
                selectedSparks = selectedSparks.map {
                    if (SparkText.normalize(it) == oldNormalized) clean else it
                }.distinctBy { SparkText.normalize(it) }.toSet()
                sparkKinds = sparkKinds - oldNormalized + (newNormalized to kind)
                editingSpark = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SparkEditDialog(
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
private fun PhotoCaptionDialog(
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
private fun ToggleRow(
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
private fun SealEnvelopeDialog(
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


