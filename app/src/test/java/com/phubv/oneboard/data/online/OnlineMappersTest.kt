package com.phubv.oneboard.data.online

import com.phubv.oneboard.data.di.NetworkModule
import com.phubv.oneboard.domain.model.TrackIds
import com.phubv.oneboard.domain.model.TrackOrigin
import com.phubv.oneboard.domain.model.toTrack
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// AC-27 (Jamendo DTO → Track), AC-39 (station filter and mapping), AC-30 (nothing logged: no body in a message)
class OnlineMappersTest {

    private val json = NetworkModule.provideJson()
    private val credit = CreditFormatter { "$it · Music from Jamendo" }

    // ---- Jamendo ------------------------------------------------------------------------------

    @Test
    fun jamendoSample_parsesWithUnknownKeys_andMapsToATrackWithCreditLicenceAndPage() {
        val response = json.decodeFromString<JamendoResponse>(JAMENDO_SAMPLE)
        assertEquals("success", response.headers.status)

        val tracks = response.results.mapNotNull { it.toTrackOrNull(credit) }

        assertEquals("the result without audio is skipped", 1, tracks.size)
        with(tracks.single()) {
            assertEquals(TrackIds.online(1347774), id)
            assertEquals(TrackOrigin.ONLINE, origin)
            assertEquals("Etude in G Major", title)
            assertEquals("Alexander Morozov", artist)
            assertEquals(194_000L, durationMs)
            assertTrue(uri.startsWith("https://prod-1.storage.jamendo.com/"))
            assertTrue(artworkUrl!!.startsWith("https://usercontent.jamendo.com"))
            assertEquals("Alexander Morozov · Music from Jamendo", creditLine)
            assertEquals("http://creativecommons.org/licenses/by-nc-nd/3.0/", licenseUrl)
            assertEquals("https://www.jamendo.com/track/1347774", pageUrl)
        }
    }

    @Test
    fun jamendoFailureHeaders_parse() {
        val failed = """{"headers":{"status":"failed","code":5,"error_message":"Jamendo Api Invalid Client Id Error","warnings":"","results_count":0},"results":[]}"""
        val response = json.decodeFromString<JamendoResponse>(failed)
        assertEquals("failed", response.headers.status)
        assertEquals(5, response.headers.code)
        assertTrue(response.results.isEmpty())
    }

    @Test
    fun jamendoId_asANumberOrNonNumeric() {
        assertNull(JamendoTrackDto(id = "abc", audio = "https://a/b").toTrackOrNull(credit))
        val numeric = json.decodeFromString<JamendoTrackDto>("""{"id":77,"name":"n","audio":"https://a/b"}""")
        assertEquals(TrackIds.online(77), numeric.toTrackOrNull(credit)?.id)
    }

    @Test
    fun jamendoAudioOverCleartext_isSkipped() {
        assertNull(JamendoTrackDto(id = "1", audio = "http://a/b").toTrackOrNull(credit))
    }

    // ---- Radio Browser ------------------------------------------------------------------------

    @Test
    fun stationSample_parses_andOnlyTheCheckedOneRemains() {
        val stations = json.decodeFromString<List<StationDto>>(STATIONS_SAMPLE).mapNotNull { it.toStationOrNull() }

        assertEquals(1, stations.size)
        with(stations.single()) {
            assertEquals("d1a54d2e-623e-4970-ab11-35f7b56c5ec3", uuid)
            assertEquals("Classic Vinyl HD", name) // trailing space trimmed
            assertEquals("US", countryCode)
            assertEquals("MP3", codec)
            assertEquals(320, bitrateKbps)
            assertEquals(listOf("1930", "1940", "jazz", "big band"), tags)
            assertTrue(streamUrl.startsWith("https://"))
        }
    }

    private fun dto(
        lastcheckok: Int = 1,
        url: String? = "https://s.example/stream",
        codec: String = "MP3",
        hls: Int = 0,
        favicon: String? = "http://s.example/icon.png",
    ) = StationDto(
        stationuuid = "u", name = "N", urlResolved = url, favicon = favicon, codec = codec,
        bitrate = 128, lastcheckok = lastcheckok, hls = hls,
    )

    @Test
    fun stationFilter_eachRule() {
        assertTrue(dto().toStationOrNull() != null)
        assertNull("last check failed", dto(lastcheckok = 0).toStationOrNull())
        assertNull("empty url", dto(url = "").toStationOrNull())
        assertNull("missing url", dto(url = null).toStationOrNull())
        assertNull("cleartext stream (usesCleartextTraffic is false)", dto(url = "http://s.example/stream").toStationOrNull())
        assertNull("HLS needs a Media3 module that is not approved", dto(hls = 1).toStationOrNull())
        assertNull("codec ExoPlayer is not asked to play", dto(codec = "UNKNOWN").toStationOrNull())
        assertNull(dto(codec = "FLAC").toStationOrNull())
        for (codec in listOf("MP3", "AAC", "AAC+", "OGG", "mp3")) {
            assertTrue("$codec is kept", dto(codec = codec).toStationOrNull() != null)
        }
    }

    @Test
    fun stationIcon_overCleartext_isDropped() {
        assertNull(dto(favicon = "http://s.example/icon.png").toStationOrNull()?.iconUrl)
        assertEquals("https://s.example/i.png", dto(favicon = "https://s.example/i.png").toStationOrNull()?.iconUrl)
    }

    @Test
    fun stationTrack_isLiveWithNoArtistAndNoDuration() {
        val track = station(uuid = "abc", countryCode = "GB", codec = "AAC", bitrate = 96).toTrack()

        assertEquals(TrackOrigin.RADIO, track.origin)
        assertEquals(TrackIds.radio("abc"), track.id)
        assertEquals("Jazz FM", track.title)
        assertNull(track.artist)
        assertEquals(0L, track.durationMs)
        assertEquals("https://stream.example/abc", track.uri)
        assertEquals("GB", track.countryCode)
        assertEquals(96, track.bitrateKbps)
    }

    @Test
    fun trackIds_areStableAndKeepTheOriginsApart() {
        assertEquals(TrackIds.radio("abc"), TrackIds.radio("abc"))
        assertNotEquals(TrackIds.radio("abc"), TrackIds.radio("abd"))
        val online = TrackIds.online(1_347_774)
        val radio = TrackIds.radio("d1a54d2e-623e-4970-ab11-35f7b56c5ec3")
        assertTrue("above any MediaStore id", online > Int.MAX_VALUE)
        assertTrue("above the online range", radio > TrackIds.online(1L shl 38))
        assertTrue(online > 0 && radio > 0)
    }
}
