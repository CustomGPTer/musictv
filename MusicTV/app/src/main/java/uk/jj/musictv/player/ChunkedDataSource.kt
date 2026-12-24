// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import uk.jj.musictv.core.Core
import uk.jj.musictv.engine.HttpDownloader

/**
 * The video site slows down or refuses one long open-ended request, so every stream is read in
 * ~8 MB pieces using its own `range` parameter (the same trick the big open-source players use).
 * Each piece is a fresh short request, which keeps playback fast and seeking instant.
 */
@UnstableApi
class ChunkedDataSource(private val upstream: HttpDataSource) : BaseDataSource(true) {

    private var uri: Uri? = null
    private var baseUrl = ""
    private var total = C.LENGTH_UNSET.toLong()
    private var pos = 0L
    private var endExclusive = 0L
    private var chunkLeft = 0L
    private var opened = false
    private var spec: DataSpec? = null

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        uri = dataSpec.uri
        baseUrl = dataSpec.uri.toString()
        val isVideoSite = baseUrl.contains("googlevideo.com/videoplayback")
        if (!isVideoSite) {
            transferInitializing(dataSpec)
            val n = upstream.open(dataSpec.withAdditionalHeaders(mapOf("User-Agent" to HttpDownloader.userAgentFor(baseUrl))))
            opened = true; total = -2   // marker: passthrough
            transferStarted(dataSpec)
            return n
        }
        transferInitializing(dataSpec)
        total = Regex("[?&]clen=(\\d+)").find(baseUrl)?.groupValues?.get(1)?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
        pos = dataSpec.position
        endExclusive = if (dataSpec.length != C.LENGTH_UNSET.toLong()) pos + dataSpec.length
        else if (total > 0) total else Long.MAX_VALUE
        noProgress = 0
        openChunk()
        opened = true
        transferStarted(dataSpec)
        return if (endExclusive == Long.MAX_VALUE) C.LENGTH_UNSET.toLong() else endExclusive - dataSpec.position
    }

    private fun openChunk() {
        val chunkEnd = minOf(pos + CHUNK, endExclusive) - 1
        val sep = if (baseUrl.contains('?')) "&" else "?"
        val url = baseUrl.replace(Regex("[&?]range=[^&]*"), "") + "${sep}range=$pos-$chunkEnd"
        val s = DataSpec.Builder().setUri(url).setPosition(0).setLength(C.LENGTH_UNSET.toLong())
            .setHttpRequestHeaders(mapOf("User-Agent" to HttpDownloader.userAgentFor(baseUrl))).build()
        val got = upstream.open(s)
        chunkLeft = if (got != C.LENGTH_UNSET.toLong()) got else chunkEnd - pos + 1
    }

    /** Re-opens at the same spot when a piece ends early; gives up after a few tries with no new bytes. */
    private var noProgress = 0

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (total == -2L) return upstream.read(buffer, offset, length).also { if (it > 0) bytesTransferred(it) }
        // A loop, not recursion: a server that keeps ending pieces early can't grow the call stack.
        while (true) {
            if (pos >= endExclusive) return C.RESULT_END_OF_INPUT
            if (chunkLeft <= 0) {
                upstream.close()
                if (total > 0 && pos >= total) return C.RESULT_END_OF_INPUT
                openChunk()
                // An empty piece counts as no progress too.
                if (chunkLeft <= 0) {
                    if (total <= 0 && endExclusive == Long.MAX_VALUE) return C.RESULT_END_OF_INPUT
                    if (++noProgress > MAX_NO_PROGRESS) throw java.io.EOFException("The stream ended early at $pos of ${if (total > 0) total else endExclusive} bytes")
                    continue
                }
            }
            val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
            if (n == C.RESULT_END_OF_INPUT || n == 0) {
                // Unknown length: this is the real end. Known length: the piece was cut short, so ask again
                // from here, but only a few times without progress before reporting the truncation.
                if (total <= 0 && endExclusive == Long.MAX_VALUE) return C.RESULT_END_OF_INPUT
                if (++noProgress > MAX_NO_PROGRESS) throw java.io.EOFException("The stream ended early at $pos of ${if (total > 0) total else endExclusive} bytes")
                chunkLeft = 0
                continue
            }
            noProgress = 0
            pos += n; chunkLeft -= n
            bytesTransferred(n)
            return n
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (opened) { opened = false; runCatching { upstream.close() }; transferEnded() }
    }

    class Factory : DataSource.Factory {
        private val http = OkHttpDataSource.Factory(Core.http)   // user agent is set per link in open()
        override fun createDataSource(): DataSource = ChunkedDataSource(http.createDataSource())
    }

    companion object { const val CHUNK = 8L * 1024 * 1024; const val MAX_NO_PROGRESS = 3 }
}
