package com.sonder.app

import com.sonder.app.data.local.entity.EmergentDayWeather
import com.sonder.app.data.local.entity.MomentEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherTest {

    private fun moment(weather: Float?, rain: Boolean = false, unsent: Boolean = false) =
        MomentEntity(
            localDate = "2026-11-27",
            timezoneId = "Asia/Kolkata",
            weatherScore = weather,
            isRainRoom = rain,
            isUnsent = unsent
        )

    @Test
    fun aHeavyMorningNeverErasesAGoldenEvening() {
        val day = listOf(moment(-0.8f, rain = true), moment(0.7f))
        assertEquals(EmergentDayWeather.PART_SUN_PART_RAIN, EmergentDayWeather.derive(day))
    }

    @Test
    fun sunnyOnlyIsGoldenSun() {
        assertEquals(
            EmergentDayWeather.GOLDEN_SUN,
            EmergentDayWeather.derive(listOf(moment(0.5f)))
        )
    }

    @Test
    fun rainOnlyIsDuskRain() {
        assertEquals(
            EmergentDayWeather.DUSK_RAIN,
            EmergentDayWeather.derive(listOf(moment(-0.6f, rain = true)))
        )
    }

    @Test
    fun untintedMomentsAreQuietMist() {
        assertEquals(
            EmergentDayWeather.QUIET_MIST,
            EmergentDayWeather.derive(listOf(moment(null)))
        )
    }

    @Test
    fun unsentNotesAreExcludedFromTheDayGlyph() {
        assertEquals(
            null,
            EmergentDayWeather.derive(listOf(moment(-1f, rain = true, unsent = true)))
        )
    }
}
