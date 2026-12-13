package com.sonder.app.ui

import android.app.Application
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sonder.app.MainActivity
import com.sonder.app.R
import com.sonder.app.SonderApp
import com.sonder.app.data.local.SonderDatabase
import com.sonder.app.data.repository.DefaultVaultRepository
import com.sonder.app.data.repository.MomentRepository
import com.sonder.app.data.repository.RoomMomentRepository
import com.sonder.app.data.repository.VaultRepository
import com.sonder.app.chapter.ChapterAnalytics
import com.sonder.app.chapter.ChapterDetailState
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.DismissedSuggestionEntity
import com.sonder.app.data.local.entity.EmergentDayWeather
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import com.sonder.app.data.prefs.SonderPreferences
import com.sonder.app.data.prefs.SonderSettings
import com.sonder.app.data.prefs.ThemeMode
import com.sonder.app.mood.Mood
import com.sonder.app.spark.NoticedCorpus
import com.sonder.app.spark.RecurrenceSuggester
import com.sonder.app.spark.SparkContext
import com.sonder.app.spark.SparkText
import com.sonder.app.reminder.ReminderScheduler
import com.sonder.app.security.PinHasher
import com.sonder.app.ui.capture.CaptureDraft
import com.sonder.app.util.AudioNoteManager
import com.sonder.app.util.BackupManager
import com.sonder.app.util.ChapterRecap
import com.sonder.app.util.DateDisplayFormatter
import com.sonder.app.util.RecapCardRenderer
import com.sonder.app.util.PhotoVaultManager
import com.sonder.app.widget.SonderGlanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class Screen(val route: String, val label: String) {
    HOME("home", "Home"),
    CALENDAR("calendar", "Calendar"),
    THREADS("threads", "Threads"),
    RAIN_ROOM("rain_room", "Rain Room"),
    SETTINGS("settings", "Settings"),

    /** Not a bottom-nav destination; reached from a Chapter card or band. */
    CHAPTER_DETAIL("chapter_detail", "Chapter")
}

data class ThreadSummary(
    val name: String,
    val normalizedName: String,
    val tagType: String,
    val count: Int,
    val lastSeenIso: String,
    val recentExcerpts: List<Pair<String, String>>,
    val momentIds: List<Long>,
    /** False for a recurring "We noticed" observation that is not a Spark yet. */
    val isConfirmed: Boolean = true
)

/**
 * A "We noticed…" card. These are deliberately soft: nothing is written to the
 * user's memory until they tap confirm.
 */
data class Insight(
    val name: String,
    val detail: String,
    val tagType: String,
    val isEarly: Boolean = false
)

data class RestoreReport(
    val restored: Int,
    val chapters: Int,
    val envelopes: Int,
    val skipped: Int
)

data class SonderUiState(
    val goodDayCount: Int = 0,
    val totalMomentCount: Int = 0,
    val firstMomentDate: LocalDate? = null,
    val allMoments: List<MomentEntity> = emptyList(),
    val todayMoments: List<MomentEntity> = emptyList(),
    val yesterdayHasMoment: Boolean = false,
    val rainRoomMoments: List<MomentEntity> = emptyList(),
    val unsentMoments: List<MomentEntity> = emptyList(),
    val allTags: List<MomentTagEntity> = emptyList(),
    val photosByMoment: Map<Long, List<MomentPhotoEntity>> = emptyMap(),
    val dayMoods: Map<String, List<Mood>> = emptyMap(),
    val chapters: List<ChapterEntity> = emptyList(),
    val chapterOverrides: List<MomentChapterOverrideEntity> = emptyList(),
    val chapterDetails: Map<Long, ChapterDetailState> = emptyMap(),
    val envelopes: List<OpenWhenEnvelopeEntity> = emptyList(),
    val unlockedEnvelopes: List<OpenWhenEnvelopeEntity> = emptyList(),
    val threads: List<ThreadSummary> = emptyList(),
    val noticedThreads: List<ThreadSummary> = emptyList(),
    val insights: List<Insight> = emptyList(),
    val settings: SonderSettings = SonderSettings(),
    val showWelcomeBack: Boolean = false,
    val selectedDate: LocalDate = LocalDate.now(),
    val selectedDayMoments: List<MomentEntity> = emptyList(),
    val captureDate: LocalDate? = null,
    val captureExistingMoment: MomentEntity? = null,
    val captureForceRainRoom: Boolean = false,
    val statusMessage: String? = null,
    val searchMatches: List<MomentEntity> = emptyList(),
    val sparkContext: SparkContext = SparkContext(),
    val reReadMoment: MomentEntity? = null,
    val vaultUnlocked: Boolean = false,
    val vaultPinConfigured: Boolean = false
)

