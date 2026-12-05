/*
 * This file is part of OpenTV.
 * Copyright (C) 2026 The OpenTV Contributors
 * Licensed under the GNU General Public License v3.0 or later.
 */
package app.opentv.data.remote

import com.google.common.truth.Truth.assertThat
import java.net.ServerSocket
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class SafeNetworkInterceptorsTest {
    @Test
    fun untrustedPrivateDestinationIsRejectedBeforeTcpConnect() {
        ServerSocket(0).use { listener ->
            listener.soTimeout = 150
            val client = OkHttpClient.Builder()
                .addInterceptor(SafeNetworkRequestInterceptor())
                .build()
            val request = Request.Builder()
                .url("https://127.0.0.1:${listener.localPort}/secret")
                .build()

            val failure = runCatching { client.newCall(request).execute() }.exceptionOrNull()
            assertThat(failure).isInstanceOf(java.io.IOException::class.java)
            assertThat(failure?.message).isEqualTo("The network destination is not allowed.")
            val connected = runCatching { listener.accept().use { true } }
                .getOrDefault(false)
            assertThat(connected).isFalse()
        }
    }

    @Test
    fun m3uHeaderCannotEnableHttpOnARegularClient() {
        val client = OkHttpClient.Builder()
            .addInterceptor(SafeNetworkRequestInterceptor())
            .build()
        val request = Request.Builder()
            .url("http://8.8.8.8/live.ts")
            .header(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER, "true")
            .build()

        val failure = runCatching { client.newCall(request).execute() }.exceptionOrNull()
        assertThat(failure).isInstanceOf(java.io.IOException::class.java)
        assertThat(failure?.message).isEqualTo("The network destination is not allowed.")
    }

    @Test
    fun m3uClientStillRejectsPrivateHttpDestinationsBeforeTcpConnect() {
        ServerSocket(0).use { listener ->
            listener.soTimeout = 150
            val client = OkHttpClient.Builder()
                .addInterceptor(SafeNetworkRequestInterceptor(allowM3uHttpStreams = true))
                .build()
            val request = Request.Builder()
                .url("http://127.0.0.1:${listener.localPort}/private")
                .header(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER, "true")
                .build()

            val failure = runCatching { client.newCall(request).execute() }.exceptionOrNull()
            assertThat(failure).isInstanceOf(java.io.IOException::class.java)
            assertThat(failure?.message).isEqualTo("The network destination is not allowed.")
            val connected = runCatching { listener.accept().use { true } }
                .getOrDefault(false)
            assertThat(connected).isFalse()
        }
    }

    @Test
    fun internalM3uAuthorizationHeaderIsRemovedBeforeTheNextInterceptor() {
        var observedHeader: String? = "not-checked"
        val capture = Interceptor { chain ->
            observedHeader = chain.request().header(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("ok".toResponseBody())
                .build()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(SafeNetworkRequestInterceptor(allowM3uHttpStreams = true))
            .addInterceptor(capture)
            .build()
        val request = Request.Builder()
            .url("http://8.8.8.8/live.ts")
            .header(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER, "true")
            .build()

        client.newCall(request).execute().use { response ->
            assertThat(response.code).isEqualTo(200)
        }
        assertThat(observedHeader).isNull()
    }
}
