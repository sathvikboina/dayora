package com.sonder.app.data.repository

import com.sonder.app.data.local.dao.MomentDao
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.DismissedSuggestionEntity
import com.sonder.app.data.local.entity.MomentChapterOverrideEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Type-safe snapshot of all Room-backed vault data, assembled without unchecked casts.
 */
data class VaultSnapshot(
    val goodDayCount: Int,
    val totalMomentCount: Int,
    val firstMomentIsoDate: String?,
    val allMoments: List<MomentEntity>,
    val rainRoomMoments: List<MomentEntity>,
    val unsentMoments: List<MomentEntity>,
    val allTags: List<MomentTagEntity>,
    val allPhotos: List<MomentPhotoEntity>,
    val chapters: List<ChapterEntity>,
    val envelopes: List<OpenWhenEnvelopeEntity>,
    val dayMoods: List<DayMoodEntity>,
    val dismissedSuggestions: List<DismissedSuggestionEntity>,
    val chapterOverrides: List<MomentChapterOverrideEntity>
)

private data class MomentCoreSlice(
    val goodDayCount: Int,
    val totalMomentCount: Int,
    val firstMomentIsoDate: String?,
    val allMoments: List<MomentEntity>,
    val rainRoomMoments: List<MomentEntity>
)

private data class MomentAuxSlice(
    val unsentMoments: List<MomentEntity>,
    val allTags: List<MomentTagEntity>,
    val allPhotos: List<MomentPhotoEntity>,
    val chapters: List<ChapterEntity>
)

private data class MomentMetaSlice(
    val envelopes: List<OpenWhenEnvelopeEntity>,
    val dayMoods: List<DayMoodEntity>,
    val dismissedSuggestions: List<DismissedSuggestionEntity>,
    val chapterOverrides: List<MomentChapterOverrideEntity>
)

/**
 * Repository wrapping [MomentDao] to decouple [com.sonder.app.ui.SonderViewModel]
 * from direct Room DAO access and enable unit testing with fakes.
 */
interface MomentRepository {
    fun observeVaultSnapshot(): Flow<VaultSnapshot>

    suspend fun getMomentById(id: Long): MomentEntity?
    suspend fun getMomentsForDate(isoDate: String): List<MomentEntity>
    suspend fun getTagsForMoment(momentId: Long): List<MomentTagEntity>
    suspend fun getPhotosForMoment(momentId: Long): List<MomentPhotoEntity>
    suspend fun getAllMomentsOnce(): List<MomentEntity>
    suspend fun getAllTagsOnce(): List<MomentTagEntity>
    suspend fun getAllPhotosOnce(): List<MomentPhotoEntity>
    suspend fun getAllChaptersOnce(): List<ChapterEntity>
    suspend fun getAllEnvelopesOnce(): List<OpenWhenEnvelopeEntity>
    suspend fun getAllDayMoodsOnce(): List<DayMoodEntity>
    suspend fun searchMoments(query: String, limit: Int = 50): List<MomentEntity>

    suspend fun insertMoment(moment: MomentEntity): Long
    suspend fun updateMoment(moment: MomentEntity)
    suspend fun deleteMoment(moment: MomentEntity)
    suspend fun replaceTagsForMoment(momentId: Long, tags: List<MomentTagEntity>)
    suspend fun replacePhotosForMoment(momentId: Long, photos: List<MomentPhotoEntity>)
    suspend fun confirmTag(normalized: String)
    suspend fun renameTag(oldNormalized: String, newName: String, newNormalized: String, newType: String?)
    suspend fun removeTagFromMoment(momentId: Long, normalized: String)
    suspend fun mergeTags(sourceNormalized: String, targetNormalized: String)

    suspend fun setChapterOverride(momentId: Long, chapterId: Long?)
    suspend fun clearChapterOverridesForChapter(chapterId: Long)
    suspend fun insertChapter(chapter: ChapterEntity): Long
    suspend fun updateChapter(chapter: ChapterEntity)
    suspend fun deleteChapter(chapter: ChapterEntity)

    suspend fun insertEnvelope(envelope: OpenWhenEnvelopeEntity): Long
    suspend fun updateEnvelope(envelope: OpenWhenEnvelopeEntity)
    suspend fun deleteEnvelope(envelope: OpenWhenEnvelopeEntity)

    suspend fun upsertDayMood(dayMood: DayMoodEntity)
    suspend fun dismissSuggestion(entity: DismissedSuggestionEntity)
    suspend fun deleteAllData()
}

class RoomMomentRepository(private val dao: MomentDao) : MomentRepository {

