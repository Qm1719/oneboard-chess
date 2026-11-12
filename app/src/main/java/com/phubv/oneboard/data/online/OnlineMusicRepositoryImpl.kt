package com.phubv.oneboard.data.online

import com.phubv.oneboard.domain.model.AppError
import com.phubv.oneboard.domain.model.RadioStation
import com.phubv.oneboard.domain.model.Result
import com.phubv.oneboard.domain.model.Track
import com.phubv.oneboard.domain.repo.OnlineMusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException

/**
 * [OnlineMusicRepository] over Retrofit (api.md §3.2, §3.2b). Only this layer catches network and
 * parsing exceptions. It logs nothing: a Jamendo body repeats the `client_id`.
 *
 * @param clientId the Jamendo key from `BuildConfig`; blank means "not set up" and no Jamendo call.
 * @param hosts Radio Browser mirrors, tried in order on a connection failure.
 * @param retryDelayMs pause before the one repeat of a Jamendo search that came back empty.
 */
class OnlineMusicRepositoryImpl(
    private val jamendo: JamendoApi,
    private val radio: RadioBrowserApi,
    private val clientId: String,
    private val credit: CreditFormatter,
    private val hosts: List<String> = RadioBrowserHosts.default,
    private val retryDelayMs: Long = EMPTY_RETRY_DELAY_MS,
) : OnlineMusicRepository {

    /** The mirror that answered last; tried first next time. */
    @Volatile
    private var preferredHost = 0

    override val songsConfigured: Boolean get() = clientId.isNotBlank()

    override suspend fun searchTracks(query: String): Result<List<Track>, AppError> {
        if (!songsConfigured) return Result.Err(AppError.ApiKeyMissing)
        // Decision of 2026-11-12: Jamendo sometimes answers a good query with "success" and no results
        // (about one in four tries on the day of the check). One repeat usually returns them.
        var last: Result<List<Track>, AppError> = Result.Ok(emptyList())
        for (attempt in 1..MAX_SONG_ATTEMPTS) {
            last = fetchTracks(query)
            if (last !is Result.Ok || last.value.isNotEmpty()) return last
            if (attempt < MAX_SONG_ATTEMPTS) delay(retryDelayMs)
        }
        return last
    }

    private suspend fun fetchTracks(query: String): Result<List<Track>, AppError> = try {
        val response = jamendo.tracks(clientId, query, SONG_LIMIT, SONG_AUDIO_FORMAT)
        val headers = response.headers
        if (headers.status.equals("success", ignoreCase = true)) {
            Result.Ok(response.results.mapNotNull { it.toTrackOrNull(credit) })
        } else {
            Result.Err(headers.toError())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Err(e.toAppError(keyed = true))
    }

    override suspend fun searchStations(name: String?, tag: String?): Result<List<RadioStation>, AppError> =
        onSomeHost { host ->
            val found = radio.search(
                url = RadioBrowserHosts.searchUrl(host),
                name = name,
                tag = tag,
                hideBroken = true,
                order = "clickcount",
                reverse = true,
                limit = STATION_LIMIT,
            )
            found.mapNotNull { it.toStationOrNull() }.distinctBy { it.uuid }
        }

    override suspend fun reportStationStart(station: RadioStation): Result<Unit, AppError> =
        onSomeHost { host -> radio.click(RadioBrowserHosts.clickUrl(host, station.uuid)) }

    /** Runs [call] on each mirror in turn until one answers; the last failure is returned if all fail. */
    private suspend fun <T> onSomeHost(call: suspend (host: String) -> T): Result<T, AppError> {
        var failure: AppError = AppError.Offline
        val start = preferredHost
        for (step in hosts.indices) {
            val index = (start + step) % hosts.size
            try {
                val value = call(hosts[index])
                preferredHost = index
                return Result.Ok(value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e.toAppError(keyed = false)
                // A bad answer would be the same on the next mirror; only a failed connection or a 5xx moves on.
                if (failure == AppError.Unknown) break
            }
        }
        return Result.Err(failure)
    }

    private fun JamendoHeaders.toError(): AppError = when {
        code == CODE_INVALID_CLIENT_ID -> AppError.ApiKeyRejected
        RATE_LIMIT_WORDS.any { errorMessage.contains(it, ignoreCase = true) } -> AppError.RateLimited
        else -> AppError.Service(code)
    }

    private companion object {
        const val SONG_LIMIT = 20
        const val STATION_LIMIT = 30
        const val SONG_AUDIO_FORMAT = "mp32"
        const val MAX_SONG_ATTEMPTS = 2
        const val EMPTY_RETRY_DELAY_MS = 500L

        /** `headers.code` for "Invalid Client Id", seen live for a blank and for a wrong key. */
        const val CODE_INVALID_CLIENT_ID = 5

        /** The rate-limit code was not reachable in the live check, so the message is matched too. */
        val RATE_LIMIT_WORDS = listOf("rate limit", "too many", "quota")
    }
}

/**
 * The error table of api.md §3.2 and §3.2b. [keyed] is true for Jamendo: 401 and 403 mean the key
 * was refused. A call timeout is an [InterruptedIOException], like a socket timeout.
 */
internal fun Throwable.toAppError(keyed: Boolean): AppError = when (this) {
    is HttpException -> when {
        keyed && (code() == 401 || code() == 403) -> AppError.ApiKeyRejected
        code() == 429 -> AppError.RateLimited
        else -> AppError.Service(code())
    }
    is InterruptedIOException -> AppError.Timeout
    is IOException -> AppError.Offline
    else -> AppError.Unknown
}
