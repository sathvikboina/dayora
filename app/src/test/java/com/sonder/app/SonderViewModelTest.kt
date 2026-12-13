package com.sonder.app

import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.DismissedSuggestionEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import com.sonder.app.data.repository.MomentRepository
import com.sonder.app.data.repository.VaultSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SonderViewModelTest {

    private class FakeMomentRepository : MomentRepository {
        private val moments = mutableListOf<MomentEntity>()
        private val tags = mutableListOf<MomentTagEntity>()
        private val photos = mutableListOf<MomentPhotoEntity>()
        private val chapters = mutableListOf<ChapterEntity>()
        private val envelopes = mutableListOf<OpenWhenEnvelopeEntity>()
        private val dayMoods = mutableListOf<DayMoodEntity>()
        private val dismissed = mutableListOf<DismissedSuggestionEntity>()
        private val snapshotFlow = MutableStateFlow(emptySnapshot())
        private var nextId = 1L

        private fun emptySnapshot() = VaultSnapshot(
            goodDayCount = moments.count { it.isGoodDay && !it.isRainRoom },
            totalMomentCount = moments.count { !it.isRainRoom },
            firstMomentIsoDate = moments.minOfOrNull { it.localDate },
            allMoments = moments.toList(),
            rainRoomMoments = moments.filter { it.isRainRoom },
            unsentMoments = moments.filter { it.isUnsent },
            allTags = tags.toList(),
            allPhotos = photos.toList(),
            chapters = chapters.toList(),
            envelopes = envelopes.toList(),
            dayMoods = dayMoods.toList(),
            dismissedSuggestions = dismissed.toList(),
            chapterOverrides = emptyList()
        )

        private fun emit() {
            snapshotFlow.value = emptySnapshot()
        }

        override fun observeVaultSnapshot(): Flow<VaultSnapshot> = snapshotFlow
        override suspend fun getMomentById(id: Long) = moments.find { it.id == id }
        override suspend fun getMomentsForDate(isoDate: String) = moments.filter { it.localDate == isoDate }
        override suspend fun getTagsForMoment(momentId: Long) = tags.filter { it.momentId == momentId }
        override suspend fun getPhotosForMoment(momentId: Long) = photos.filter { it.momentId == momentId }
        override suspend fun getAllMomentsOnce() = moments.toList()
        override suspend fun getAllTagsOnce() = tags.toList()
        override suspend fun getAllPhotosOnce() = photos.toList()
        override suspend fun getAllChaptersOnce() = chapters.toList()
        override suspend fun getAllEnvelopesOnce() = envelopes.toList()
        override suspend fun getAllDayMoodsOnce() = dayMoods.toList()
        override suspend fun searchMoments(query: String, limit: Int) =
            moments.filter { it.body.contains(query, ignoreCase = true) }.take(limit)

        override suspend fun insertMoment(moment: MomentEntity): Long {
            val id = if (moment.id == 0L) nextId++ else moment.id
            moments.add(moment.copy(id = id))
            emit()
            return id
        }

        override suspend fun updateMoment(moment: MomentEntity) {
            val idx = moments.indexOfFirst { it.id == moment.id }
            if (idx >= 0) moments[idx] = moment
            emit()
        }

        override suspend fun deleteMoment(moment: MomentEntity) {
            moments.removeAll { it.id == moment.id }
            emit()
        }

        override suspend fun replaceTagsForMoment(momentId: Long, tags: List<MomentTagEntity>) {
            this.tags.removeAll { it.momentId == momentId }
            this.tags.addAll(tags)
            emit()
        }

        override suspend fun replacePhotosForMoment(momentId: Long, photos: List<MomentPhotoEntity>) {
            this.photos.removeAll { it.momentId == momentId }
            this.photos.addAll(photos)
            emit()
        }

        override suspend fun confirmTag(normalized: String) {}
        override suspend fun renameTag(oldNormalized: String, newName: String, newNormalized: String, newType: String?) {}
        override suspend fun removeTagFromMoment(momentId: Long, normalized: String) {}
        override suspend fun mergeTags(sourceNormalized: String, targetNormalized: String) {}
        override suspend fun setChapterOverride(momentId: Long, chapterId: Long?) {}
        override suspend fun clearChapterOverridesForChapter(chapterId: Long) {}
        override suspend fun insertChapter(chapter: ChapterEntity): Long = 1L
        override suspend fun updateChapter(chapter: ChapterEntity) {}
        override suspend fun deleteChapter(chapter: ChapterEntity) {}
        override suspend fun insertEnvelope(envelope: OpenWhenEnvelopeEntity): Long = 1L
        override suspend fun updateEnvelope(envelope: OpenWhenEnvelopeEntity) {}
        override suspend fun deleteEnvelope(envelope: OpenWhenEnvelopeEntity) {}
        override suspend fun upsertDayMood(dayMood: DayMoodEntity) {}
        override suspend fun dismissSuggestion(entity: DismissedSuggestionEntity) {}
        override suspend fun deleteAllData() {
            moments.clear()
            tags.clear()
            photos.clear()
            emit()
        }
    }

    @Test
    fun `fake repository tracks inserted and deleted moments in vault snapshot`() = runBlocking {
        val repo = FakeMomentRepository()
        val id = repo.insertMoment(
            MomentEntity(
                localDate = "2026-12-13",
                body = "Quiet morning coffee",
                isGoodDay = true,
                createdAt = 1000L
            )
        )
        val snapshot = repo.observeVaultSnapshot().first()
        assertEquals(1, snapshot.totalMomentCount)
        assertEquals(1, snapshot.goodDayCount)
        assertNotNull(repo.getMomentById(id))

        repo.deleteMoment(snapshot.allMoments.first())
        assertNull(repo.getMomentById(id))
        assertEquals(0, repo.observeVaultSnapshot().first().totalMomentCount)
    }
}
