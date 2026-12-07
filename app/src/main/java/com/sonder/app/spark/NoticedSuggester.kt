package com.sonder.app.spark

import com.sonder.app.data.local.entity.MomentEntity
import java.text.Normalizer
import java.util.Locale

/**
 * Text helpers for Sparks.
 *
 * A Spark is one string ("Arshi", "the terrace", "chai") that can belong to
 * many Moments. Matching is case-insensitive and possessive-aware so
 * "Arshi's" still finds the Spark "Arshi".
 */
object SparkText {

    private val tokenRegex = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’\\-]*")
    private val accents = Regex("\\p{M}+")

    fun normalize(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
        return lower
            .removeSuffix("’s")
            .removeSuffix("'s")
            .trim()
    }

    /** Raw + normalized tokens, in reading order, with duplicates kept. */
    fun tokens(text: String): List<SparkTerm> = tokenRegex.findAll(text)
        .mapNotNull { match ->
            val raw = match.value.trim()
            val normalized = normalize(raw)
            if (normalized.length < 2) null else SparkTerm(raw, normalized)
        }
        .toList()

    fun normalizedTokens(text: String): Set<String> =
        tokens(text).mapTo(LinkedHashSet()) { it.normalized }

    /** Accent- and case-insensitive form used by lexical search. */
    fun searchForm(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(accents, "")

    fun mentions(text: String, sparkName: String): Boolean {
        val target = normalize(sparkName)
        if (target.isBlank()) return false
        return tokens(text).any { it.normalized == target }
    }

    fun display(text: String, normalized: String): String =
        tokens(text).firstOrNull { it.normalized == normalized }?.raw
            ?: text.trim()
}

data class SparkTerm(val raw: String, val normalized: String)

data class Suggestion(
    val text: String,
    val normalized: String,
    val momentCount: Int
)

/**
 * Everything the capture sheet needs to suggest and edit Sparks without
 * touching the database itself.
 */
data class SparkContext(
    val knownSparks: List<String> = emptyList(),
    val kindByNormalized: Map<String, String> = emptyMap(),
    val corpus: NoticedCorpus = NoticedCorpus.Empty,
    val dismissed: Set<String> = emptySet()
) {
    fun kindOf(name: String): String =
        kindByNormalized[SparkText.normalize(name)]
            ?: com.sonder.app.data.local.entity.MomentTagEntity.TAG_TYPE_SPARK
}

/**
 * Snapshot of every saved Moment, indexed by normalized token. Built off the
 * main thread whenever the vault changes; small enough for a personal diary.
 *
 * `momentIdsByTerm` keeps ids rather than plain counts so the capture sheet can
 * ask "how many *other* Moments use this word?" without double-counting the
 * Moment currently being edited.
 */
data class NoticedCorpus(
    val totalMoments: Int,
    val momentIdsByTerm: Map<String, Set<Long>>,
    val displayNames: Map<String, String>
) {
    fun otherMomentCount(normalized: String, currentMomentId: Long?): Int {
        val ids = momentIdsByTerm[normalized] ?: return 0
        return ids.count { it != currentMomentId }
    }

    fun momentCount(normalized: String): Int = momentIdsByTerm[normalized]?.size ?: 0

    companion object {
        val Empty = NoticedCorpus(0, emptyMap(), emptyMap())

        fun from(moments: List<MomentEntity>): NoticedCorpus {
            val visible = moments.filter { !it.isUnsent }
            val idsByTerm = HashMap<String, MutableSet<Long>>()
            val display = HashMap<String, String>()
            visible.forEach { moment ->
                val text = moment.bodyText.orEmpty()
                if (text.isBlank()) return@forEach
                SparkText.tokens(text)
                    .distinctBy { it.normalized }
                    .forEach { term ->
                        idsByTerm.getOrPut(term.normalized) { HashSet() }.add(moment.id)
                        // Later (more recent) casing wins; moments are ordered
                        // newest-first by the DAO, so keep the first seen.
                        display.putIfAbsent(term.normalized, term.raw)
                    }
            }
            return NoticedCorpus(
                totalMoments = visible.size,
                momentIdsByTerm = idsByTerm,
                displayNames = display
            )
        }
    }
}

/**
 * The seam a future on-device NER model can plug into. Shipping
 * implementation is [RecurrenceSuggester]; nothing else in the app depends on
 * how a suggestion is produced.
 */
interface NoticedSuggester {
    fun suggest(
        text: String,
        corpus: NoticedCorpus,
        currentMomentId: Long?,
        known: Set<String>,
        dismissed: Set<String>
    ): List<Suggestion>
}

