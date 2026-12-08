package com.sonder.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.DismissedSuggestionEntity
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MomentDao {

    // ------------------------------------------------------------------
    // Moments
    // ------------------------------------------------------------------

    @Query("SELECT COUNT(DISTINCT local_date) FROM moment WHERE is_unsent = 0 AND counts_as_good = 1")
    fun observeGoodDayCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM moment WHERE is_unsent = 0")
    fun observeTotalMomentCount(): Flow<Int>

    @Query("SELECT MIN(local_date) FROM moment WHERE is_unsent = 0")
    fun observeFirstMomentIsoDate(): Flow<String?>

    @Query("SELECT MAX(local_date) FROM moment WHERE is_unsent = 0")
    suspend fun getLatestMomentIsoDate(): String?

    @Query("SELECT * FROM moment WHERE is_unsent = 0 ORDER BY local_date DESC, created_at DESC")
    fun observeAllMoments(): Flow<List<MomentEntity>>

    @Query("SELECT * FROM moment ORDER BY local_date DESC, created_at DESC")
    suspend fun getAllMomentsIncludingUnsent(): List<MomentEntity>

    @Query("SELECT * FROM moment WHERE local_date = :isoDate AND is_unsent = 0 ORDER BY created_at ASC")
    fun observeMomentsForDate(isoDate: String): Flow<List<MomentEntity>>

    @Query("SELECT COUNT(*) FROM moment WHERE local_date = :isoDate AND is_unsent = 0")
    suspend fun countMomentsForDate(isoDate: String): Int

    @Query("SELECT * FROM moment WHERE is_unsent = 0 AND is_rain_room = 1 ORDER BY local_date DESC, created_at DESC")
    fun observeRainRoomMoments(): Flow<List<MomentEntity>>

    @Query("SELECT * FROM moment WHERE is_unsent = 1 ORDER BY created_at DESC")
    fun observeUnsentMoments(): Flow<List<MomentEntity>>

    @Query("SELECT * FROM moment WHERE is_unsent = 0 AND counts_as_good = 1 AND body_text IS NOT NULL AND body_text != '' ORDER BY local_date DESC")
    suspend fun getGoodMemories(): List<MomentEntity>

    @Query("SELECT * FROM moment WHERE is_unsent = 0 AND body_text IS NOT NULL AND body_text != '' ORDER BY local_date DESC")
    suspend fun getAllReadableMoments(): List<MomentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMoment(moment: MomentEntity): Long

    @Query("DELETE FROM moment WHERE id = :momentId")
    suspend fun deleteMomentById(momentId: Long)

    @Query("DELETE FROM moment")
    suspend fun deleteAllMoments()

    // ------------------------------------------------------------------
    // Day moods
    // ------------------------------------------------------------------

    @Query("SELECT * FROM day_mood ORDER BY local_date DESC")
    fun observeDayMoods(): Flow<List<DayMoodEntity>>

    @Query("SELECT * FROM day_mood ORDER BY local_date DESC")
    suspend fun getAllDayMoods(): List<DayMoodEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayMood(dayMood: DayMoodEntity)

    @Query("DELETE FROM day_mood WHERE local_date = :isoDate")
    suspend fun deleteDayMood(isoDate: String)

    @Query("DELETE FROM day_mood")
    suspend fun deleteAllDayMoods()

    // ------------------------------------------------------------------
    // Tags
    // ------------------------------------------------------------------

    @Query("DELETE FROM moment_tag WHERE moment_id = :momentId")
    suspend fun clearTagsForMoment(momentId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<MomentTagEntity>)

    // ------------------------------------------------------------------
    // Photos (max 3 per moment, enforced in the capture sheet)
    // ------------------------------------------------------------------

    @Query("SELECT * FROM moment_photo ORDER BY moment_id, sort_order")
    fun observeAllPhotos(): Flow<List<MomentPhotoEntity>>

    @Query("SELECT * FROM moment_photo ORDER BY moment_id, sort_order")
    suspend fun getAllPhotos(): List<MomentPhotoEntity>

    @Query("SELECT * FROM moment_photo WHERE moment_id = :momentId ORDER BY sort_order")
    suspend fun getPhotosForMoment(momentId: Long): List<MomentPhotoEntity>

    @Query("DELETE FROM moment_photo WHERE moment_id = :momentId")
    suspend fun clearPhotosForMoment(momentId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<MomentPhotoEntity>)

    @Transaction
    suspend fun savePhotosForMoment(momentId: Long, photos: List<MomentPhotoEntity>) {
        clearPhotosForMoment(momentId)
        if (photos.isNotEmpty()) {
            insertPhotos(
                photos.mapIndexed { index, photo ->
                    photo.copy(id = 0L, momentId = momentId, sortOrder = index)
                }
            )
        }
    }

    @Query("SELECT * FROM moment_tag")
    fun observeAllTags(): Flow<List<MomentTagEntity>>

    @Query("SELECT * FROM moment_tag")
    suspend fun getAllTags(): List<MomentTagEntity>

    @Query("SELECT * FROM moment_tag WHERE moment_id = :momentId")
    suspend fun getTagsForMoment(momentId: Long): List<MomentTagEntity>

    @Query(
        "UPDATE moment_tag SET tag_name = :newName, normalized_name = :normalized, " +
            "tag_type = :tagType WHERE normalized_name = :oldNormalized"
    )
    suspend fun renameTagGlobally(
        oldNormalized: String,
        newName: String,
        normalized: String,
        tagType: String
    )

    @Query("UPDATE moment_tag SET tag_type = :tagType WHERE normalized_name = :normalized")
    suspend fun setTagTypeGlobally(normalized: String, tagType: String)

    @Query("DELETE FROM moment_tag WHERE moment_id = :momentId AND normalized_name = :normalized")
    suspend fun deleteTagFromMoment(momentId: Long, normalized: String)

    @Query("UPDATE moment_tag SET user_confirmed = 1 WHERE normalized_name = :normalized")
    suspend fun confirmTagName(normalized: String)

    @Query(
        "UPDATE moment_tag SET tag_name = :name, tag_type = :tagType, source = :source, " +
            "user_confirmed = :confirmed WHERE moment_id = :momentId AND normalized_name = :normalized"
    )
    suspend fun updateTagRow(
        momentId: Long,
        normalized: String,
        name: String,
        tagType: String,
        source: String,
        confirmed: Boolean
    )

    @Query(
        "INSERT OR IGNORE INTO moment_tag " +
            "(moment_id, tag_name, normalized_name, tag_type, source, user_confirmed) " +
            "VALUES (:momentId, :name, :normalized, :tagType, :source, 1)"
    )
    suspend fun addConfirmedTag(
        momentId: Long,
        name: String,
        normalized: String,
        tagType: String,
        source: String
    )

    @Query(
        "DELETE FROM moment_tag WHERE normalized_name = :sourceNormalized " +
            "AND moment_id IN (SELECT moment_id FROM moment_tag WHERE normalized_name = :targetNormalized)"
    )
    suspend fun deleteConflictingTags(sourceNormalized: String, targetNormalized: String)

    @Transaction
    suspend fun mergeTags(
        sourceNormalized: String,
        targetNormalized: String,
        targetName: String,
        targetType: String
    ) {
        deleteConflictingTags(sourceNormalized, targetNormalized)
        renameTagGlobally(sourceNormalized, targetName, targetNormalized, targetType)
        clearDismissed(sourceNormalized)
        clearDismissed(targetNormalized)
    }

    /**
     * Saves only what the user confirmed. "We noticed" suggestions live outside
     * `moment_tag`; they become rows only when kept. A diff keeps existing
     * kinds and confirmations instead of clearing and re-inserting everything.
     */
    @Transaction
    suspend fun saveMomentWithTags(moment: MomentEntity, tags: List<MomentTagEntity>): Long {
        val momentId = upsertMoment(moment.copy(updatedAt = System.currentTimeMillis()))
        val incoming = tags.map {
            val clean = it.tagName.trim()
            it.copy(
                id = 0L,
                momentId = momentId,
                tagName = clean,
                normalizedName = clean.lowercase()
            )
        }.filter { it.tagName.isNotBlank() }
            .distinctBy { it.normalizedName }
            .associateBy { it.normalizedName }
        val existing = getTagsForMoment(momentId).associateBy { it.normalizedName }

        existing.keys.filter { it !in incoming.keys }.forEach { normalized ->
            deleteTagFromMoment(momentId, normalized)
        }
        incoming.values.forEach { tag ->
            val old = existing[tag.normalizedName]
            if (old == null) {
                insertTags(listOf(tag))
            } else {
                updateTagRow(
                    momentId = momentId,
                    normalized = tag.normalizedName,
                    name = tag.tagName,
                    tagType = tag.tagType,
                    source = old.source,
                    confirmed = old.userConfirmed || tag.userConfirmed
                )
            }
        }
        return momentId
    }

    // ------------------------------------------------------------------
    // Dismissed "We noticed" suggestions
    // ------------------------------------------------------------------

    @Query("SELECT * FROM dismissed_suggestion")
    fun observeDismissedSuggestions(): Flow<List<DismissedSuggestionEntity>>

    @Query("SELECT * FROM dismissed_suggestion")
    suspend fun getAllDismissedSuggestions(): List<DismissedSuggestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun dismissSuggestion(suggestion: DismissedSuggestionEntity)

    @Query("DELETE FROM dismissed_suggestion WHERE normalized_name = :normalized")
    suspend fun clearDismissed(normalized: String)

    @Query("DELETE FROM dismissed_suggestion")
    suspend fun deleteAllDismissedSuggestions()

    /** Removes text/audio while keeping the date, tags and rain-room mark. */
    @Transaction
    suspend fun letGoOfMoment(moment: MomentEntity) {
        upsertMoment(
            moment.copy(
                bodyText = null,
                audioFileName = null,
                audioDurationMs = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        clearPhotosForMoment(moment.id)
    }

    // ------------------------------------------------------------------
    // Chapters
    // ------------------------------------------------------------------

    @Query("SELECT * FROM chapter ORDER BY start_date DESC")
    fun observeChapters(): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapter ORDER BY start_date DESC")
    suspend fun getAllChapters(): List<ChapterEntity>

    @Query("SELECT * FROM chapter WHERE id = :chapterId")
    suspend fun getChapter(chapterId: Long): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity): Long

    @Update
    suspend fun updateChapter(chapter: ChapterEntity)

    @Query("DELETE FROM chapter WHERE id = :chapterId")
    suspend fun deleteChapter(chapterId: Long)

    // ------------------------------------------------------------------
    // Chapter membership overrides
    // ------------------------------------------------------------------

    @Query("SELECT * FROM moment_chapter_override")
    fun observeChapterOverrides(): Flow<List<MomentChapterOverrideEntity>>

    @Query("SELECT * FROM moment_chapter_override")
    suspend fun getAllChapterOverrides(): List<MomentChapterOverrideEntity>

    @Query("SELECT * FROM moment_chapter_override WHERE moment_id = :momentId")
    suspend fun getChapterOverridesForMoment(momentId: Long): List<MomentChapterOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapterOverride(item: MomentChapterOverrideEntity)

    @Query(
        "DELETE FROM moment_chapter_override " +
            "WHERE moment_id = :momentId AND chapter_id = :chapterId"
    )
    suspend fun deleteChapterOverride(momentId: Long, chapterId: Long)

    @Query("DELETE FROM moment_chapter_override")
    suspend fun deleteAllChapterOverrides()

    // ------------------------------------------------------------------
    // Open When envelopes
    // ------------------------------------------------------------------

    @Query("SELECT * FROM open_when_envelope ORDER BY unlock_date ASC")
    fun observeEnvelopes(): Flow<List<OpenWhenEnvelopeEntity>>

    @Query("SELECT * FROM open_when_envelope ORDER BY unlock_date ASC")
    suspend fun getAllEnvelopes(): List<OpenWhenEnvelopeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEnvelope(envelope: OpenWhenEnvelopeEntity): Long

    @Update
    suspend fun updateEnvelope(envelope: OpenWhenEnvelopeEntity)

    @Query("DELETE FROM open_when_envelope WHERE id = :id")
    suspend fun deleteEnvelope(id: Long)
}
