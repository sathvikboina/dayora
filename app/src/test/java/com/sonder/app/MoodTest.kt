package com.sonder.app

import com.sonder.app.mood.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoodTest {

    @Test
    fun parseCsvKeepsTapOrderAndCapsAtTwo() {
        assertEquals(listOf(Mood.HEAVY, Mood.WARM), Mood.parseCsv("heavy,warm"))
        assertEquals(listOf(Mood.HEAVY, Mood.WARM), Mood.parseCsv("heavy,warm,bright"))
        assertEquals(listOf(Mood.HEAVY), Mood.parseCsv("heavy,heavy"))
    }

    @Test
    fun unclearIsExclusive() {
        assertEquals(listOf(Mood.UNCLEAR), Mood.parseCsv("unclear,heavy"))
        assertEquals("unclear", Mood.toCsv(listOf(Mood.UNCLEAR, Mood.BRIGHT)))
    }

    @Test
    fun csvRoundTripUsesStableIds() {
        val moods = listOf(Mood.HEAVY, Mood.WARM)
        assertEquals(moods, Mood.parseCsv(Mood.toCsv(moods)))
        assertEquals("heavy,warm", Mood.toCsv(moods))
    }

    @Test
    fun scoreKeepsLegacyWeatherCompatibility() {
        assertEquals(0.85f, Mood.scoreOf(listOf(Mood.BRIGHT))!!, 0.001f)
        assertEquals(-0.80f, Mood.scoreOf(listOf(Mood.HEAVY))!!, 0.001f)
        assertEquals(0.025f, Mood.scoreOf(listOf(Mood.BRIGHT, Mood.HEAVY))!!, 0.001f)
        assertNull(Mood.scoreOf(listOf(Mood.UNCLEAR)))
        assertNull(Mood.scoreOf(emptyList()))
    }

    @Test
    fun legacyScoreMapsBackToMood() {
        assertEquals(Mood.BRIGHT, Mood.fromScore(0.9f))
        assertEquals(Mood.WARM, Mood.fromScore(0.4f))
        assertEquals(Mood.ORDINARY, Mood.fromScore(0f))
        assertEquals(Mood.HEAVY, Mood.fromScore(-0.5f))
        assertNull(Mood.fromScore(null))
    }
}
