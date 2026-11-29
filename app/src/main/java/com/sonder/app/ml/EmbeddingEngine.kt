package com.sonder.app.ml

import android.content.Context
import kotlin.math.sqrt

/**
 * 384-dimension sentence embedder.
 *
 * When the bundled quantized MiniLM model loads, it is used and the model
 * version is [MINILM_VERSION]. If the model cannot run on a device, a
 * deterministic signed-hashing embedder keeps semantic search working with
 * [HASH_VERSION]. Both spaces are 384-d, but the version is stored per vector
 * so old and new vectors are never compared against each other.
 */
object EmbeddingEngine {

    const val DIMENSIONS = 384
    const val HASH_VERSION = "sonder-hash-384-v2"
    const val MINILM_VERSION = "sonder-minilm-384-v3"

    @Volatile
    private var context: Context? = null

    @Volatile
    private var backend: MiniLmBackend? = null

    fun init(appContext: Context) {
        context = appContext.applicationContext
    }

    /** Loads the model now. Returns true when MiniLM is usable. */
    fun warmUp(): Boolean {
        val ctx = context ?: return false
        val mini = backend ?: synchronized(this) {
            backend ?: MiniLmBackend(ctx).also { backend = it }
        }
        return mini.warmUp()
    }

    /** Version that new vectors must be written with. */
    val version: String
        get() = if (backend?.isReady == true) MINILM_VERSION else HASH_VERSION

    data class Embedded(val vector: FloatArray, val version: String)

    /**
     * Embeds and reports which model actually produced the vector, so a
     * per-text inference failure can never be stored under the MiniLM version.
     */
    fun embedWithVersion(text: String): Embedded {
        if (text.isBlank()) return Embedded(FloatArray(DIMENSIONS), HASH_VERSION)
        val ctx = context
        if (ctx != null) {
            val mini = backend ?: synchronized(this) {
                backend ?: MiniLmBackend(ctx).also { backend = it }
            }
            mini.embed(text)?.let { vector ->
                if (vector.any { it != 0f }) return Embedded(vector, MINILM_VERSION)
            }
        }
        return Embedded(hashEmbed(text), HASH_VERSION)
    }

    fun embed(text: String): FloatArray = embedWithVersion(text).vector

    /** Deterministic fallback: signed hashing of unigrams + bigrams. */
    private fun hashEmbed(text: String): FloatArray {
        val vector = FloatArray(DIMENSIONS)
        val tokens = text.lowercase()
            .split(Regex("[^a-z0-9']+"))
            .filter { it.length > 1 && it !in stopWords }
        if (tokens.isEmpty()) return vector

        val counts = HashMap<String, Int>(tokens.size * 2)
        tokens.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        for (i in 0 until tokens.size - 1) {
            val bigram = tokens[i] + "_" + tokens[i + 1]
            counts[bigram] = (counts[bigram] ?: 0) + 1
        }

        counts.forEach { (term, count) ->
            val index = Math.floorMod(term.hashCode(), DIMENSIONS)
            val sign = if (Math.floorDiv(term.hashCode(), DIMENSIONS) % 2 == 0) 1f else -1f
            vector[index] += sign * (1f + kotlin.math.ln(count.toFloat()))
        }

        var norm = 0f
        for (value in vector) norm += value * value
        norm = sqrt(norm)
        if (norm > 0f) {
            for (i in vector.indices) vector[i] /= norm
        }
        return vector
    }

    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "but", "so", "because", "with", "without",
        "to", "of", "in", "on", "at", "for", "from", "by", "as", "is", "was",
        "were", "are", "be", "been", "being", "it", "this", "that", "these",
        "those", "i", "me", "my", "we", "our", "you", "your", "he", "she",
        "they", "them", "his", "her", "their", "had", "have", "has", "do",
        "did", "just", "really", "very", "today", "day", "about", "after",
        "before", "then", "than", "too", "also", "not", "no", "more", "most"
    )
}
