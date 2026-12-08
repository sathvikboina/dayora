package com.sonder.app.chapter

import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.mood.Mood
import com.sonder.app.spark.NoticedCorpus
import com.sonder.app.spark.RecurrenceSuggester
import com.sonder.app.spark.SparkText
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How much time one segment of the Pulse strip represents. */
enum class PulseScale { DAY, WEEK, MONTH }

/** Where a recurring word sits inside the Chapter's span. */
enum class MindTrend { NONE, EARLY, LATE, CONSTANT }

/**
 * One adaptive segment of the Pulse strip. A silent segment has no Moments even
 * when the day itself carries a mood mark; the UI renders it as a hollow gap.
 */
data class PulseSegment(
    val startIso: String,
    val endIso: String,
    val label: String,
    val momentCount: Int,
    val moods: List<Mood>,
    val silent: Boolean
)

/**
 * The emotional ceiling and floor of a Chapter. When [anchor] is non-null the
 * Chapter has no honest contrast and the UI shows one full-width card instead
 * of inventing a "worst" Moment.
 */
data class PolaritySelection(
    val high: MomentEntity? = null,
    val low: MomentEntity? = null,
    val anchor: MomentEntity? = null,
    val manual: Boolean = false
) {
    val isAnchor: Boolean get() = anchor != null
}

data class MindShareItem(
    val name: String,
    val normalized: String,
    val count: Int,
    val kind: String,
    val trend: MindTrend = MindTrend.NONE,
    /** Every Moment in this Chapter that carries the Spark or word. */
    val momentIds: Set<Long> = emptySet(),
    val confirmed: Boolean = true
)

data class MoodSlice(
    val mood: Mood,
    val count: Int,
    val fraction: Float
)

data class QuietContext(
    val momentCount: Int,
    val photoCount: Int,
    val voiceCount: Int,
    val tendency: String
) {
    fun line(): String {
        val moments = if (momentCount == 1) "1 moment" else "$momentCount moments"
        val photos = when (photoCount) {
            0 -> null
            1 -> "1 photo"
            else -> "$photoCount photos"
        }
        val voices = when (voiceCount) {
            0 -> null
            1 -> "1 voice note"
            else -> "$voiceCount voice notes"
        }
        return (listOf(moments) + listOfNotNull(photos, voices) + tendency)
            .joinToString(" · ")
    }
}

/**
 * Everything the Chapter View needs, already reduced off the main thread. The
 * visible list excludes Rain Room and Unsent Moments; [privateMoments] is only
 * revealed behind the existing vault PIN gate.
 */
data class ChapterDetailState(
    val chapter: ChapterEntity,
    val visibleMoments: List<MomentEntity>,
    val privateMoments: List<MomentEntity>,
    val pulse: List<PulseSegment>,
    val pulseScale: PulseScale,
    val polarity: PolaritySelection,
    val mindShare: List<MindShareItem>,
    val moodRatio: List<MoodSlice>,
    val quiet: QuietContext
) {
    val photoCount: Int get() = quiet.photoCount
}

/**
 * Deterministic Chapter maths. No Android types, no database access and no
 * clock reads: callers pass `todayIso`, which keeps every branch unit-testable.
 */
object ChapterAnalytics {

    const val DAILY_LIMIT_DAYS = 14L
    const val WEEKLY_LIMIT_DAYS = 120L
    const val MIND_TREND_AFTER_DAYS = 21L

    fun rangeEnd(chapter: ChapterEntity, todayIso: String): String =
        chapter.endDate ?: todayIso

    /** Active Chapters stop at today; a closed Chapter uses its own end date. */
    fun covers(chapter: ChapterEntity, isoDate: String, todayIso: String): Boolean =
        isoDate >= chapter.startDate && isoDate <= rangeEnd(chapter, todayIso)

    fun publicMoments(moment: MomentEntity): Boolean =
        !moment.isUnsent && !moment.isRainRoom

    /** An explicit override always wins over date containment. */
    fun includes(
        chapter: ChapterEntity,
        moment: MomentEntity,
        overrides: Map<Long, Boolean>,
        todayIso: String
    ): Boolean = overrides[moment.id] ?: covers(chapter, moment.localDate, todayIso)

    fun overrideMap(
        chapterId: Long,
        overrides: List<MomentChapterOverrideEntity>
    ): Map<Long, Boolean> = overrides
        .asSequence()
        .filter { it.chapterId == chapterId }
        .associate { it.momentId to it.isIncluded }

