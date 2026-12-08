package com.sonder.app

import com.sonder.app.chapter.ChapterAnalytics
import com.sonder.app.chapter.MindTrend
import com.sonder.app.chapter.PulseScale
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.mood.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterAnalyticsTest {

    // ------------------------------------------------------------------
    // Adaptive pulse
    // ------------------------------------------------------------------

    @Test
    fun pulseScaleIsAdaptive() {
        assertEquals(PulseScale.DAY, ChapterAnalytics.scaleFor("2026-01-01", "2026-01-14"))
        assertEquals(PulseScale.WEEK, ChapterAnalytics.scaleFor("2026-01-01", "2026-01-15"))
        assertEquals(PulseScale.WEEK, ChapterAnalytics.scaleFor("2026-01-01", "2026-04-30"))
        assertEquals(PulseScale.MONTH, ChapterAnalytics.scaleFor("2026-01-01", "2026-05-01"))
    }

    @Test
    fun dailyPulseKeepsSilentDaysAsHollowGaps() {
        val segments = ChapterAnalytics.buildPulse(
            startIso = "2026-01-01",
            endIso = "2026-01-05",
            moments = listOf(
                moment(id = 1, date = "2026-01-01"),
                moment(id = 2, date = "2026-01-04")
            ),
            dayMoods = emptyMap()
        )

        assertEquals(5, segments.size)
        assertEquals(listOf(1, 0, 0, 1, 0), segments.map { it.momentCount })
        assertEquals(listOf(false, true, true, false, true), segments.map { it.silent })
    }

    @Test
    fun weeklyAndMonthlyBucketsCoverTheWholeSpan() {
        val weekly = ChapterAnalytics.buildPulse(
            startIso = "2026-01-01",
            endIso = "2026-01-21",
            moments = listOf(moment(id = 1, date = "2026-01-08")),
            dayMoods = emptyMap()
        )
        assertEquals(3, weekly.size)
        assertEquals(1, weekly[1].momentCount)

        val monthly = ChapterAnalytics.buildPulse(
            startIso = "2025-09-15",
            endIso = "2026-03-10",
            moments = listOf(moment(id = 2, date = "2026-02-20")),
            dayMoods = emptyMap()
        )
        assertEquals(7, monthly.size)
        assertEquals("2025-09-15", monthly.first().startIso)
        assertEquals("2026-03-10", monthly.last().endIso)
    }

    @Test
    fun pulseBlendsTheTwoStrongestMoodWashes() {
        val segments = ChapterAnalytics.buildPulse(
            startIso = "2026-01-01",
            endIso = "2026-01-01",
            moments = listOf(moment(id = 1, date = "2026-01-01")),
            dayMoods = mapOf("2026-01-01" to listOf(Mood.HEAVY, Mood.WARM))
        )
        assertEquals(setOf(Mood.HEAVY, Mood.WARM), segments.single().moods.toSet())
    }

    // ------------------------------------------------------------------
    // Polarity
    // ------------------------------------------------------------------

    @Test
    fun automaticPolarityFindsTheCeilingAndFloor() {
        val moments = listOf(
            moment(id = 1, date = "2026-01-01"),
            moment(id = 2, date = "2026-01-02"),
            moment(id = 3, date = "2026-01-03")
        )
        val polarity = ChapterAnalytics.selectPolarity(
            chapter = chapter(start = "2026-01-01", end = "2026-01-03"),
            visibleMoments = moments,
            dayMoods = mapOf(
                "2026-01-01" to listOf(Mood.ORDINARY),
                "2026-01-02" to listOf(Mood.BRIGHT),
                "2026-01-03" to listOf(Mood.HEAVY)
            )
        )
        assertEquals(2L, polarity.high?.id)
        assertEquals(3L, polarity.low?.id)
        assertFalse(polarity.manual)
        assertFalse(polarity.isAnchor)
    }

    @Test
    fun uniformDaysFallBackToASingleAnchor() {
        val moments = listOf(
            moment(id = 1, date = "2026-01-01", body = "first"),
            moment(id = 2, date = "2026-01-02", body = "second")
        )
        val polarity = ChapterAnalytics.selectPolarity(
            chapter = chapter(start = "2026-01-01", end = "2026-01-02"),
            visibleMoments = moments,
            dayMoods = mapOf(
                "2026-01-01" to listOf(Mood.ORDINARY),
                "2026-01-02" to listOf(Mood.ORDINARY)
            )
        )
        assertTrue(polarity.isAnchor)
        assertEquals(2L, polarity.anchor?.id)
        assertNull(polarity.high)
    }

    @Test
    fun manualPinsBeatTheAutomaticExtremes() {
        val moments = listOf(
            moment(id = 1, date = "2026-01-01"),
            moment(id = 2, date = "2026-01-02"),
            moment(id = 3, date = "2026-01-03")
        )
        val polarity = ChapterAnalytics.selectPolarity(
            chapter = chapter(start = "2026-01-01", end = "2026-01-03")
                .copy(peakMomentId = 1L, pitMomentId = 2L),
            visibleMoments = moments,
            dayMoods = mapOf(
                "2026-01-01" to listOf(Mood.ORDINARY),
                "2026-01-02" to listOf(Mood.ORDINARY),
                "2026-01-03" to listOf(Mood.BRIGHT)
            )
        )
        assertTrue(polarity.manual)
        assertEquals(1L, polarity.high?.id)
        assertEquals(2L, polarity.low?.id)
    }

    @Test
    fun aSinglePinIsAnAnchorNotAFakePair() {
        val moments = listOf(
            moment(id = 1, date = "2026-01-01"),
            moment(id = 2, date = "2026-01-02")
        )
        val polarity = ChapterAnalytics.selectPolarity(
            chapter = chapter(start = "2026-01-01", end = "2026-01-02")
                .copy(pitMomentId = 2L),
            visibleMoments = moments,
            dayMoods = emptyMap()
        )
        assertTrue(polarity.isAnchor)
        assertTrue(polarity.manual)
        assertEquals(2L, polarity.anchor?.id)
    }

    // ------------------------------------------------------------------
    // Mind Share
    // ------------------------------------------------------------------

    @Test
    fun mindShareIsChapterScopedAndIgnoresThePrivateDrawer() {
        val chapter = chapter(start = "2026-01-01", end = "2026-01-10")
        val inside = moment(id = 1, date = "2026-01-02", body = "chai on the terrace")
        val insideAgain = moment(id = 2, date = "2026-01-05", body = "chai again")
        val outside = moment(id = 3, date = "2026-02-01", body = "chai elsewhere")
        val rain = moment(id = 4, date = "2026-01-03", body = "chai in the rain", rain = true)
        val tags = listOf(
            tag(id = 1, momentId = 1, name = "Chai"),
            tag(id = 2, momentId = 2, name = "chai"),
            tag(id = 3, momentId = 3, name = "Chai"),
            tag(id = 4, momentId = 4, name = "Chai")
        )

        val state = ChapterAnalytics.build(
            chapter = chapter,
            moments = listOf(inside, insideAgain, outside, rain),
            overrides = emptyList(),
            tags = tags,
            photosByMoment = emptyMap(),
            dayMoods = emptyMap(),
            todayIso = "2026-01-10"
        )

        val item = state.mindShare.single { it.normalized == "chai" }
        assertEquals(2, item.count)
        assertEquals(setOf(1L, 2L), item.momentIds)
        assertTrue(item.confirmed)
        assertFalse(4L in item.momentIds)
    }

    @Test
    fun longChaptersMarkEarlyAndLateRecurrence() {
        val chapter = chapter(start = "2026-01-01", end = "2026-01-31")
        val moments = listOf(
            moment(id = 1, date = "2026-01-02", body = "exam stress"),
            moment(id = 2, date = "2026-01-29", body = "exam stress again")
        )
        val state = ChapterAnalytics.build(
            chapter = chapter,
            moments = moments,
            overrides = emptyList(),
            tags = listOf(
                tag(id = 1, momentId = 1, name = "Exams"),
                tag(id = 2, momentId = 2, name = "Exams")
            ),
            photosByMoment = emptyMap(),
            dayMoods = emptyMap(),
            todayIso = "2026-01-31"
        )
        val item = state.mindShare.first { it.normalized == "exams" }
        assertEquals(MindTrend.CONSTANT, item.trend)
    }

    // ------------------------------------------------------------------
    // Membership overrides
    // ------------------------------------------------------------------

    @Test
    fun activeChapterStopsAtTodayAndOverridesCanPinOrExclude() {
        val active = chapter(start = "2026-01-01", end = null)
        val inRange = moment(id = 1, date = "2026-01-10")
        val future = moment(id = 2, date = "2026-01-20")
        val excluded = moment(id = 3, date = "2026-01-05")
        val overrides = listOf(
            MomentChapterOverrideEntity(momentId = 2, chapterId = active.id, isIncluded = true),
            MomentChapterOverrideEntity(momentId = 3, chapterId = active.id, isIncluded = false)
        )

        assertTrue(ChapterAnalytics.includes(active, inRange, emptyMap(), "2026-01-10"))
        assertFalse(ChapterAnalytics.includes(active, future, emptyMap(), "2026-01-10"))
        assertTrue(ChapterAnalytics.includes(active, future, mapOf(2L to true), "2026-01-10"))
        assertFalse(ChapterAnalytics.includes(active, excluded, mapOf(3L to false), "2026-01-10"))
    }

    @Test
    fun membershipIgnoresRainAndUnsentForTheVisibleStream() {
        val chapter = chapter(start = "2026-01-01", end = "2026-01-31")
        val state = ChapterAnalytics.build(
            chapter = chapter,
            moments = listOf(
                moment(id = 1, date = "2026-01-02"),
                moment(id = 2, date = "2026-01-03", rain = true),
                moment(id = 3, date = "2026-01-04", unsent = true)
            ),
            overrides = emptyList(),
            tags = emptyList(),
            photosByMoment = emptyMap(),
            dayMoods = emptyMap(),
            todayIso = "2026-01-31"
        )
        assertEquals(listOf(1L), state.visibleMoments.map { it.id })
        assertEquals(setOf(2L, 3L), state.privateMoments.map { it.id }.toSet())
    }

    // ------------------------------------------------------------------
    // Quiet context
    // ------------------------------------------------------------------

    @Test
    fun quietLineCountsArtifactsAndReadsTheHourTendency() {
        val late = moment(id = 1, date = "2026-01-02", hour = 23)
        val alsoLate = moment(id = 2, date = "2026-01-03", hour = 1, voice = "voice.m4a")
        val context = ChapterAnalytics.quietContext(
            visibleMoments = listOf(late, alsoLate),
            photosByMoment = mapOf(
                1L to listOf(photo(id = 1, momentId = 1), photo(id = 2, momentId = 1))
            )
        )
        assertEquals(2, context.momentCount)
        assertEquals(2, context.photoCount)
        assertEquals(1, context.voiceCount)
        assertEquals("mostly late night", context.tendency)
        assertEquals(
            "2 moments · 2 photos · 1 voice note · mostly late night",
            context.line()
        )
    }

    @Test
    fun timeTendencyIsHonestAboutSpread() {
        val hours = listOf(
            moment(id = 1, date = "2026-01-01", hour = 8),
            moment(id = 2, date = "2026-01-02", hour = 13),
            moment(id = 3, date = "2026-01-03", hour = 19)
        )
        assertEquals("spread evenly", ChapterAnalytics.timeTendency(hours))
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun chapter(start: String, end: String?) = ChapterEntity(
        id = 7L,
        title = "Test chapter",
        startDate = start,
        endDate = end
    )

    private fun moment(
        id: Long,
        date: String,
        body: String? = null,
        rain: Boolean = false,
        unsent: Boolean = false,
        hour: Int = 12,
        voice: String? = null
    ): MomentEntity {
        val zone = java.time.ZoneId.of("UTC")
        val createdAt = java.time.LocalDate.parse(date)
            .atTime(hour, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        return MomentEntity(
            id = id,
            localDate = date,
            timezoneId = "UTC",
            isRainRoom = rain,
            isUnsent = unsent,
            bodyText = body,
            audioFileName = voice,
            createdAt = createdAt
        )
    }

    private fun tag(id: Long, momentId: Long, name: String) = MomentTagEntity(
        id = id,
        momentId = momentId,
        tagName = name,
        normalizedName = name.lowercase(),
        userConfirmed = true
    )

    private fun photo(id: Long, momentId: Long) = MomentPhotoEntity(
        id = id,
        momentId = momentId,
        fileName = "photo-$id.jpg"
    )
}