    override fun observeVaultSnapshot(): Flow<VaultSnapshot> {
        val coreFlow = combine(
            dao.observeGoodDayCount(),
            dao.observeTotalMomentCount(),
            dao.observeFirstMomentIsoDate(),
            dao.observeAllMoments(),
            dao.observeRainRoomMoments()
        ) { goodDays, total, firstIso, allMoments, rainMoments ->
            MomentCoreSlice(goodDays, total, firstIso, allMoments, rainMoments)
        }

        val auxFlow = combine(
            dao.observeUnsentMoments(),
            dao.observeAllTags(),
            dao.observeAllPhotos(),
            dao.observeChapters()
        ) { unsent, tags, photos, chapters ->
            MomentAuxSlice(unsent, tags, photos, chapters)
        }

        val metaFlow = combine(
            dao.observeEnvelopes(),
            dao.observeDayMoods(),
            dao.observeDismissedSuggestions(),
            dao.observeChapterOverrides()
        ) { envelopes, dayMoods, dismissed, overrides ->
            MomentMetaSlice(envelopes, dayMoods, dismissed, overrides)
        }

        return combine(coreFlow, auxFlow, metaFlow) { core, aux, meta ->
            VaultSnapshot(
                goodDayCount = core.goodDayCount,
                totalMomentCount = core.totalMomentCount,
                firstMomentIsoDate = core.firstMomentIsoDate,
                allMoments = core.allMoments,
                rainRoomMoments = core.rainRoomMoments,
                unsentMoments = aux.unsentMoments,
                allTags = aux.allTags,
                allPhotos = aux.allPhotos,
                chapters = aux.chapters,
                envelopes = meta.envelopes,
                dayMoods = meta.dayMoods,
                dismissedSuggestions = meta.dismissedSuggestions,
                chapterOverrides = meta.chapterOverrides
            )
        }
    }

    override suspend fun getMomentById(id: Long) = dao.getMomentById(id)
    override suspend fun getMomentsForDate(isoDate: String) = dao.getMomentsForDate(isoDate)
    override suspend fun getTagsForMoment(momentId: Long) = dao.getTagsForMoment(momentId)
    override suspend fun getPhotosForMoment(momentId: Long) = dao.getPhotosForMoment(momentId)
    override suspend fun getAllMomentsOnce() = dao.getAllMomentsOnce()
    override suspend fun getAllTagsOnce() = dao.getAllTagsOnce()
    override suspend fun getAllPhotosOnce() = dao.getAllPhotosOnce()
    override suspend fun getAllChaptersOnce() = dao.getAllChaptersOnce()
    override suspend fun getAllEnvelopesOnce() = dao.getAllEnvelopesOnce()
    override suspend fun getAllDayMoodsOnce() = dao.getAllDayMoodsOnce()
    override suspend fun searchMoments(query: String, limit: Int) = dao.searchMoments(query, limit)

    override suspend fun insertMoment(moment: MomentEntity) = dao.insertMoment(moment)
    override suspend fun updateMoment(moment: MomentEntity) = dao.updateMoment(moment)
    override suspend fun deleteMoment(moment: MomentEntity) = dao.deleteMoment(moment)
    override suspend fun replaceTagsForMoment(momentId: Long, tags: List<MomentTagEntity>) =
        dao.replaceTagsForMoment(momentId, tags)
    override suspend fun replacePhotosForMoment(momentId: Long, photos: List<MomentPhotoEntity>) =
        dao.replacePhotosForMoment(momentId, photos)
    override suspend fun confirmTag(normalized: String) = dao.confirmTag(normalized)
    override suspend fun renameTag(oldNormalized: String, newName: String, newNormalized: String, newType: String?) =
        dao.renameTag(oldNormalized, newName, newNormalized, newType)
    override suspend fun removeTagFromMoment(momentId: Long, normalized: String) =
        dao.removeTagFromMoment(momentId, normalized)
    override suspend fun mergeTags(sourceNormalized: String, targetNormalized: String) =
        dao.mergeTags(sourceNormalized, targetNormalized)

    override suspend fun setChapterOverride(momentId: Long, chapterId: Long?) =
        dao.setChapterOverride(momentId, chapterId)
    override suspend fun clearChapterOverridesForChapter(chapterId: Long) =
        dao.clearChapterOverridesForChapter(chapterId)
    override suspend fun insertChapter(chapter: ChapterEntity) = dao.insertChapter(chapter)
    override suspend fun updateChapter(chapter: ChapterEntity) = dao.updateChapter(chapter)
    override suspend fun deleteChapter(chapter: ChapterEntity) = dao.deleteChapter(chapter)

    override suspend fun insertEnvelope(envelope: OpenWhenEnvelopeEntity) = dao.insertEnvelope(envelope)
    override suspend fun updateEnvelope(envelope: OpenWhenEnvelopeEntity) = dao.updateEnvelope(envelope)
    override suspend fun deleteEnvelope(envelope: OpenWhenEnvelopeEntity) = dao.deleteEnvelope(envelope)

    override suspend fun upsertDayMood(dayMood: DayMoodEntity) = dao.upsertDayMood(dayMood)
    override suspend fun dismissSuggestion(entity: DismissedSuggestionEntity) = dao.dismissSuggestion(entity)
    override suspend fun deleteAllData() = dao.deleteAllData()
}