/**
 * Recurrence, not guessing.
 *
 * A word is only suggested when it already appears in at least
 * [minimumMoments] separate saved Moments (counting the draft as one). There is
 * no capitalization rule and no language assumption: stopwords cover common
 * English filler, and the share cap removes words that appear in a large part
 * of the vault even if they are missing from the stoplist.
 */
class RecurrenceSuggester(
    private val minimumMoments: Int = 2,
    private val maxShare: Float = 0.28f,
    private val limit: Int = 5
) : NoticedSuggester {

    override fun suggest(
        text: String,
        corpus: NoticedCorpus,
        currentMomentId: Long?,
        known: Set<String>,
        dismissed: Set<String>
    ): List<Suggestion> {
        if (text.isBlank()) return emptyList()
        val total = corpus.totalMoments
        // In a young vault a word can legitimately be a large share of the
        // whole diary; only apply the cap once there is enough history for a
        // share to mean something.
        val maxMoments = if (total < 8) Int.MAX_VALUE else {
            (total * maxShare).toInt().coerceAtLeast(minimumMoments + 1)
        }
        return SparkText.tokens(text)
            .distinctBy { it.normalized }
            .filter { it.normalized.length >= 3 }
            .filter { it.normalized !in stopwords }
            .filter { it.normalized !in known && it.normalized !in dismissed }
            .filter { it.normalized.any { c -> c.isLetter() } }
            .mapNotNull { term ->
                val other = corpus.otherMomentCount(term.normalized, currentMomentId)
                val count = other + 1
                if (count < minimumMoments || count > maxMoments) return@mapNotNull null
                Suggestion(
                    text = corpus.displayNames[term.normalized] ?: term.raw,
                    normalized = term.normalized,
                    momentCount = count
                )
            }
            .sortedWith(compareByDescending<Suggestion> { it.momentCount }.thenBy { it.text })
            .take(limit)
    }

    companion object {
        /**
         * A compact English filler list. Other languages are still safe: they
         * simply rely on the recurrence + share caps.
         */
        val stopwords: Set<String> = setOf(
            "the", "a", "an", "and", "or", "but", "if", "then", "than", "that", "this",
            "these", "those", "there", "here", "when", "where", "what", "which", "who",
            "whom", "whose", "why", "how", "all", "any", "both", "each", "few", "more",
            "most", "other", "some", "such", "only", "own", "same", "too", "very",
            "can", "will", "just", "should", "now", "also", "into", "over", "after",
            "before", "between", "under", "about", "against", "during", "without",
            "within", "along", "across", "behind", "beyond", "above", "below", "off",
            "out", "up", "down", "again", "further", "once", "because", "while",
            "until", "though", "although", "since", "unless", "however", "still",
            "even", "ever", "never", "always", "sometimes", "often", "maybe",
            "perhaps", "really", "actually", "quite", "rather", "almost", "enough",
            "much", "many", "lot", "lots", "little", "big", "small", "good", "bad",
            "better", "best", "worse", "worst", "new", "old", "first", "last",
            "next", "day", "days", "today", "yesterday", "tomorrow", "morning",
            "afternoon", "evening", "night", "time", "times", "thing", "things",
            "something", "anything", "nothing", "everything", "someone", "anyone",
            "everyone", "nobody", "people", "person", "went", "going", "gone",
            "come", "came", "coming", "get", "got", "getting", "make", "made",
            "making", "take", "took", "taking", "give", "gave", "giving", "know",
            "knew", "think", "thought", "feel", "felt", "feeling", "want", "wanted",
            "need", "needed", "like", "liked", "look", "looked", "see", "saw",
            "seen", "say", "said", "tell", "told", "ask", "asked", "try", "tried",
            "use", "used", "work", "worked", "working", "call", "called", "keep",
            "kept", "let", "put", "run", "ran", "walk", "walked", "start", "started",
            "stop", "stopped", "end", "ended", "open", "opened", "close", "closed",
            "home", "house", "room", "place", "way", "back", "front", "side", "part",
            "whole", "half", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "first", "second", "third", "yes", "yeah", "not",
            "don", "didn", "doesn", "isn", "wasn", "weren", "won", "wouldn",
            "couldn", "shouldn", "can", "cannot", "could", "would", "might", "must",
            "i'm", "i've", "i'll", "i'd", "you're", "you've", "we're", "we've",
            "they're", "they've", "it's", "he's", "she's", "that's", "there's",
            "what's", "let's", "didn't", "don't", "doesn't", "isn't", "wasn't",
            "weren't", "won't", "wouldn't", "couldn't", "shouldn't", "can't"
        )
    }
}
