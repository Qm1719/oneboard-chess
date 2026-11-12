package com.phubv.oneboard.data.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TrackDao {
    @Query("SELECT * FROM track ORDER BY title COLLATE NOCASE ASC, mediaStoreId ASC")
    abstract fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT mediaStoreId FROM track")
    abstract suspend fun allIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(tracks: List<TrackEntity>)

    @Query("DELETE FROM track WHERE mediaStoreId IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<Long>)

    /**
     * Refresh rule (OneScreen FR-05): upsert what MediaStore returned, delete what it no longer
     * has. Deleted in chunks because older SQLite versions allow only 999 bound variables.
     */
    @Transaction
    open suspend fun sync(scanned: List<TrackEntity>) {
        upsert(scanned)
        val keep = scanned.mapTo(HashSet()) { it.mediaStoreId }
        allIds().filter { it !in keep }.chunked(DELETE_CHUNK).forEach { deleteByIds(it) }
    }

    private companion object {
        const val DELETE_CHUNK = 500
    }
}
