package com.sonder.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

/**
 * Room FTS4 virtual table backed by [MomentEntity] for instant on-device full-text search.
 */
@Fts4(contentEntity = MomentEntity::class)
@Entity(tableName = "moment_fts")
data class MomentFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Int = 0,
    val body: String
)
