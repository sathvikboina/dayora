package com.sonder.app.mood

/**
 * The five day moods. Colours are deliberately soft washes rather than solid
 * blocks; the calendar and capture sheet lower their alpha instead of using
 * full-strength paint.
 *
 * [score] keeps backward compatibility with the existing weather_score column
 * and the Rain Room / "good moment" logic.
 */
enum class Mood(
    val id: String,
    val label: String,
    val lightWash: Long,
    val darkWash: Long,
    val lightInk: Long,
    val darkInk: Long,
    val score: Float?
) {
    BRIGHT(
        id = "bright",
        label = "Bright",
        lightWash = 0xFFF2C94C,
        darkWash = 0xFFE0B642,
        lightInk = 0xFF6B5415,
        darkInk = 0xFFF3D77C,
        score = 0.85f
    ),
    WARM(
        id = "warm",
        label = "Warm",
        lightWash = 0xFFE68A65,
        darkWash = 0xFFD47B57,
        lightInk = 0xFF713C2A,
        darkInk = 0xFFF0B49B,
        score = 0.50f
    ),
    ORDINARY(
        id = "ordinary",
        label = "Ordinary",
        lightWash = 0xFFDEDBD4,
        darkWash = 0xFF3A3936,
        lightInk = 0xFF4A463F,
        darkInk = 0xFFE3DFD7,
        score = 0.0f
    ),
    HEAVY(
        id = "heavy",
        label = "Heavy",
        lightWash = 0xFF5A7896,
        darkWash = 0xFF4E6C8A,
        lightInk = 0xFF2E4357,
        darkInk = 0xFFB9C6DA,
        score = -0.80f
    ),
    UNCLEAR(
        id = "unclear",
        label = "Hard to name",
        lightWash = 0xFFA493B5,
        darkWash = 0xFF847496,
        lightInk = 0xFF4E3F5E,
        darkInk = 0xFFD5C8E2,
        score = null
    );

    val isCore: Boolean get() = this != UNCLEAR

    companion object {
        val coreMoods: List<Mood> = listOf(BRIGHT, WARM, ORDINARY, HEAVY)

        fun fromId(id: String?): Mood? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        /** Parses the stored CSV form, keeping tap order and dropping junk. */
        fun parseCsv(csv: String?): List<Mood> {
            if (csv.isNullOrBlank()) return emptyList()
            return csv.split(',')
                .mapNotNull { fromId(it) }
                .distinct()
                .let { moods ->
                    when {
                        moods.contains(UNCLEAR) -> listOf(UNCLEAR)
                        else -> moods.take(2)
                    }
                }
        }

        fun toCsv(moods: List<Mood>): String = moods
            .distinct()
            .let { if (it.contains(UNCLEAR)) listOf(UNCLEAR) else it.take(2) }
            .joinToString(",") { it.id }

        /** Maps a legacy weather score back to a starting mood. */
        fun fromScore(score: Float?): Mood? = when {
            score == null -> null
            score >= 0.60f -> BRIGHT
            score >= 0.24f -> WARM
            score <= -0.25f -> HEAVY
            else -> ORDINARY
        }

        /** Existing weather_score compatibility; null means mist / unclear. */
        fun scoreOf(moods: List<Mood>): Float? {
            if (moods.isEmpty() || moods.contains(UNCLEAR)) return null
            val scores = moods.mapNotNull { it.score }
            return if (scores.isEmpty()) null else scores.average().toFloat()
        }
    }
}
