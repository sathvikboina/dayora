package com.sonder.app.ml

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sonder.app.data.local.SonderDatabase
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentEmbeddingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps stored vectors current after a model upgrade or a restore.
 *
 * The worker exits before loading the model when every searchable Moment
 * already has a MiniLM vector, so a normal app launch costs almost nothing.
 * A forced run (Settings -> Rebuild search index) re-embeds everything.
 */
class EmbeddingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        EmbeddingEngine.init(applicationContext)
        val force = inputData.getBoolean(KEY_FORCE, false)
        val dao = SonderDatabase.getInstance(applicationContext).momentDao()
        val moments = dao.getAllMomentsIncludingUnsent().filter { !it.isUnsent }
        val tagsByMoment = dao.getAllTags().groupBy { it.momentId }
        val existing = dao.getAllEmbeddings().associateBy { it.momentId }

        fun sourceFor(moment: MomentEntity): String {
            val tags = tagsByMoment[moment.id].orEmpty()
                .filter { it.userConfirmed }
                .joinToString(" ") { it.tagName }
            return listOf(moment.bodyText.orEmpty().trim(), tags.trim())
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }

        // Fast path: nothing to do, so never pay the model-load cost.
        val allCurrent = moments.all { moment ->
            val source = sourceFor(moment)
            source.isBlank() || existing[moment.id]?.modelVersion == EmbeddingEngine.MINILM_VERSION
        }
        if (allCurrent && !force) return@withContext Result.success()

        EmbeddingEngine.warmUp()
        val version = EmbeddingEngine.version

        moments.forEach { moment ->
            val source = sourceFor(moment)
            if (source.isBlank()) {
                if (existing.containsKey(moment.id)) dao.deleteEmbedding(moment.id)
                return@forEach
            }
            if (!force && existing[moment.id]?.modelVersion == version) return@forEach
            val embedded = EmbeddingEngine.embedWithVersion(source)
            if (embedded.vector.any { it != 0f }) {
                dao.upsertEmbedding(
                    MomentEmbeddingEntity(
                        momentId = moment.id,
                        modelVersion = embedded.version,
                        vectorBlob = VectorMath.floatArrayToBytes(embedded.vector),
                        computedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        Result.success()
    }

    companion object {
        private const val WORK_NAME = "sonder-embeddings"
        private const val KEY_FORCE = "force"

        fun enqueue(context: Context, force: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<EmbeddingWorker>()
                .setInputData(workDataOf(KEY_FORCE to force))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME,
                    if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
