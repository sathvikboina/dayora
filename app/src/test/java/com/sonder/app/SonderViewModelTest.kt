package com.sonder.app

import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.repository.MomentRepository
import com.sonder.app.data.repository.VaultSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SonderViewModelTest {

    private class FakeMomentRepository : MomentRepository {
        private val moments = mutableListOf<MomentEntity>()
        private val snapshotFlow = MutableStateFlow(emptySnapshot())

        private fun emptySnapshot() = VaultSnapshot(
            goodDayCount = moments.count { it.isGoodDay && !it.isRainRoom },
            totalMomentCount = moments.count { !it.isRainRoom },
            firstMomentIsoDate = moments.minOfOrNull { it.localDate },
            allMoments = moments.toList(),
            rainRoomMoments = moments.filter { it.isRainRoom },
            unsentMoments = moments.filter { it.isUnsent },
            allTags = emptyList(),
            allPhotos = emptyList(),
            chapters = emptyList(),
            envelopes = emptyList(),
            dayMoods = emptyList(),
            dismissedSuggestions = emptyList(),
            chapterOverrides = emptyList()
        )

        fun addMoment(moment: MomentEntity) {
            moments.add(moment)
            snapshotFlow.value = emptySnapshot()
        }

        override fun observeVaultSnapshot(): Flow<VaultSnapshot> = snapshotFlow
    }

    @Test
    fun `fake repository tracks inserted moments in vault snapshot`() = runBlocking {
        val repo = FakeMomentRepository()
        repo.addMoment(
            MomentEntity(
                id = 1L,
                localDate = "2026-12-13",
                body = "Quiet morning coffee",
                isGoodDay = true,
                createdAt = 1000L
            )
        )
        val snapshot = repo.observeVaultSnapshot().first()
        assertEquals(1, snapshot.totalMomentCount)
        assertEquals(1, snapshot.goodDayCount)
    }
}
