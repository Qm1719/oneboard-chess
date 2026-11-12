package com.phubv.oneboard.data.online

import okhttp3.Interceptor
import okhttp3.Response

/** Radio Browser asks for a descriptive User-Agent on every request: `OneBoardChess/<versionName>` (AC-39). */
class UserAgentInterceptor(private val userAgent: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response =
        chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
}
