package com.phubv.oneboard.data.library

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the MP3 files on the device. Throws on a missing permission or a failed query. */
interface DeviceAudioSource {
    suspend fun scan(): List<TrackEntity>
}

/**
 * MediaStore query of OneScreen api.md §1.4: `IS_MUSIC != 0 AND MIME_TYPE = 'audio/mpeg'`. The sort
 * is done by the DAO. An artist of `<unknown>` is stored as null.
 */
class MediaStoreAudioSource(private val context: Context) : DeviceAudioSource {
    override suspend fun scan(): List<TrackEntity> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.MIME_TYPE} = ?"
        val cursor = checkNotNull(
            context.contentResolver.query(collection, projection, selection, arrayOf(MP3_MIME), null),
        ) { "MediaStore returned no cursor" }
        cursor.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val added = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            buildList {
                while (c.moveToNext()) {
                    val mediaId = c.getLong(id)
                    add(
                        scannedTrack(
                            mediaStoreId = mediaId,
                            uri = ContentUris.withAppendedId(collection, mediaId).toString(),
                            title = c.getString(title),
                            artist = c.getString(artist),
                            album = c.getString(album),
                            albumId = c.getLong(albumId),
                            durationMs = c.getLong(duration),
                            dateAdded = c.getLong(added),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        const val MP3_MIME = "audio/mpeg"
    }
}

/** MediaStore uses this literal when a file has no artist tag. */
private const val UNKNOWN_TAG = "<unknown>"

/** Normalises one MediaStore row: blank or `<unknown>` artist and album become null; a blank title gets a placeholder from the caller's string. */
internal fun scannedTrack(
    mediaStoreId: Long,
    uri: String,
    title: String?,
    artist: String?,
    album: String?,
    albumId: Long,
    durationMs: Long,
    dateAdded: Long,
) = TrackEntity(
    mediaStoreId = mediaStoreId,
    uri = uri,
    title = title?.trim().takeUnless { it.isNullOrEmpty() } ?: "",
    artist = artist.cleanTag(),
    album = album.cleanTag(),
    albumId = albumId,
    durationMs = durationMs.coerceAtLeast(0),
    dateAdded = dateAdded,
)

private fun String?.cleanTag(): String? = this?.trim()?.takeUnless { it.isEmpty() || it == UNKNOWN_TAG }
