package com.sonder.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One mood record per calendar day, matching the portable shape
 * `{ "date": "YYYY-MM-DD", "moods": ["heavy", "warm"] }`.
 *
 * `moods` is a small CSV of [com.sonder.app.mood.Mood.id] values in tap order,
 * so two-mood days can be split diagonally in the same order the user chose.
 */
@Entity(tableName = "day_mood")
data class DayMoodEntity(
    @PrimaryKey
    @ColumnInfo(name = "local_date")
    val localDate: String,

    @ColumnInfo(name = "moods")
    val moods: String
)