    fun scaleFor(startIso: String, endIso: String): PulseScale {
        val days = inclusiveDays(startIso, endIso)
        return when {
            days <= DAILY_LIMIT_DAYS -> PulseScale.DAY
            days <= WEEKLY_LIMIT_DAYS -> PulseScale.WEEK
            else -> PulseScale.MONTH
        }
    }

    private fun inclusiveDays(startIso: String, endIso: String): Long {
        val start = LocalDate.parse(startIso)
        val end = LocalDate.parse(endIso)
        if (end < start) return 1L
        return ChronoUnit.DAYS.between(start, end) + 1L
    }

    fun build(
        chapter: ChapterEntity,
        moments: List<MomentEntity>,
        overrides: List<MomentChapterOverrideEntity>,
        tags: List<MomentTagEntity>,
        photosByMoment: Map<Long, List<com.sonder.app.data.local.entity.MomentPhotoEntity>>,
        dayMoods: Map<String, List<Mood>>,
        todayIso: String
    ): ChapterDetailState {
        val chapterOverrides = overrideMap(chapter.id, overrides)
        val members = moments
            .filter { includes(chapter, it, chapterOverrides, todayIso) }
            .sortedWith(compareBy<MomentEntity> { it.localDate }.thenBy { it.createdAt })
        val visible = members.filter { publicMoments(it) }
        val private = members.filterNot { publicMoments(it) }

        val visibleIds = visible.mapTo(HashSet()) { it.id }
        val chapterTags = tags.filter { it.momentId in visibleIds }
        val endIso = rangeEnd(chapter, todayIso)

        return ChapterDetailState(
            chapter = chapter,
            visibleMoments = visible,
            privateMoments = private,
            pulse = buildPulse(chapter.startDate, endIso, visible, dayMoods),
            pulseScale = scaleFor(chapter.startDate, endIso),
            polarity = selectPolarity(chapter, visible, dayMoods),
            mindShare = buildMindShare(chapter, visible, chapterTags, endIso),
            moodRatio = moodRatio(visible, dayMoods),
            quiet = quietContext(visible, photosByMoment)
        )
    }

    // ------------------------------------------------------------------
    // Pulse
    // ------------------------------------------------------------------

    fun buildPulse(
        startIso: String,
        endIso: String,
        moments: List<MomentEntity>,
        dayMoods: Map<String, List<Mood>>
    ): List<PulseSegment> {
        if (endIso < startIso) return emptyList()
        val start = LocalDate.parse(startIso)
        val end = LocalDate.parse(endIso)
        val byDate = moments.groupBy { it.localDate }
        val scale = scaleFor(startIso, endIso)
        val segments = ArrayList<PulseSegment>()

        when (scale) {
            PulseScale.DAY -> {
                var day = start
                while (!day.isAfter(end)) {
                    val iso = day.toString()
                    segments += segment(iso, iso, day, day, byDate[iso].orEmpty(), dayMoods, scale)
                    day = day.plusDays(1)
                }
            }

            PulseScale.WEEK -> {
                var cursor = start
                while (!cursor.isAfter(end)) {
                    val bucketEnd = minOf(cursor.plusDays(6), end)
                    segments += segment(
                        cursor.toString(),
                        bucketEnd.toString(),
                        cursor,
                        bucketEnd,
                        dates(cursor, bucketEnd).flatMap { byDate[it.toString()].orEmpty() },
                        dayMoods,
                        scale
                    )
                    cursor = bucketEnd.plusDays(1)
                }
            }

            PulseScale.MONTH -> {
                var month = YearMonth.from(start)
                while (!month.atDay(1).isAfter(end)) {
                    val bucketStart = maxOf(month.atDay(1), start)
                    val bucketEnd = minOf(month.atEndOfMonth(), end)
                    segments += segment(
                        bucketStart.toString(),
                        bucketEnd.toString(),
                        bucketStart,
                        bucketEnd,
                        dates(bucketStart, bucketEnd).flatMap { byDate[it.toString()].orEmpty() },
                        dayMoods,
                        scale
                    )
                    month = month.plusMonths(1)
                }
            }
        }
        return segments
    }

