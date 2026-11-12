package com.phubv.oneboard.data.library

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Table `track`: cache of the MediaStore MP3 list (api.md §5). Online items are never stored. */
@Entity(tableName = "track", indices = [Index("title")])
data class TrackEntity(
    @PrimaryKey val mediaStoreId: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    val dateAdded: Long,
)
