package com.phubv.oneboard.data.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

fun trackEntity(id: Long, title: String = "Song $id", artist: String? = "Artist") = TrackEntity(
    mediaStoreId = id,
    uri = "content://media/external/audio/media/$id",
    title = title,
    artist = artist,
    album = null,
    albumId = 0,
    durationMs = 200_000,
    dateAdded = 1,
)

/** In-memory [TrackDao] mirroring the SQL; `sync` is inherited, so the refresh rule itself is under test. */
class FakeTrackDao : TrackDao() {
    val rows = MutableStateFlow<List<TrackEntity>>(emptyList())

    /** Size of every `deleteByIds` call, to check the chunking. */
    val deleteCalls = mutableListOf<Int>()
    var failWith: Exception? = null

    override fun observeAll(): Flow<List<TrackEntity>> = object : Flow<List<TrackEntity>> {
        override suspend fun collect(collector: kotlinx.coroutines.flow.FlowCollector<List<TrackEntity>>) {
            rows.collect { list ->
                failWith?.let { throw it }
                collector.emit(list.sortedWith(compareBy({ it.title.lowercase() }, { it.mediaStoreId })))
            }
        }
    }

    override suspend fun allIds(): List<Long> {
        failWith?.let { throw it }
        return rows.value.map { it.mediaStoreId }
    }

    override suspend fun upsert(tracks: List<TrackEntity>) {
        failWith?.let { throw it }
        val ids = tracks.map { it.mediaStoreId }.toSet()
        rows.value = rows.value.filter { it.mediaStoreId !in ids } + tracks
    }

    override suspend fun deleteByIds(ids: List<Long>) {
        failWith?.let { throw it }
        deleteCalls += ids.size
        rows.value = rows.value.filter { it.mediaStoreId !in ids.toSet() }
    }
}

class FakeDeviceAudioSource(var result: List<TrackEntity> = emptyList()) : DeviceAudioSource {
    var failWith: Exception? = null
    override suspend fun scan(): List<TrackEntity> {
        failWith?.let { throw it }
        return result
    }
}
