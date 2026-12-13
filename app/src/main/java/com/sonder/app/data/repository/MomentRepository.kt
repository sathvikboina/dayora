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
}
