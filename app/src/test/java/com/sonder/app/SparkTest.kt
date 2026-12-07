package com.sonder.app

import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.spark.NoticedCorpus
import com.sonder.app.spark.RecurrenceSuggester
import com.sonder.app.spark.SparkText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SparkTextTest {

    @Test
    fun possessivesMatchThePlainName() {
        assertTrue(SparkText.mentions("Dinner at Arshi's place", "Arshi"))
        assertTrue(SparkText.mentions("dinner at arshi’s", "Arshi"))
    }

    @Test
    fun matchingIsCaseInsensitive() {
        assertTrue(SparkText.mentions("CHAI on the terrace", "chai"))
    }

    @Test
    fun searchFormDropsAccents() {
        assertEquals("cafe", SparkText.searchForm("Café"))
    }

    @Test
    fun tokensKeepShortWordsOut() {
        val normalized = SparkText.normalizedTokens("a I go to the terrace")
        assertTrue("terrace" in normalized)
        assertFalse("a" in normalized)
    }
}

class RecurrenceSuggesterTest {

    private val suggester = RecurrenceSuggester()

    private fun moment(id: Long, body: String, unsent: Boolean = false) = MomentEntity(
        id = id,
        localDate = "2026-12-0${(id % 9) + 1}",
        timezoneId = "Asia/Kolkata",
        isUnsent = unsent,
        bodyText = body
    )

    private fun suggest(
        body: String,
        moments: List<MomentEntity>,
        known: Set<String> = emptySet(),
        dismissed: Set<String> = emptySet()
    ) = suggester.suggest(
        text = body,
        corpus = NoticedCorpus.from(moments),
        currentMomentId = null,
        known = known,
        dismissed = dismissed
    )

    @Test
    fun aWordNeedsTwoSeparateMoments() {
        assertTrue(suggest("Back at the lighthouse", emptyList()).isEmpty())
        // The draft counts as one moment, so one saved mention is enough.
        val once = listOf(moment(1, "Walked to the lighthouse"))
        assertTrue(suggest("Back at the lighthouse", once).any { it.normalized == "lighthouse" })
    }

    @Test
    fun stopwordsAreNeverSuggested() {
        val moments = listOf(moment(1, "Today was a good day"), moment(2, "Today was a long day"))
        val suggestions = suggest("Today was quiet", moments)
        assertTrue(suggestions.none { it.normalized == "today" })
        assertTrue(suggestions.none { it.normalized == "day" })
    }

    @Test
    fun aWordInAlmostEveryMomentIsJustVaultNoise() {
        val moments = (1L..12L).map { moment(it, "Morning pages before work") }
        val suggestions = suggest("Morning pages again", moments)
        assertTrue(suggestions.none { it.normalized == "morning" })
        assertTrue(suggestions.none { it.normalized == "pages" })
    }

    @Test
    fun dismissedAndKnownWordsAreSkipped() {
        val moments = listOf(moment(1, "Chai with Arshi"), moment(2, "Chai alone"))
        assertTrue(suggest("Chai again", moments, dismissed = setOf("chai")).isEmpty())
        assertTrue(suggest("Chai again", moments, known = setOf("chai")).isEmpty())
    }

    @Test
    fun unsentMomentsDoNotCountAsEvidence() {
        val moments = listOf(moment(2, "Lighthouse again", unsent = true))
        assertTrue(suggest("Lighthouse", moments).none { it.normalized == "lighthouse" })
    }

    @Test
    fun suggestionsAreOrderedByHowOftenTheyRecur() {
        val moments = listOf(
            moment(1, "Lighthouse and Arshi"),
            moment(2, "Lighthouse at noon"),
            moment(3, "Lighthouse and Arshi again")
        )
        val suggestions = suggest("Lighthouse with Arshi", moments)
        assertEquals("lighthouse", suggestions.first().normalized)
    }
}
