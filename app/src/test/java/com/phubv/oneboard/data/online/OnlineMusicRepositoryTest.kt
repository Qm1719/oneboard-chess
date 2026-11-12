package com.phubv.oneboard.data.online

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.Result
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

// AC-27 (every error row of api.md §3.2), AC-39 (host fallback, filter, click), AC-30 (blank key → no call)
class OnlineMusicRepositoryTest {

    private val credit = CreditFormatter { "$it · Music from Jamendo" }

    private fun dto(id: String, audio: String? = "https://a.example/$id") =
        JamendoTrackDto(id = id, name = "Song $id", artistName = "Artist", duration = 60, audio = audio)

    private fun success(vararg tracks: JamendoTrackDto) = JamendoResponse(
        headers = JamendoHeaders(status = "success"),
        results = tracks.toList(),
    )

    private fun failed(code: Int, message: String = "") = JamendoResponse(
        headers = JamendoHeaders(status = "failed", code = code, errorMessage = message),
    )

    private fun http(code: Int) = HttpException(Response.error<Any>(code, "".toResponseBody()))

    /** A Jamendo API that answers from a script; each call takes the next step (the last one repeats). */
    private class ScriptedJamendo(private vararg val steps: () -> JamendoResponse) : JamendoApi {
        var calls = 0
            private set
        var lastClientId: String? = null
        var lastSearch: String? = null
        var lastLimit = 0
        var lastAudioFormat: String? = null

        override suspend fun tracks(clientId: String, search: String, limit: Int, audioFormat: String): JamendoResponse {
            lastClientId = clientId
            lastSearch = search
            lastLimit = limit
            lastAudioFormat = audioFormat
            return steps[minOf(calls++, steps.lastIndex)]()
        }
    }

    private class ScriptedRadio(private val onSearch: (String) -> List<StationDto>, private val onClick: (String) -> Unit = {}) : RadioBrowserApi {
        val searchUrls = mutableListOf<String>()
        val clickUrls = mutableListOf<String>()
        var lastName: String? = null
        var lastTag: String? = null
        var lastLimit = 0
        var lastOrder: String? = null
        var lastHideBroken = false

        override suspend fun search(
            url: String, name: String?, tag: String?, hideBroken: Boolean, order: String, reverse: Boolean, limit: Int,
        ): List<StationDto> {
            searchUrls += url
            lastName = name
            lastTag = tag
            lastLimit = limit
            lastOrder = order
            lastHideBroken = hideBroken
            return onSearch(url)
        }

        override suspend fun click(url: String) {
            clickUrls += url
            onClick(url)
        }
    }

    private fun repo(
        jamendo: JamendoApi = ScriptedJamendo({ success() }),
        radio: RadioBrowserApi = ScriptedRadio({ emptyList() }),
        clientId: String = "key",
    ) = OnlineMusicRepositoryImpl(jamendo, radio, clientId, credit, retryDelayMs = 0)

    // ---- Jamendo: AC-27 -----------------------------------------------------------------------

    @Test
    fun blankKey_isApiKeyMissing_withoutAnyCall() = runTest {
        val api = ScriptedJamendo({ success(dto("1")) })
        val repo = repo(api, clientId = "  ")

        assertEquals(false, repo.songsConfigured)
        assertEquals(Result.Err(AppError.ApiKeyMissing), repo.searchTracks("piano"))
        assertEquals(0, api.calls)
    }

    @Test
    fun search_sendsTheSpecifiedParameters_andMapsTheResults() = runTest {
        val api = ScriptedJamendo({ success(dto("1"), dto("2", audio = null), dto("3")) })

        val result = repo(api).searchTracks("piano") as Result.Ok

        assertEquals(listOf("Song 1", "Song 3"), result.value.map { it.title })
        assertEquals("key", api.lastClientId)
        assertEquals("piano", api.lastSearch)
        assertEquals(20, api.lastLimit)
        assertEquals("mp32", api.lastAudioFormat)
        assertEquals(1, api.calls)
    }

    @Test
    fun headersCode5_isApiKeyRejected() = runTest {
        val api = ScriptedJamendo({ failed(5, "Jamendo Api Invalid Client Id Error: Your credential is not authorized.") })
        assertEquals(Result.Err(AppError.ApiKeyRejected), repo(api).searchTracks("x"))
        assertEquals("an error is not repeated", 1, api.calls)
    }

    @Test
    fun otherFailedHeaders_areServiceErrors_andRateLimitWordsAreRateLimited() = runTest {
        assertEquals(Result.Err(AppError.Service(9)), repo(ScriptedJamendo({ failed(9, "Something broke") })).searchTracks("x"))
        assertEquals(Result.Err(AppError.RateLimited), repo(ScriptedJamendo({ failed(7, "Rate limit exceeded") })).searchTracks("x"))
    }

    @Test
    fun httpStatuses_mapToTheErrorTable() = runTest {
        suspend fun errorFor(t: Throwable) = repo(ScriptedJamendo({ throw t })).searchTracks("x")
        assertEquals(Result.Err(AppError.ApiKeyRejected), errorFor(http(401)))
        assertEquals(Result.Err(AppError.ApiKeyRejected), errorFor(http(403)))
        assertEquals(Result.Err(AppError.RateLimited), errorFor(http(429)))
        assertEquals(Result.Err(AppError.Service(503)), errorFor(http(503)))
        assertEquals(Result.Err(AppError.Service(404)), errorFor(http(404)))
    }

