package com.phubv.oneboard.data.online

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

// AC-39: every Radio Browser request carries User-Agent OneBoardChess/<version>
class UserAgentInterceptorTest {

    @Test
    fun everyRequestCarriesTheUserAgent_withoutTouchingTheNetwork() {
        val seen = mutableListOf<String?>()
        val client = OkHttpClient.Builder()
            .addInterceptor(UserAgentInterceptor("OneBoardChess/0.1.0"))
            .addInterceptor(
                // Stands in for the network: records the header the first interceptor set and answers.
                Interceptor { chain ->
                    seen += chain.request().header("User-Agent")
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("[]".toResponseBody())
                        .build()
                },
            )
            .build()

        repeat(2) {
            client.newCall(Request.Builder().url("https://de1.api.radio-browser.info/json/stations/search").build())
                .execute().close()
        }

        assertEquals(listOf<String?>("OneBoardChess/0.1.0", "OneBoardChess/0.1.0"), seen)
    }
}