@OptIn(FlowPreview::class)
class SonderViewModel @JvmOverloads constructor(
    app: Application,
    private val momentRepo: MomentRepository = RoomMomentRepository(SonderDatabase.getInstance(app).momentDao()),
    private val vaultRepo: VaultRepository = DefaultVaultRepository(app),
    private val prefs: SonderPreferences = SonderPreferences(app)
) : AndroidViewModel(app) {

    private val dao = SonderDatabase.getInstance(app).momentDao()
    val audioManager = AudioNoteManager(app)
    val photoManager = PhotoVaultManager(app)

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _captureDate = MutableStateFlow<LocalDate?>(null)
    private val _captureExistingMoment = MutableStateFlow<MomentEntity?>(null)
    private val _captureForceRainRoom = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _searchMatches = MutableStateFlow<List<MomentEntity>>(emptyList())
    private val _showWelcomeBack = MutableStateFlow(false)
    private val _reReadMoment = MutableStateFlow<MomentEntity?>(null)
    private val _vaultUnlocked = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            val initial = prefs.settings.first()
            _vaultUnlocked.value = !initial.vaultLockEnabled || initial.vaultPinHash == null
            checkWelcomeBack(initial)
            notifyUnlockedEnvelopes(initial)
        }
    }

    private suspend fun checkWelcomeBack(settings: SonderSettings) {
        val todayIso = DateDisplayFormatter.toStorageIso(LocalDate.now())
        if (settings.lastWelcomeIso == todayIso) return
        val latestIso = withContext(Dispatchers.IO) { dao.getLatestMomentIsoDate() } ?: return
        val daysAway = runCatching {
            ChronoUnit.DAYS.between(
                DateDisplayFormatter.fromStorageIso(latestIso),
                LocalDate.now()
            )
        }.getOrDefault(0L)
        if (daysAway >= 5L) _showWelcomeBack.value = true
    }

    private suspend fun notifyUnlockedEnvelopes(settings: SonderSettings) {
        val todayIso = DateDisplayFormatter.toStorageIso(LocalDate.now())
        if (settings.lastEnvelopeNoticeIso == todayIso) return
        val ready = withContext(Dispatchers.IO) {
            dao.getAllEnvelopes().filter { !it.isOpened && it.unlockDate <= todayIso }
        }
        if (ready.isEmpty()) return
        val context = getApplication<Application>()
        val tapIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, SonderApp.CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("An envelope is ready to open")
            .setContentText(
                if (ready.size == 1) {
                    "From ${DateDisplayFormatter.isoToDisplayString(ready.first().unlockDate)}"
                } else {
                    "${ready.size} sealed notes are waiting"
                }
            )
            .setContentIntent(tapIntent)
            .setAutoCancel(true)
            .setShowWhen(false)
            .build()
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                .notify(ENVELOPE_NOTIFICATION_ID, notification)
        }
        prefs.setLastEnvelopeNoticeIso(todayIso)
    }

    /**
     * Everything derived from the vault itself. This is expensive enough
     * (grouping every tag, walking every Moment) that it is computed once per
     * database change on [Dispatchers.Default], not whenever a sheet opens or
     * a toast appears.
     */
    private data class VaultContent(
        val goodDayCount: Int,
        val totalMomentCount: Int,
        val firstMomentDate: LocalDate?,
        val allMoments: List<MomentEntity>,
        val todayMoments: List<MomentEntity>,
        val yesterdayHasMoment: Boolean,
        val rainRoomMoments: List<MomentEntity>,
        val unsentMoments: List<MomentEntity>,
        val allTags: List<MomentTagEntity>,
        val photosByMoment: Map<Long, List<MomentPhotoEntity>>,
        val dayMoods: Map<String, List<Mood>>,
        val chapters: List<ChapterEntity>,
        val chapterOverrides: List<MomentChapterOverrideEntity>,
        val chapterDetails: Map<Long, ChapterDetailState>,
        val envelopes: List<OpenWhenEnvelopeEntity>,
        val unlockedEnvelopes: List<OpenWhenEnvelopeEntity>,
        val threads: List<ThreadSummary>,
        val noticedThreads: List<ThreadSummary>,
        val insights: List<Insight>,
        val sparkContext: SparkContext,
        val settings: SonderSettings
    )

    private val vaultContent = combine(
        momentRepo.observeVaultSnapshot(),
        prefs.settings
    ) { snapshot, settings ->
        val goodDays = snapshot.goodDayCount
        val totalMoments = snapshot.totalMomentCount
        val firstIso = snapshot.firstMomentIsoDate
        val allMoments = snapshot.allMoments
        val rainMoments = snapshot.rainRoomMoments
        val unsentMoments = snapshot.unsentMoments
        val allTags = snapshot.allTags
        val allPhotos = snapshot.allPhotos
        val chapters = snapshot.chapters
        val envelopes = snapshot.envelopes
        val dayMoodRows = snapshot.dayMoods
        val dismissedRows = snapshot.dismissedSuggestions
        val chapterOverrides = snapshot.chapterOverrides
        val dismissed = dismissedRows.map { it.normalizedName }.toSet()

        val todayIso = DateDisplayFormatter.toStorageIso(LocalDate.now())
        val yesterdayIso = DateDisplayFormatter.toStorageIso(LocalDate.now().minusDays(1))
        val momentsById = allMoments.associateBy { it.id }
        val visibleTags = allTags.filter { tag -> momentsById.containsKey(tag.momentId) }
        // Thread grouping and insight maths walk the whole vault; keep that off
        // the main thread so a save never makes the current screen stutter.
        val corpus = NoticedCorpus.from(allMoments)
        val (threads, noticedThreads, insights) = withContext(Dispatchers.Default) {
            Triple(
                buildThreads(visibleTags, momentsById),
                buildNoticedThreads(corpus, visibleTags, dismissed, momentsById),
                buildInsights(allMoments, visibleTags)
            )
        }
        val confirmedSparks = visibleTags.filter { it.userConfirmed }
        val sparkContext = SparkContext(
            knownSparks = confirmedSparks.map { it.tagName }.distinct(),
            kindByNormalized = confirmedSparks
                .associate { it.normalizedName to it.tagType },
            corpus = corpus,
            dismissed = dismissed
        )

        val dayMoodMap = dayMoodRows
            .associate { it.localDate to Mood.parseCsv(it.moods) }
            .filterValues { it.isNotEmpty() }
        val photosByMomentMap = allPhotos.groupBy { it.momentId }
        // Chapter View blends moods, finds polarity, merges chapter-scoped
        // Sparks and buckets long spans. Do all of it off the main thread.
        val chapterDetails = withContext(Dispatchers.Default) {
            val pool = allMoments + unsentMoments
            chapters.associate { chapter ->
                chapter.id to ChapterAnalytics.build(
                    chapter = chapter,
                    moments = pool,
                    overrides = chapterOverrides,
                    tags = allTags,
                    photosByMoment = photosByMomentMap,
                    dayMoods = dayMoodMap,
                    todayIso = todayIso
                )
            }
        }

        VaultContent(
            goodDayCount = goodDays,
            totalMomentCount = totalMoments,
            firstMomentDate = firstIso?.let {
                runCatching { DateDisplayFormatter.fromStorageIso(it) }.getOrNull()
            },
            allMoments = allMoments,
            todayMoments = allMoments.filter { it.localDate == todayIso },
            yesterdayHasMoment = allMoments.any { it.localDate == yesterdayIso },
            rainRoomMoments = rainMoments,
            unsentMoments = unsentMoments,
            allTags = visibleTags,
            photosByMoment = photosByMomentMap,
            dayMoods = dayMoodMap,
            chapters = chapters,
            chapterOverrides = chapterOverrides,
            chapterDetails = chapterDetails,
            envelopes = envelopes,
            unlockedEnvelopes = envelopes.filter { !it.isOpened && it.unlockDate <= todayIso },
            threads = threads,
            noticedThreads = noticedThreads,
            insights = insights,
            sparkContext = sparkContext,
            settings = settings
        )
    // A save touches moments, tags, photos and settings in quick succession.
    // Coalesce those Room invalidations into one rebuild of the derived vault.
    }.debounce(100)

    private data class CaptureUiSlice(
        val selectedDate: LocalDate,
        val captureDate: LocalDate?,
        val captureExistingMoment: MomentEntity?,
        val captureForceRainRoom: Boolean
    )

    private data class EphemeralUiSlice(
        val showWelcomeBack: Boolean,
        val statusMessage: String?,
        val searchMatches: List<MomentEntity>,
        val reReadMoment: MomentEntity?,
        val vaultUnlocked: Boolean
    )

    private val captureUiSlice = combine(
        _selectedDate,
        _captureDate,
        _captureExistingMoment,
        _captureForceRainRoom
    ) { selectedDate, captureDate, captureExistingMoment, captureForceRainRoom ->
        CaptureUiSlice(selectedDate, captureDate, captureExistingMoment, captureForceRainRoom)
    }

    private val ephemeralUiSlice = combine(
        _showWelcomeBack,
        _statusMessage,
        _searchMatches,
        _reReadMoment,
        _vaultUnlocked
    ) { showWelcomeBack, statusMessage, searchMatches, reReadMoment, vaultUnlocked ->
        EphemeralUiSlice(showWelcomeBack, statusMessage, searchMatches, reReadMoment, vaultUnlocked)
    }

    val uiState: StateFlow<SonderUiState> = combine(
        vaultContent,
        captureUiSlice,
        ephemeralUiSlice
    ) { content, capture, ephemeral ->
        val selectedDate = capture.selectedDate
        val selectedIso = DateDisplayFormatter.toStorageIso(selectedDate)
        val settings = content.settings
        val showWelcomeBack = ephemeral.showWelcomeBack
        val captureDate = capture.captureDate
        val captureExistingMoment = capture.captureExistingMoment
        val captureForceRainRoom = capture.captureForceRainRoom
        val statusMessage = ephemeral.statusMessage
        val searchMatches = ephemeral.searchMatches
        val reReadMoment = ephemeral.reReadMoment
        val vaultUnlocked = ephemeral.vaultUnlocked

        SonderUiState(
            goodDayCount = content.goodDayCount,
            totalMomentCount = content.totalMomentCount,
            firstMomentDate = content.firstMomentDate,
            allMoments = content.allMoments,
            todayMoments = content.todayMoments,
            yesterdayHasMoment = content.yesterdayHasMoment,
            rainRoomMoments = content.rainRoomMoments,
            unsentMoments = content.unsentMoments,
            allTags = content.allTags,
            photosByMoment = content.photosByMoment,
            dayMoods = content.dayMoods,
            chapters = content.chapters,
            chapterOverrides = content.chapterOverrides,
            chapterDetails = content.chapterDetails,
            envelopes = content.envelopes,
            unlockedEnvelopes = content.unlockedEnvelopes,
            threads = content.threads,
            noticedThreads = content.noticedThreads,
            insights = content.insights,
            settings = settings,
            showWelcomeBack = showWelcomeBack,
            selectedDate = selectedDate,
            selectedDayMoments = content.allMoments.filter { it.localDate == selectedIso },
            captureDate = captureDate,
            captureExistingMoment = captureExistingMoment,
            captureForceRainRoom = captureForceRainRoom,
            statusMessage = statusMessage,
            searchMatches = searchMatches,
            sparkContext = content.sparkContext,
            reReadMoment = reReadMoment,
            vaultUnlocked = vaultUnlocked,
            vaultPinConfigured = settings.vaultLockEnabled && settings.vaultPinHash != null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SonderUiState()
    )

    /**
     * Confirmed Sparks only. Grouping is by the string, never by kind: one
     * string is one thread, and its badge is an attribute you can change.
     */
    private fun buildThreads(
        tags: List<MomentTagEntity>,
        momentsById: Map<Long, MomentEntity>
    ): List<ThreadSummary> {
        return tags
            .filter { it.userConfirmed }
            .groupBy { it.normalizedName }
            .mapNotNull { (normalized, group) ->
                val canonical = group.firstOrNull { it.userConfirmed }?.tagName
                    ?: group.first().tagName
                val linked = group.mapNotNull { momentsById[it.momentId] }
                    .distinctBy { it.id }
                    .sortedByDescending { it.localDate }
                if (linked.isEmpty()) return@mapNotNull null
                ThreadSummary(
                    name = canonical,
                    normalizedName = normalized,
                    tagType = group.firstOrNull { it.userConfirmed }?.tagType
                        ?: group.first().tagType,
                    count = linked.size,
                    lastSeenIso = linked.first().localDate,
                    recentExcerpts = linked.take(3).map { m ->
                        DateDisplayFormatter.isoToDisplayString(m.localDate) to
                            (m.bodyText?.takeIf { it.isNotBlank() } ?: "Audio moment")
                    },
                    momentIds = linked.map { it.id },
                    isConfirmed = true
                )
            }
            .sortedByDescending { it.count }
    }

    /**
     * Recurring words that are not Sparks yet. Recurrence is the whole point:
     * nothing is guessed from capitalization, and a one-off word never appears.
     */
    private fun buildNoticedThreads(
        corpus: NoticedCorpus,
        tags: List<MomentTagEntity>,
        dismissed: Set<String>,
        momentsById: Map<Long, MomentEntity>
    ): List<ThreadSummary> {
        if (corpus.totalMoments < 2) return emptyList()
        val confirmed = tags.filter { it.userConfirmed }
            .mapTo(HashSet()) { it.normalizedName }
        val maxMoments = if (corpus.totalMoments < 8) Int.MAX_VALUE else {
            (corpus.totalMoments * 0.28f).toInt().coerceAtLeast(3)
        }
        return corpus.momentIdsByTerm.mapNotNull { (normalized, ids) ->
            if (ids.size < 2) return@mapNotNull null
            if (ids.size > maxMoments) return@mapNotNull null
            if (normalized.length < 3) return@mapNotNull null
            if (normalized in confirmed || normalized in dismissed) return@mapNotNull null
            if (normalized in RecurrenceSuggester.stopwords) return@mapNotNull null
            if (normalized.none { it.isLetter() }) return@mapNotNull null
            val linked = ids.mapNotNull { momentsById[it] }
                .distinctBy { it.id }
                .sortedByDescending { it.localDate }
            if (linked.size < 2) return@mapNotNull null
            ThreadSummary(
                name = corpus.displayNames[normalized] ?: normalized,
                normalizedName = normalized,
                tagType = MomentTagEntity.TAG_TYPE_SPARK,
                count = linked.size,
                lastSeenIso = linked.first().localDate,
                recentExcerpts = linked.take(2).map { m ->
                    DateDisplayFormatter.isoToDisplayString(m.localDate) to
                        (m.bodyText?.takeIf { it.isNotBlank() } ?: "Audio moment")
                },
                momentIds = linked.map { it.id },
                isConfirmed = false
            )
        }
            .sortedByDescending { it.count }
            .take(5)
    }

    /**
     * Guardrailed observations: at least 8 matching Moments and a 15% lift over
     * the user's own sunlit baseline. Nothing is written until confirmed.
     */
    private fun buildInsights(
        moments: List<MomentEntity>,
        tags: List<MomentTagEntity>
    ): List<Insight> {
        if (moments.size < 8) return emptyList()
        val momentsById = moments.associateBy { it.id }
        val sunlit = moments.filter { (it.weatherScore ?: 0f) > 0.24f || it.countsAsGood }
        if (sunlit.isEmpty()) return emptyList()
        val baseline = sunlit.size.toFloat() / moments.size

        val byTag = tags
            .filter { it.userConfirmed }
            .groupBy { it.normalizedName to it.tagType }

        return byTag.mapNotNull { (key, group) ->
            val (normalized, type) = key
            val linked = group.mapNotNull { momentsById[it.momentId] }.distinctBy { it.id }
            if (linked.size < 8) return@mapNotNull null
            val sunnyWithTag = linked.count { (it.weatherScore ?: 0f) > 0.24f || it.countsAsGood }
            val lift = sunnyWithTag.toFloat() / linked.size
            if (lift < baseline * 1.15f) return@mapNotNull null
            val name = group.firstOrNull { it.userConfirmed }?.tagName ?: normalized
            Insight(
                name = name,
                detail = "$name appears on ${(lift * 100).toInt()}% of your sunlit moments.",
                tagType = type,
                isEarly = moments.size < 30
            )
        }.distinctBy { it.name.lowercase() }.take(2)
    }

    // ------------------------------------------------------------------
    // Capture
    // ------------------------------------------------------------------

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
    }

    fun openCapture(
        date: LocalDate = LocalDate.now(),
        existing: MomentEntity? = null,
        forceRainRoom: Boolean = false
    ) {
        _captureDate.value = date
        _captureExistingMoment.value = existing
        _captureForceRainRoom.value = forceRainRoom
    }

    fun closeCapture() {
        _captureDate.value = null
        _captureExistingMoment.value = null
        _captureForceRainRoom.value = false
    }

    fun markSwipeHintSeen() {
        viewModelScope.launch { prefs.markSwipeHintSeen() }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun saveMoment(draft: CaptureDraft) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { persistMoment(draft) }
            }
            // The sheet closes as soon as the text, tags and photos are safely
            // stored. Search is lexical, so there is no index to build after.
            closeCapture()
            refreshWidget()
            _statusMessage.value = saved.fold(
                onSuccess = { persisted ->
                    when {
                        persisted.result == SaveResult.SEALED -> "Envelope sealed."
                        draft.isUnsent -> "Kept in your unsent drawer."
                        draft.moods.contains(Mood.HEAVY) -> "Set down in the Rain Room."
                        else -> "Saved to your vault."
                    }
                },
                onFailure = { "Could not save — try again." }
            )
        }
    }

    private suspend fun persistMoment(draft: CaptureDraft): PersistedMoment {
        val now = System.currentTimeMillis()
        val existing = _captureExistingMoment.value
        val effectiveDate = resolveDate(draft, existing)
        val isoDate = DateDisplayFormatter.toStorageIso(effectiveDate)

        if (draft.sealUntilDate != null) {
            dao.upsertEnvelope(
                OpenWhenEnvelopeEntity(
                    titleHint = draft.sealHint?.takeIf { it.isNotBlank() },
                    unlockDate = DateDisplayFormatter.toStorageIso(draft.sealUntilDate),
                    bodyText = draft.bodyText.ifBlank { null },
                    audioFileName = draft.audioFileName,
                    isOpened = false,
                    createdAt = now
                )
            )
            return PersistedMoment(SaveResult.SEALED, null)
        }

        // The discrete moods are the source of truth; weather_score stays as a
        // compatibility projection for Home, search and older backups.
        val weather = Mood.scoreOf(draft.moods) ?: draft.weatherScore
        val isRain = !draft.isUnsent && (
            (weather ?: 0f) <= -0.25f ||
                draft.moods.contains(Mood.HEAVY) ||
                _captureForceRainRoom.value
            )
        val entity = MomentEntity(
            id = existing?.id ?: 0L,
            localDate = isoDate,
            timezoneId = existing?.timezoneId ?: DateDisplayFormatter.currentTimezoneId(),
            weatherScore = weather,
            isRainRoom = isRain,
            isUnsent = draft.isUnsent,
            countsAsGood = !draft.isUnsent && draft.countAsGood,
            bodyText = draft.bodyText.ifBlank { null },
            audioFileName = draft.audioFileName,
            audioDurationMs = draft.audioDurationMs,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        // A Spark keeps one kind per string. Existing confirmed rows are the
        // source of truth unless the sheet explicitly changed the kind.
        val kindByName = dao.getAllTags()
            .filter { it.userConfirmed }
            .associate { it.normalizedName to it.tagType }
        val userTags = draft.sparks.map { spark ->
            val clean = spark.trim()
            val normalized = SparkText.normalize(clean)
            MomentTagEntity(
                momentId = entity.id,
                tagName = clean,
                normalizedName = normalized,
                tagType = draft.sparkKinds[normalized]
                    ?: kindByName[normalized]
                    ?: MomentTagEntity.TAG_TYPE_SPARK,
                source = MomentTagEntity.SOURCE_USER,
                userConfirmed = true
            )
        }.filter { it.tagName.isNotBlank() && it.normalizedName.isNotBlank() }

        // Observations are never stored. Only Sparks the user kept become rows.
        val momentId = dao.saveMomentWithTags(entity, userTags)

        // Chapter membership is date-based unless the user opted out (or pinned
        // this Moment into an out-of-range Chapter). Store only the exceptions.
        draft.chapterIds?.let { chosen ->
            val todayIso = DateDisplayFormatter.toStorageIso(LocalDate.now())
            dao.getAllChapters().forEach { chapter ->
                val default = ChapterAnalytics.covers(chapter, isoDate, todayIso)
                val desired = chapter.id in chosen
                if (desired == default) {
                    dao.deleteChapterOverride(momentId, chapter.id)
                } else {
                    dao.upsertChapterOverride(
                        MomentChapterOverrideEntity(
                            momentId = momentId,
                            chapterId = chapter.id,
                            isIncluded = desired
                        )
                    )
                }
            }
        }

        // A badge changed in the sheet applies to every moment with that Spark.
        userTags.forEach { tag ->
            val desired = draft.sparkKinds[tag.normalizedName]
            if (desired != null && desired != kindByName[tag.normalizedName]) {
                dao.setTagTypeGlobally(tag.normalizedName, desired)
            }
        }

        // A day shares one mood record, so logging another Moment on the same
        // date updates the single calendar tile rather than duplicating it.
        if (!draft.isUnsent) {
            val csv = Mood.toCsv(draft.moods)
            if (csv.isBlank()) {
                dao.deleteDayMood(isoDate)
            } else {
                dao.upsertDayMood(DayMoodEntity(localDate = isoDate, moods = csv))
            }
        }

        val previousPhotos = if (existing != null) dao.getPhotosForMoment(existing.id) else emptyList()
        val keptFileNames = mutableSetOf<String>()
        val savedPhotos = draft.photos.mapNotNull { slot ->
            val fileName = slot.fileName
                ?: slot.uriString?.let { photoManager.copyFromUri(Uri.parse(it)) }
                ?: return@mapNotNull null
            keptFileNames += fileName
            MomentPhotoEntity(
                momentId = momentId,
                fileName = fileName,
                caption = slot.caption.trim().takeIf { it.isNotBlank() }
            )
        }
        dao.savePhotosForMoment(momentId, savedPhotos)
        previousPhotos
            .filter { it.fileName !in keptFileNames }
            .forEach { photoManager.deletePhoto(it.fileName) }

        return PersistedMoment(SaveResult.SAVED, momentId)
    }

    private suspend fun resolveDate(draft: CaptureDraft, existing: MomentEntity?): LocalDate {
        if (existing != null) return draft.date
        if (draft.date != LocalDate.now()) return draft.date
        val yesterdayIso = DateDisplayFormatter.toStorageIso(LocalDate.now().minusDays(1))
        val yesterdayHas = dao.getAllMomentsIncludingUnsent().any { it.localDate == yesterdayIso }
        return if (DateDisplayFormatter.shouldOfferMidnightGrace(LocalTime.now(), yesterdayHas)) {
            LocalDate.now().minusDays(1)
        } else {
            draft.date
        }
    }

    private enum class SaveResult { SAVED, SEALED }

    private data class PersistedMoment(val result: SaveResult, val momentId: Long?)

    fun deleteMoment(moment: MomentEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                moment.audioFileName?.let { audioManager.deleteAudio(it) }
                dao.getPhotosForMoment(moment.id).forEach { photoManager.deletePhoto(it.fileName) }
                dao.deleteMomentById(moment.id)
                if (dao.countMomentsForDate(moment.localDate) == 0) {
                    dao.deleteDayMood(moment.localDate)
                }
            }
            closeCapture()
            refreshWidget()
            _statusMessage.value = "Deleted."
        }
    }

    fun letGo(moment: MomentEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                moment.audioFileName?.let { audioManager.deleteAudio(it) }
                dao.getPhotosForMoment(moment.id).forEach { photoManager.deletePhoto(it.fileName) }
                dao.letGoOfMoment(moment)
            }
            closeCapture()
            refreshWidget()
            _statusMessage.value = "Let go. The words are gone; the day stays."
        }
    }

    // ------------------------------------------------------------------
    // Actors / tags
    // ------------------------------------------------------------------

    /**
     * A recurring word becomes a Spark on every Moment that carries it, so the
     * thread starts complete instead of growing one confirmation at a time.
     */
    fun confirmNoticed(thread: ThreadSummary) {
        val name = thread.name.trim()
        if (name.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val normalized = SparkText.normalize(name)
                thread.momentIds.forEach { momentId ->
                    dao.addConfirmedTag(
                        momentId = momentId,
                        name = name,
                        normalized = normalized,
                        tagType = MomentTagEntity.TAG_TYPE_SPARK,
                        source = MomentTagEntity.SOURCE_USER
                    )
                }
                dao.clearDismissed(normalized)
            }
            _statusMessage.value = "“$name” is a Spark now."
        }
    }

    fun dismissNoticed(thread: ThreadSummary) {
        dismissNoticed(thread.normalizedName, thread.name)
    }

    /** Permanent: a dismissed word is never suggested again, and is backed up. */
    fun dismissNoticed(normalized: String, name: String) {
        if (normalized.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.dismissSuggestion(DismissedSuggestionEntity(normalized))
            }
            _statusMessage.value = "Okay — no more “$name”."
        }
    }

    fun setSparkKind(normalized: String, kind: String) {
        if (normalized.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.setTagTypeGlobally(normalized, kind) }
        }
    }

    /**
     * Renaming a Spark changes the string everywhere. Renaming onto an existing
     * string merges the two threads instead of creating a duplicate.
     */
    fun renameSpark(oldNormalized: String, newName: String, kind: String?) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val targetNormalized = SparkText.normalize(clean)
        if (targetNormalized.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val existingKinds = dao.getAllTags()
                    .filter { it.userConfirmed }
                    .associate { it.normalizedName to it.tagType }
                val type = kind ?: existingKinds[oldNormalized] ?: MomentTagEntity.TAG_TYPE_SPARK
                val collides = targetNormalized != oldNormalized &&
                    existingKinds.containsKey(targetNormalized)
                if (collides) {
                    dao.mergeTags(
                        sourceNormalized = oldNormalized,
                        targetNormalized = targetNormalized,
                        targetName = clean,
                        targetType = type
                    )
                } else {
                    dao.renameTagGlobally(oldNormalized, clean, targetNormalized, type)
                    dao.clearDismissed(oldNormalized)
                }
            }
            _statusMessage.value = "Renamed to $clean."
        }
    }

    fun removeSparkFromMoment(momentId: Long, normalized: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.deleteTagFromMoment(momentId, normalized) }
            _statusMessage.value = "Removed from this moment."
        }
    }

    fun mergeSpark(sourceNormalized: String, targetNormalized: String) {
        if (sourceNormalized == targetNormalized) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val target = dao.getAllTags()
                    .firstOrNull { it.userConfirmed && it.normalizedName == targetNormalized }
                dao.mergeTags(
                    sourceNormalized,
                    targetNormalized,
                    target?.tagName ?: targetNormalized,
                    target?.tagType ?: MomentTagEntity.TAG_TYPE_SPARK
                )
            }
            _statusMessage.value = "Merged."
        }
    }

    // ------------------------------------------------------------------
    // Chapters
    // ------------------------------------------------------------------

    fun createChapter(
        title: String,
        colorHex: String,
        patternStyle: String,
        plannedEndDate: String?
    ) {
        val clean = title.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.upsertChapter(
                    ChapterEntity(
                        title = clean,
                        colorHex = colorHex,
                        patternStyle = patternStyle,
                        startDate = DateDisplayFormatter.toStorageIso(LocalDate.now()),
                        plannedEndDate = plannedEndDate?.takeIf { it.isNotBlank() }
                    )
                )
            }
            _statusMessage.value = "Chapter started."
        }
    }

    fun updateChapter(chapter: ChapterEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.updateChapter(chapter) }
            _statusMessage.value = "Chapter updated."
        }
    }

    /** Manual Polarity pins. `peak == pit` means a single Anchor card. */
    fun setChapterPolarity(chapterId: Long, peakMomentId: Long?, pitMomentId: Long?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.getChapter(chapterId)?.let { chapter ->
                    dao.updateChapter(
                        chapter.copy(
                            peakMomentId = peakMomentId,
                            pitMomentId = pitMomentId
                        )
                    )
                }
            }
            _statusMessage.value = "Chapter polarity pinned."
        }
    }

    fun clearChapterPolarity(chapterId: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.getChapter(chapterId)?.let { chapter ->
                    dao.updateChapter(chapter.copy(peakMomentId = null, pitMomentId = null))
                }
            }
            _statusMessage.value = "Using automatic polarity."
        }
    }

    fun closeChapter(chapter: ChapterEntity, endDate: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateChapter(
                    chapter.copy(endDate = DateDisplayFormatter.toStorageIso(endDate))
                )
            }
            _statusMessage.value = "Chapter closed."
        }
    }

    fun setChapterCover(chapter: ChapterEntity, uri: Uri) {
        viewModelScope.launch {
            val newName = withContext(Dispatchers.IO) {
                val copied = photoManager.copyFromUri(uri)
                if (copied != null) {
                    chapter.coverPhotoUri?.let { photoManager.deletePhoto(it) }
                }
                copied
            }
            if (newName == null) {
                _statusMessage.value = "Could not add that photo."
                return@launch
            }
            withContext(Dispatchers.IO) {
                dao.updateChapter(chapter.copy(coverPhotoUri = newName))
            }
            _statusMessage.value = "Chapter cover updated."
        }
    }

    fun chapterRecapText(chapter: ChapterEntity, onReady: (String, java.io.File?) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                ChapterRecap.build(
                    chapter = chapter,
                    moments = dao.getAllMomentsIncludingUnsent(),
                    tags = dao.getAllTags()
                )
            }
            val card = withContext(Dispatchers.IO) {
                runCatching {
                    RecapCardRenderer.render(getApplication(), chapter.title, text)
                }.getOrNull()
            }
            onReady(text, card)
        }
    }

    fun keepChapterGoing(chapter: ChapterEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.updateChapter(
                    chapter.copy(lastCheckinDate = DateDisplayFormatter.toStorageIso(LocalDate.now()))
                )
            }
        }
    }

    fun deleteChapter(chapter: ChapterEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                chapter.coverPhotoUri?.let { photoManager.deletePhoto(it) }
                dao.deleteChapter(chapter.id)
            }
        }
    }

    // ------------------------------------------------------------------
    // Open When envelopes
    // ------------------------------------------------------------------

    fun openEnvelope(envelope: OpenWhenEnvelopeEntity) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                if (envelope.isOpened) return@withContext "Envelope already opened."
                val now = System.currentTimeMillis()
                val body = envelope.bodyText?.takeIf { it.isNotBlank() }
                if (body == null && envelope.audioFileName == null) {
                    dao.updateEnvelope(envelope.copy(isOpened = true))
                    return@withContext "Envelope opened. It was a quiet mark."
                }
                val moment = MomentEntity(
                    localDate = DateDisplayFormatter.toStorageIso(LocalDate.now()),
                    timezoneId = DateDisplayFormatter.currentTimezoneId(),
                    weatherScore = null,
                    isRainRoom = false,
                    isUnsent = false,
                    countsAsGood = false,
                    bodyText = body,
                    audioFileName = envelope.audioFileName,
                    createdAt = now,
                    updatedAt = now
                )
                dao.saveMomentWithTags(moment, emptyList())
                // The Moment now owns the audio file; the envelope keeps only its record.
                dao.updateEnvelope(envelope.copy(isOpened = true, audioFileName = null))
                "Envelope opened and filed as a Moment."
            }
            refreshWidget()
            _statusMessage.value = message
        }
    }

    fun deleteEnvelope(envelope: OpenWhenEnvelopeEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                envelope.audioFileName?.let { audioManager.deleteAudio(it) }
                dao.deleteEnvelope(envelope.id)
            }
        }
    }

    // ------------------------------------------------------------------
    // Search / re-read
    // ------------------------------------------------------------------

    private var searchJob: Job? = null

    /**
     * Ordinary search over the words you actually wrote plus the Sparks you
     * kept. Every query word must appear somewhere (AND), and results are
     * ordered so a Spark match outranks a passing mention in a body.
     */
    fun searchLexical(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _searchMatches.value = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(120)
            val matches = withContext(Dispatchers.IO) {
                val terms = SparkText.normalizedTokens(query).toList()
                if (terms.isEmpty()) return@withContext emptyList<MomentEntity>()
                val tagsByMoment = dao.getAllTags()
                    .filter { it.userConfirmed }
                    .groupBy { it.momentId }
                dao.getAllReadableMoments()
                    .mapNotNull { moment ->
                        val sparkNames = tagsByMoment[moment.id].orEmpty()
                            .map { SparkText.normalize(it.tagName) }
                        val bodyTokens = SparkText.normalizedTokens(moment.bodyText.orEmpty())
                        val searchableBody = SparkText.searchForm(moment.bodyText.orEmpty())
                        var score = 0f
                        for (term in terms) {
                            val sparkExact = sparkNames.any { it == term }
                            val sparkPrefix = sparkNames.any { it.startsWith(term) }
                            val bodyExact = bodyTokens.contains(term)
                            val bodyPrefix = bodyTokens.any { it.startsWith(term) }
                            val bodyContains = searchableBody.contains(SparkText.searchForm(term))
                            if (!sparkExact && !sparkPrefix && !bodyExact && !bodyPrefix && !bodyContains) {
                                return@mapNotNull null
                            }
                            score += when {
                                sparkExact -> 4f
                                sparkPrefix -> 2.5f
                                bodyExact -> 2f
                                bodyPrefix -> 1.2f
                                else -> 0.5f
                            }
                        }
                        moment to score
                    }
                    .sortedWith(
                        compareByDescending<Pair<MomentEntity, Float>> { it.second }
                            .thenByDescending { it.first.localDate }
                    )
                    .take(10)
                    .map { it.first }
            }
            _searchMatches.value = matches
        }
    }

    fun rollReRead() {        viewModelScope.launch {
            val chosen = withContext(Dispatchers.IO) {
                val cutoff = LocalDate.now().minusDays(30)
                val pool = dao.getAllReadableMoments().filter {
                    val date = runCatching { DateDisplayFormatter.fromStorageIso(it.localDate) }.getOrNull()
                    date != null && date.isBefore(cutoff)
                }
                if (pool.isEmpty()) null else pool.random()
            }
            _reReadMoment.value = chosen
            if (chosen == null) _statusMessage.value = "Not enough memories yet for a re-read."
        }
    }

    fun dismissReRead() {
        _reReadMoment.value = null
    }

    fun dismissWelcomeBack() {
        _showWelcomeBack.value = false
        viewModelScope.launch {
            prefs.setLastWelcomeIso(DateDisplayFormatter.toStorageIso(LocalDate.now()))
        }
    }

    // ------------------------------------------------------------------
    // Audio
    // ------------------------------------------------------------------

    fun startAudioRecording(): String? = audioManager.startRecording()

    fun stopAudioRecording(): Pair<String?, Long> = audioManager.stopRecording()

    fun deleteAudio(fileName: String) = audioManager.deleteAudio(fileName)

    fun playAudio(fileName: String) = audioManager.play(fileName) {}

    fun stopAudioPlayback() = audioManager.stopPlayback()

    // ------------------------------------------------------------------
    // Vault
    // ------------------------------------------------------------------

    fun unlockVault(pin: String): Boolean {
        val current = uiState.value.settings
        val ok = PinHasher.verify(pin, current.vaultPinSalt, current.vaultPinHash)
        if (ok) _vaultUnlocked.value = true
        return ok
    }

    fun lockVault() {
        val settings = uiState.value.settings
        if (settings.vaultLockEnabled && settings.vaultPinHash != null) {
            _vaultUnlocked.value = false
        }
    }

    fun setVaultPin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch {
            val salt = PinHasher.newSalt()
            prefs.setVaultPin(PinHasher.hash(pin, salt), salt)
            _vaultUnlocked.value = true
            _statusMessage.value = "Vault lock enabled."
        }
    }

    fun disableVaultLock() {
        viewModelScope.launch {
            prefs.clearVaultPin()
            _vaultUnlocked.value = true
            _statusMessage.value = "Vault lock removed."
        }
    }

    // ------------------------------------------------------------------
    // App lock / settings
    // ------------------------------------------------------------------

    fun setupPin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch {
            val salt = PinHasher.newSalt()
            prefs.setPin(PinHasher.hash(pin, salt), salt)
            prefs.setAppLock(true)
            _statusMessage.value = "App lock enabled."
        }
    }

    fun updatePin(pin: String) {
        if (pin.length < 4) return
        viewModelScope.launch {
            val salt = PinHasher.newSalt()
            prefs.setPin(PinHasher.hash(pin, salt), salt)
            _statusMessage.value = "PIN updated."
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setAppLock(enabled) }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val current = prefs.settings.first()
        return PinHasher.verify(pin, current.pinSalt, current.pinHash)
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            prefs.setReminder(enabled, hour, minute)
            val context = getApplication<Application>()
            if (enabled) ReminderScheduler.schedule(context, hour, minute)
            else ReminderScheduler.cancel(context)
        }
    }

    fun rescheduleReminderIfNeeded() {
        viewModelScope.launch {
            val current = prefs.settings.first()
            if (current.reminderEnabled) {
                ReminderScheduler.schedule(
                    getApplication(),
                    current.reminderHour,
                    current.reminderMinute
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Backup
    // ------------------------------------------------------------------

    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                BackupManager.exportCsv(
                    getApplication(),
                    uri,
                    dao.getAllMomentsIncludingUnsent(),
                    dao.getAllTags()
                )
            }
            _statusMessage.value = "Exported CSV."
        }
    }

    fun exportEncrypted(uri: Uri, password: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    BackupManager.exportEncrypted(
                        getApplication(),
                        uri,
                        dao.getAllMomentsIncludingUnsent(),
                        dao.getAllTags(),
                        dao.getAllPhotos(),
                        dao.getAllChapters(),
                        dao.getAllEnvelopes(),
                        dao.getAllDayMoods(),
                        dao.getAllDismissedSuggestions(),
                        dao.getAllChapterOverrides(),
                        password
                    )
                    prefs.markBackupNow()
                }
            }
            _statusMessage.value = result.fold(
                onSuccess = { "Saved .sonder backup." },
                onFailure = { "Backup failed." }
            )
        }
    }

    fun restoreEncrypted(uri: Uri, password: String) {
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    val bundle = BackupManager.restoreEncrypted(getApplication(), uri, password)
                    var restored = 0
                    var skipped = 0
                    val existingByKey = dao.getAllMomentsIncludingUnsent()
                        .associateBy { it.localDate to it.createdAt }
                    val existingKeys = existingByKey.keys.toMutableSet()
                    val momentIdMap = HashMap<Long, Long>()
                    bundle.moments.forEach { item ->
                        val key = item.moment.localDate to item.moment.createdAt
                        val alreadyThere = existingByKey[key]
                        if (alreadyThere != null) {
                            if (item.sourceId != 0L) momentIdMap[item.sourceId] = alreadyThere.id
                            skipped++
                            return@forEach
                        }
                        val momentId = dao.saveMomentWithTags(item.moment.copy(id = 0L), item.tags)
                        if (item.sourceId != 0L) momentIdMap[item.sourceId] = momentId
                        if (item.photos.isNotEmpty()) {
                            dao.savePhotosForMoment(
                                momentId,
                                item.photos.map { photo ->
                                    photo.copy(id = 0L, momentId = momentId)
                                }
                            )
                        }
                        existingKeys += key
                        restored++
                    }
                    val chapterIdMap = HashMap<Long, Long>()
                    val pendingPolarity = ArrayList<Triple<Long, Long?, Long?>>()
                    bundle.chapters.forEach { imported ->
                        val newId = dao.upsertChapter(
                            imported.chapter.copy(
                                id = 0L,
                                peakMomentId = null,
                                pitMomentId = null
                            )
                        )
                        if (imported.sourceId != 0L) chapterIdMap[imported.sourceId] = newId
                        if (imported.peakMomentSourceId != null ||
                            imported.pitMomentSourceId != null
                        ) {
                            pendingPolarity += Triple(
                                newId,
                                imported.peakMomentSourceId,
                                imported.pitMomentSourceId
                            )
                        }
                    }
                    pendingPolarity.forEach { (chapterId, peakSource, pitSource) ->
                        val peak = peakSource?.let { momentIdMap[it] }
                        val pit = pitSource?.let { momentIdMap[it] }
                        dao.getChapter(chapterId)?.let {
                            dao.updateChapter(
                                it.copy(peakMomentId = peak, pitMomentId = pit)
                            )
                        }
                    }
                    bundle.chapterOverrides.forEach { override ->
                        val momentId = momentIdMap[override.momentSourceId] ?: return@forEach
                        val chapterId = chapterIdMap[override.chapterSourceId] ?: return@forEach
                        dao.upsertChapterOverride(
                            MomentChapterOverrideEntity(
                                momentId = momentId,
                                chapterId = chapterId,
                                isIncluded = override.isIncluded
                            )
                        )
                    }
                    bundle.envelopes.forEach { dao.upsertEnvelope(it.envelope.copy(id = 0L)) }
                    bundle.dayMoods.forEach { dao.upsertDayMood(it) }
                    bundle.dismissedSuggestions.forEach { dao.dismissSuggestion(it) }
                    RestoreReport(restored, bundle.chapters.size, bundle.envelopes.size, skipped)
                }
            }
            _statusMessage.value = report.fold(
                onSuccess = {
                    "Restored ${it.restored} moments, ${it.chapters} chapters, ${it.envelopes} envelopes."
                },
                onFailure = { "Restore failed — check password or file." }
            )
        }
    }

    fun deleteAllData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.getAllMomentsIncludingUnsent().forEach { moment ->
                    moment.audioFileName?.let { audioManager.deleteAudio(it) }
                }
                dao.getAllPhotos().forEach { photoManager.deletePhoto(it.fileName) }
                dao.deleteAllChapterOverrides()
                dao.getAllChapters().forEach { chapter ->
                    chapter.coverPhotoUri?.let { photoManager.deletePhoto(it) }
                    dao.deleteChapter(chapter.id)
                }
                dao.getAllEnvelopes().forEach { envelope ->
                    envelope.audioFileName?.let { audioManager.deleteAudio(it) }
                    dao.deleteEnvelope(envelope.id)
                }
                dao.deleteAllMoments()
                dao.deleteAllDayMoods()
                dao.deleteAllDismissedSuggestions()
                // Sweep anything that was already orphaned, so "delete all"
                // really leaves no photo or voice note behind.
                photoManager.allFileNames().forEach { photoManager.deletePhoto(it) }
                audioManager.allFileNames().forEach { audioManager.deleteAudio(it) }
            }
            _statusMessage.value = "All entries deleted."
            refreshWidget()
        }
    }

    fun dayWeather(moments: List<MomentEntity>): EmergentDayWeather? =
        EmergentDayWeather.derive(moments)

    fun weatherFor(moment: MomentEntity): EmergentDayWeather? =
        EmergentDayWeather.derive(listOf(moment))

    private fun refreshWidget() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            SonderGlanceWidget.refresh(app)
        }
    }

    override fun onCleared() {
        audioManager.release()
        super.onCleared()
    }

    companion object {
        private const val ENVELOPE_NOTIFICATION_ID = 4211
    }
}