    private fun segment(
        startIso: String,
        endIso: String,
        start: LocalDate,
        end: LocalDate,
        bucketMoments: List<MomentEntity>,
        dayMoods: Map<String, List<Mood>>,
        scale: PulseScale
    ): PulseSegment {
        val counts = LinkedHashMap<Mood, Int>()
        if (bucketMoments.isNotEmpty()) {
            dates(start, end).forEach { date ->
                val iso = date.toString()
                val moods = dayMoods[iso].orEmpty().ifEmpty {
                    bucketMoments.filter { it.localDate == iso }
                        .mapNotNull { Mood.fromScore(it.weatherScore) }
                }
                moods.forEach { counts[it] = (counts[it] ?: 0) + 1 }
            }
        }
        val blended = counts.entries
            .sortedWith(compareByDescending<Map.Entry<Mood, Int>> { it.value }.thenBy { it.key.ordinal })
            .take(2)
            .map { it.key }
        return PulseSegment(
            startIso = startIso,
            endIso = endIso,
            label = when (scale) {
                PulseScale.DAY -> start.format(dayLabel)
                PulseScale.WEEK -> "${start.format(dayLabel)} – ${end.format(dayLabel)}"
                PulseScale.MONTH -> start.format(monthLabel)
            },
            momentCount = bucketMoments.size,
            moods = blended,
            silent = bucketMoments.isEmpty()
        )
    }

    private fun dates(start: LocalDate, end: LocalDate): List<LocalDate> {
        val result = ArrayList<LocalDate>()
        var day = start
        while (!day.isAfter(end)) {
            result += day
            day = day.plusDays(1)
        }
        return result
    }

    // ------------------------------------------------------------------
    // Polarity
    // ------------------------------------------------------------------

    fun selectPolarity(
        chapter: ChapterEntity,
        visibleMoments: List<MomentEntity>,
        dayMoods: Map<String, List<Mood>>
    ): PolaritySelection {
        if (visibleMoments.isEmpty()) return PolaritySelection()
        val byId = visibleMoments.associateBy { it.id }
        val peak = chapter.peakMomentId?.let(byId::get)
        val pit = chapter.pitMomentId?.let(byId::get)
        val manual = peak != null || pit != null

        if (peak != null && pit != null) {
            return if (peak.id == pit.id) {
                PolaritySelection(anchor = peak, manual = true)
            } else {
                PolaritySelection(high = peak, low = pit, manual = true)
            }
        }
        if (peak != null || pit != null) {
            // A single manual pin is an anchor, not a fake pair.
            return PolaritySelection(anchor = peak ?: pit, manual = true)
        }

        val scored = visibleMoments.mapNotNull { moment ->
            moodScore(moment, dayMoods)?.let { moment to it }
        }
        val hasContrast = scored.any { it.second > 0.24f } &&
            scored.any { it.second <= -0.25f }
        if (visibleMoments.size < 2 || scored.size < 2 || !hasContrast) {
            return PolaritySelection(anchor = anchorCandidate(visibleMoments))
        }

        val high = scored.maxWithOrNull(
            compareBy<Pair<MomentEntity, Float>> { it.second }.thenBy { it.first.createdAt }
        )?.first
        val low = scored.minWithOrNull(
            compareBy<Pair<MomentEntity, Float>> { it.second }.thenBy { it.first.createdAt }
        )?.first
        return if (high == null || low == null || high.id == low.id) {
            PolaritySelection(anchor = anchorCandidate(visibleMoments))
        } else {
            PolaritySelection(high = high, low = low)
        }
    }

    fun moodScore(moment: MomentEntity, dayMoods: Map<String, List<Mood>>): Float? =
        Mood.scoreOf(dayMoods[moment.localDate].orEmpty())
            ?: moment.weatherScore
            ?: if (moment.isRainRoom) -0.8f else null

    private fun anchorCandidate(moments: List<MomentEntity>): MomentEntity? =
        moments.lastOrNull { !it.bodyText.isNullOrBlank() } ?: moments.lastOrNull()

    // ------------------------------------------------------------------
    // Mind Share
    // ------------------------------------------------------------------

    fun buildMindShare(
        chapter: ChapterEntity,
        visibleMoments: List<MomentEntity>,
        tags: List<MomentTagEntity>,
        todayIso: String
    ): List<MindShareItem> {
        if (visibleMoments.isEmpty()) return emptyList()
        val momentById = visibleMoments.associateBy { it.id }
        val items = LinkedHashMap<String, MindShareItem>()

        tags.asSequence()
            .filter { it.userConfirmed && it.momentId in momentById }
            .groupBy { it.normalizedName }
            .forEach { (normalized, rows) ->
                val ids = rows.mapNotNull { momentById[it.momentId]?.id }.toSet()
                if (ids.isEmpty()) return@forEach
                val canonical = rows.maxByOrNull { it.id } ?: rows.first()
                items[normalized] = MindShareItem(
                    name = canonical.tagName,
                    normalized = normalized,
                    count = ids.size,
                    kind = canonical.tagType,
                    trend = trendFor(ids, momentById, chapter, todayIso),
                    momentIds = ids,
                    confirmed = true
                )
            }

        val corpus = NoticedCorpus.from(visibleMoments)
        corpus.momentIdsByTerm.forEach { (normalized, ids) ->
            if (normalized in items) return@forEach
            if (normalized.length < 3) return@forEach
            if (normalized in RecurrenceSuggester.stopwords) return@forEach
            if (normalized.none { it.isLetter() }) return@forEach
            if (ids.size < 2) return@forEach
            val linked = ids.filter { it in momentById }
            if (linked.size < 2) return@forEach
            items[normalized] = MindShareItem(
                name = corpus.displayNames[normalized] ?: normalized,
                normalized = normalized,
                count = linked.size,
                kind = MomentTagEntity.TAG_TYPE_SPARK,
                trend = trendFor(linked.toSet(), momentById, chapter, todayIso),
                momentIds = linked.toSet(),
                confirmed = false
            )
        }

        return items.values
            .sortedWith(compareByDescending<MindShareItem> { it.count }.thenBy { it.name.lowercase() })
            .take(14)
    }

