package com.sonder.app.ml

import android.content.Context
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Locale
import kotlin.math.sqrt

/**
 * Quantized all-MiniLM-L6-v2 running through ONNX Runtime on the device.
 *
 * The model and WordPiece vocabulary are bundled in `assets/minilm`, so no
 * network call is ever made. Vectors are 384-dimension mean-pooled and
 * L2-normalised, matching [EmbeddingEngine.DIMENSIONS].
 */
class MiniLmBackend(private val context: Context) {

    data class Tokenized(val ids: LongArray, val mask: LongArray)

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var vocab: Map<String, Int> = emptyMap()
    private var loadFailed = false

    @Volatile
    var isReady: Boolean = false
        private set

    fun warmUp(): Boolean = ensureLoaded()

    @Synchronized
    private fun ensureLoaded(): Boolean {
        if (isReady) return true
        if (loadFailed) return false
        return runCatching {
            vocab = context.assets.open("minilm/vocab.txt")
                .bufferedReader()
                .useLines { lines ->
                    lines.mapIndexed { index, line -> line.trimEnd('\r', '\n') to index }.toMap()
                }
            val bytes = context.assets.open("minilm/model_quantized.onnx").use { it.readBytes() }
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            session = env.createSession(bytes, options)
            isReady = true
            true
        }.getOrElse {
            Log.w(TAG, "MiniLM model unavailable; using hashing fallback", it)
            loadFailed = true
            false
        }
    }

    @Synchronized
    fun embed(text: String): FloatArray? {
        if (!ensureLoaded()) return null
        val active = session ?: return null
        if (text.isBlank()) return null
        return runCatching {
            val tokens = tokenize(text)
            val length = tokens.ids.size
            val ids = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(tokens.ids),
                longArrayOf(1, length.toLong())
            )
            val mask = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(tokens.mask),
                longArrayOf(1, length.toLong())
            )
            val types = OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(LongArray(length)),
                longArrayOf(1, length.toLong())
            )
            ids.use {
                mask.use {
                    types.use {
                        val inputs = mapOf(
                            "input_ids" to ids,
                            "attention_mask" to mask,
                            "token_type_ids" to types
                        )
                        active.run(inputs).use { result ->
                            @Suppress("UNCHECKED_CAST")
                            val hidden = result.get(0).value as Array<Array<FloatArray>>
                            meanPool(hidden[0], tokens.mask)
                        }
                    }
                }
            }
        }.getOrElse {
            Log.w(TAG, "MiniLM inference failed", it)
            null
        }
    }

    private fun meanPool(hidden: Array<FloatArray>, mask: LongArray): FloatArray {
        val vector = FloatArray(EmbeddingEngine.DIMENSIONS)
        var count = 0
        hidden.forEachIndexed { index, row ->
            if (index < mask.size && mask[index] == 1L) {
                row.forEachIndexed { i, value ->
                    if (i < vector.size) vector[i] += value
                }
                count++
            }
        }
        if (count == 0) return vector
        var norm = 0f
        for (i in vector.indices) {
            vector[i] /= count
            norm += vector[i] * vector[i]
        }
        norm = sqrt(norm)
        if (norm > 0f) {
            for (i in vector.indices) vector[i] /= norm
        }
        return vector
    }

    // ------------------------------------------------------------------
    // WordPiece tokenizer (BERT uncased)
    // ------------------------------------------------------------------

    fun tokenize(text: String): Tokenized {
        val pieces = ArrayList<String>()
        pieces += "[CLS]"
        for (word in basicTokens(text)) {
            pieces += wordPieces(word)
            if (pieces.size >= MAX_TOKENS - 1) break
        }
        if (pieces.size < MAX_TOKENS) pieces += "[SEP]"
        val ids = LongArray(pieces.size) { vocab[pieces[it]]?.toLong() ?: UNK_ID.toLong() }
        val mask = LongArray(pieces.size) { 1L }
        return Tokenized(ids, mask)
    }

    private fun basicTokens(text: String): List<String> {
        val lowered = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        val builder = StringBuilder()
        lowered.forEach { ch ->
            when {
                ch.isWhitespace() -> builder.append(' ')
                isPunctuation(ch) -> builder.append(' ').append(ch).append(' ')
                isCjk(ch) -> builder.append(' ').append(ch).append(' ')
                !ch.isISOControl() -> builder.append(ch)
            }
        }
        return builder.toString().split(' ').filter { it.isNotBlank() }
    }

    private fun wordPieces(word: String): List<String> {
        if (word.length > 100) return listOf("[UNK]")
        val out = ArrayList<String>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var found: String? = null
            while (start < end) {
                val piece = word.substring(start, end)
                val candidate = if (start > 0) "##$piece" else piece
                if (vocab.containsKey(candidate)) {
                    found = candidate
                    break
                }
                end--
            }
            if (found == null) return listOf("[UNK]")
            out += found
            start = end
        }
        return out
    }

    private fun isPunctuation(ch: Char): Boolean =
        ch in "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

    private fun isCjk(ch: Char): Boolean {
        val block = Character.UnicodeBlock.of(ch)
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.HANGUL_SYLLABLES
    }

    companion object {
        private const val TAG = "MiniLmBackend"
        const val MAX_TOKENS = 128
        const val UNK_ID = 100
    }
}
