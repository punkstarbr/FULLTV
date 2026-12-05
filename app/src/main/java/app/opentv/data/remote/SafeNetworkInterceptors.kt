/*
 * This file is part of OpenTV.
 * Copyright (C) 2026 The OpenTV Contributors
 * Licensed under the GNU General Public License v3.0 or later.
 */
package app.opentv.data.remote

import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.Response

/** Reuses only the address answers already checked by the request-destination policy. */
class PinnedPublicDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        NetworkDestinationPolicy.pinnedPublicAddresses(hostname)
            ?: throw UnknownHostException("Host is not allowed by the network destination policy.")
}

/** Runs before DNS/socket creation for each initial application request. */
class SafeNetworkRequestInterceptor(
    private val allowPublicCrossOriginRedirects: Boolean = false,
    private val allowM3uHttpStreams: Boolean = false,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val rawUrl = request.url.toString()
        val allowM3uHttp = allowM3uHttpStreams &&
            request.header(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER).equals("true", ignoreCase = true)
        val scope = request.tag(NetworkDestinationPolicy.RequestScope::class.java)
            ?: if (allowM3uHttp) {
                NetworkDestinationPolicy.mediaScopeFor(
                    rawUrl,
                    rawUrl.takeIf(NetworkDestinationPolicy::isTrustedOrigin),
                    allowPublicCrossOriginRedirects,
                )
            } else {
                NetworkDestinationPolicy.scopeFor(
                    rawUrl,
                    rawUrl.takeIf(NetworkDestinationPolicy::isTrustedOrigin),
                    allowPublicCrossOriginRedirects,
                )
            }
        val allowed = if (scope?.allowHttpM3uStreams == true) {
            NetworkDestinationPolicy.isAllowedMediaRequest(rawUrl, scope)
        } else {
            NetworkDestinationPolicy.isAllowedHttpsRequest(rawUrl, scope)
        }
        if (!allowed) {
            throw IOException("The network destination is not allowed.")
        }
        // Application interceptors run once for an OkHttp call; carrying the scope in the request
        // tag makes it available to every network-interceptor invocation during redirect handling.
        val scopedRequest = request.newBuilder()
            .removeHeader(NetworkDestinationPolicy.M3U_HTTP_ALLOW_HEADER)
            .tag(NetworkDestinationPolicy.RequestScope::class.java, scope)
            .build()
        return NetworkDestinationPolicy.withDnsScope(scope) {
            chain.proceed(scopedRequest)
        }
    }
}

/** Validates redirects; cross-origin hops are only possible to public HTTPS for media clients. */
class SafeNetworkRedirectInterceptor(
    private val allowPublicCrossOriginRedirects: Boolean = false,
    private val allowM3uHttpStreams: Boolean = false,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val scope = request.tag(NetworkDestinationPolicy.RequestScope::class.java)
            ?: NetworkDestinationPolicy.scopeFor(
                request.url.toString(),
                request.url.toString().takeIf(NetworkDestinationPolicy::isTrustedOrigin),
                allowPublicCrossOriginRedirects,
            )
        val mediaScope = allowM3uHttpStreams && scope?.allowHttpM3uStreams == true
        val allowedCurrent = if (mediaScope) {
            NetworkDestinationPolicy.isAllowedMediaRequest(request.url.toString(), scope)
        } else {
            NetworkDestinationPolicy.isAllowedHttpsRequest(request.url.toString(), scope)
        }
        if (!allowedCurrent) {
            throw IOException("The network destination is not allowed.")
        }
        val response = chain.proceed(request)
        if (!response.isRedirect) return response
        val location = response.header("Location")
        val destination = location?.let(request.url::resolve)
        val permitted = destination != null && if (mediaScope) {
            NetworkDestinationPolicy.isAllowedMediaRequest(destination.toString(), scope)
        } else {
            NetworkDestinationPolicy.isAllowedRedirect(destination.toString(), scope)
        }
        if (!permitted) {
            response.close()
            throw IOException("The network redirect destination is not allowed.")
        }
        return response
    }
}