    private fun trendFor(
        ids: Set<Long>,
        moments: Map<Long, MomentEntity>,
        chapter: ChapterEntity,
        todayIso: String
    ): MindTrend {
        val endIso = rangeEnd(chapter, todayIso)
        val days = inclusiveDays(chapter.startDate, endIso)
        if (days <= MIND_TREND_AFTER_DAYS) return MindTrend.NONE
        val start = LocalDate.parse(chapter.startDate)
        val end = LocalDate.parse(endIso)
        val span = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1L)
        val offsets = ids.mapNotNull { id ->
            moments[id]?.let { ChronoUnit.DAYS.between(start, LocalDate.parse(it.localDate)) }
        }
        if (offsets.isEmpty()) return MindTrend.NONE
        val earlyCut = (span / 3).coerceAtLeast(1L)
        val lateCut = span - earlyCut
        val early = offsets.any { it <= earlyCut }
        val late = offsets.any { it >= lateCut }
        return when {
            early && late -> MindTrend.CONSTANT
            early -> MindTrend.EARLY
            late -> MindTrend.LATE
            else -> MindTrend.NONE
        }
    }

    // ------------------------------------------------------------------
    // Mood ratio + quiet context
    // ------------------------------------------------------------------

    fun moodRatio(
        visibleMoments: List<MomentEntity>,
        dayMoods: Map<String, List<Mood>>
    ): List<MoodSlice> {
        if (visibleMoments.isEmpty()) return emptyList()
        val counts = LinkedHashMap<Mood, Int>()
        visibleMoments.map { it.localDate }.distinct().forEach { iso ->
            val moods = dayMoods[iso].orEmpty().ifEmpty {
                visibleMoments.filter { it.localDate == iso }
                    .mapNotNull { Mood.fromScore(it.weatherScore) }
                    .distinct()
            }
            moods.distinct().forEach { mood -> counts[mood] = (counts[mood] ?: 0) + 1 }
        }
        val total = counts.values.sum()
        if (total <= 0) return emptyList()
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<Mood, Int>> { it.value }.thenBy { it.key.ordinal })
            .map { (mood, count) ->
                MoodSlice(mood = mood, count = count, fraction = count.toFloat() / total)
            }
    }

    fun quietContext(
        visibleMoments: List<MomentEntity>,
        photosByMoment: Map<Long, List<com.sonder.app.data.local.entity.MomentPhotoEntity>>
    ): QuietContext {
        val photos = visibleMoments.sumOf { photosByMoment[it.id].orEmpty().size }
        val voices = visibleMoments.count { it.audioFileName != null }
        return QuietContext(
            momentCount = visibleMoments.size,
            photoCount = photos,
            voiceCount = voices,
            tendency = timeTendency(visibleMoments)
        )
    }

    fun timeTendency(moments: List<MomentEntity>): String {
        if (moments.isEmpty()) return "spread evenly"
        val counts = LinkedHashMap<String, Int>()
        moments.forEach { moment ->
            val zone = runCatching { ZoneId.of(moment.timezoneId) }
                .getOrDefault(ZoneId.systemDefault())
            val hour = Instant.ofEpochMilli(moment.createdAt).atZone(zone).hour
            val bucket = when (hour) {
                in 5..11 -> "mostly mornings"
                in 12..16 -> "mostly afternoons"
                in 17..21 -> "mostly evenings"
                else -> "mostly late night"
            }
            counts[bucket] = (counts[bucket] ?: 0) + 1
        }
        val (label, count) = counts.maxByOrNull { it.value } ?: return "spread evenly"
        return if (count.toFloat() / moments.size >= 0.55f) label else "spread evenly"
    }

    private val dayLabel: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val monthLabel: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
}
