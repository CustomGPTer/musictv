// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit

/**
 * The only network door for the extractor. No cookies are stored, no account is used,
 * and nothing identifying is sent — just a normal browser user agent.
 */
class HttpDownloader(val client: OkHttpClient = defaultClient()) : Downloader() {

    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val b = Builder().url(request.url()).method(request.httpMethod(), body)
            .header("User-Agent", USER_AGENT)
        // Consent cookie so EU/UK pages render without the cookie wall; nothing personal.
        if (request.url().contains("youtube.com")) b.addHeader("Cookie", "SOCS=CAE=; CONSENT=YES+")
        for ((name, values) in request.headers()) {
            b.removeHeader(name)
            values.forEach { b.addHeader(name, it) }
        }
        client.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("Rate limited", request.url())
            val text = r.body?.string() ?: ""
            return Response(r.code, r.message, r.headers.toMultimap(), text, r.request.url.toString())
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        /** Links must be fetched as the client that asked for them (the same rule NewPipe follows). */
        private val known = java.util.concurrent.ConcurrentHashMap<String, String>()
        private fun key(url: String) = url.replace(Regex("[&?](range|rn)=[^&]*"), "")
        fun remember(s: StreamOption) { if (s.userAgent.isNotBlank()) known[key(s.url)] = s.userAgent }
        fun userAgentFor(url: String): String = known[key(url)]
            ?: if (runCatching { org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.isVisionOsStreamingUrl(url) }.getOrDefault(false))
                org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getVisionOsUserAgent(null)
            else USER_AGENT

        /** True when an error means the video site is refusing this internet connection (VPNs, data-centre addresses). */
        fun looksBlocked(message: String?): Boolean {
            val m = message ?: return false
            return listOf("HTTP 403", "HTTP 429", "not a bot", "Sign in to confirm", "Rate limited", "429", "reCAPTCHA", "ReCaptcha").any { m.contains(it, true) }
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