    @Test
    fun networkFailures_mapToOfflineTimeoutAndUnknown() = runTest {
        suspend fun errorFor(t: Throwable) = repo(ScriptedJamendo({ throw t })).searchTracks("x")
        assertEquals(Result.Err(AppError.Offline), errorFor(UnknownHostException("api.jamendo.com")))
        assertEquals(Result.Err(AppError.Offline), errorFor(IOException("reset")))
        assertEquals(Result.Err(AppError.Timeout), errorFor(SocketTimeoutException("timeout")))
        assertEquals(Result.Err(AppError.Unknown), errorFor(SerializationException("bad json")))
    }

    // Decision of 2026-11-12: Jamendo answers "success" with no results about one time in four.
    @Test
    fun emptySuccess_isRepeatedOnce_andTheSecondAnswerIsUsed() = runTest {
        val api = ScriptedJamendo({ success() }, { success(dto("1")) })

        val result = repo(api).searchTracks("piano") as Result.Ok

        assertEquals(1, result.value.size)
        assertEquals(2, api.calls)
    }

    @Test
    fun emptyTwice_isNoResults_afterExactlyTwoCalls() = runTest {
        val api = ScriptedJamendo({ success() })

        assertEquals(Result.Ok(emptyList<Any>()), repo(api).searchTracks("zzzz"))
        assertEquals(2, api.calls)
    }

    @Test
    fun nonEmptyFirstAnswer_isNotRepeated() = runTest {
        val api = ScriptedJamendo({ success(dto("1")) })
        repo(api).searchTracks("piano")
        assertEquals(1, api.calls)
    }

    // ---- Radio Browser: AC-39 -----------------------------------------------------------------

    private fun stationDto(uuid: String, ok: Int = 1, url: String = "https://s.example/$uuid", codec: String = "MP3") =
        StationDto(stationuuid = uuid, name = "Station $uuid", urlResolved = url, codec = codec, bitrate = 128, lastcheckok = ok)

    @Test
    fun stationSearch_sendsTheSpecifiedParameters_andFiltersAndDeduplicates() = runTest {
        val api = ScriptedRadio({
            listOf(stationDto("a"), stationDto("b", ok = 0), stationDto("c", url = "http://x/c"), stationDto("a"), stationDto("d", codec = "UNKNOWN"))
        })

        val result = repo(radio = api).searchStations(name = null, tag = "jazz") as Result.Ok

        assertEquals(listOf("a"), result.value.map { it.uuid })
        assertEquals("https://de1.api.radio-browser.info/json/stations/search", api.searchUrls.single())
        assertEquals("jazz", api.lastTag)
        assertEquals(null, api.lastName)
        assertEquals(30, api.lastLimit)
        assertEquals("clickcount", api.lastOrder)
        assertTrue(api.lastHideBroken)
    }

    @Test
    fun connectionFailure_triesTheNextMirror_andRemembersTheOneThatWorked() = runTest {
        val api = ScriptedRadio({ url -> if ("de1" in url) throw IOException("down") else listOf(stationDto("a")) })
        val repo = repo(radio = api)

        assertEquals(1, (repo.searchStations("x", null) as Result.Ok).value.size)
        assertEquals(listOf("de1", "de2"), api.searchUrls.map { it.substringAfter("https://").substringBefore('.') })

        api.searchUrls.clear()
        repo.searchStations("y", null)
        assertEquals("de2 first now", listOf("de2"), api.searchUrls.map { it.substringAfter("https://").substringBefore('.') })
    }

    @Test
    fun everyMirrorDown_isOffline_orTimeout() = runTest {
        assertEquals(Result.Err(AppError.Offline), repo(radio = ScriptedRadio({ throw IOException("down") })).searchStations("x", null))
        assertEquals(Result.Err(AppError.Timeout), repo(radio = ScriptedRadio({ throw SocketTimeoutException() })).searchStations("x", null))
    }

    @Test
    fun serverError_triesTheNextMirror_thenIsAServiceError() = runTest {
        val api = ScriptedRadio({ throw http(503) })
        assertEquals(Result.Err(AppError.Service(503)), repo(radio = api).searchStations("x", null))
        assertEquals(2, api.searchUrls.size)
    }

    @Test
    fun malformedAnswer_isUnknown_andTheOtherMirrorIsNotAsked() = runTest {
        val api = ScriptedRadio({ throw SerializationException("bad") })
        assertEquals(Result.Err(AppError.Unknown), repo(radio = api).searchStations("x", null))
        assertEquals(1, api.searchUrls.size)
    }

    @Test
    fun clickReport_isOneGetToTheUuidUrl() = runTest {
        val api = ScriptedRadio({ emptyList() })

        val result = repo(radio = api).reportStationStart(station(uuid = "abc-123"))

        assertEquals(Result.Ok(Unit), result)
        assertEquals(listOf("https://de1.api.radio-browser.info/json/url/abc-123"), api.clickUrls)
    }

    @Test
    fun clickReport_failureIsReturned_notThrown() = runTest {
        val api = ScriptedRadio({ emptyList() }, onClick = { throw IOException("down") })
        assertEquals(Result.Err(AppError.Offline), repo(radio = api).reportStationStart(station()))
    }
}
