package com.sonder.app.data.local.entity

import androidx.room.Entity
import androidx.room.Fts4

/**
 * Room FTS4 virtual table backed by [MomentEntity] for instant on-device full-text search.
 */
@Fts4(contentEntity = MomentEntity::class)
@Entity(tableName = "moment_fts")
data class MomentFtsEntity(
    val body: String
)
