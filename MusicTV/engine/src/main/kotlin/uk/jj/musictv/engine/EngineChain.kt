// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Tries each engine in order and moves on automatically when one fails, so a change on the
 * video site only stops the music if every engine breaks at once. Each result is also checked:
 * a stream link that the server refuses (403) counts as a failure, not a success.
 */
class EngineChain(
    sources: List<DetailsSource>,
    private val client: OkHttpClient = HttpDownloader.defaultClient(),
    private val verifyStreams: Boolean = true,
) {
    @Volatile var sources: List<DetailsSource> = sources
        private set

    data class Health(val ok: Int = 0, val failed: Int = 0, val lastError: String = "", val lastOkAt: Long = 0, val lastFailAt: Long = 0, val streak: Int = 0)

    val health = ConcurrentHashMap<String, Health>()
    private val cache = object : LinkedHashMap<String, VideoDetails>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VideoDetails>?) = size > 40
    }

    /** Reorders engines, e.g. from the signed fix file ("ytdlp-first" while the main engine is broken). */
    fun setOrder(names: List<String>) {
        val byName = sources.associateBy { it.name }
        val ordered = names.mapNotNull { byName[it] } + sources.filter { it.name !in names }
        sources = ordered
    }

    fun details(id: String, useCache: Boolean = true): VideoDetails {
        if (useCache) synchronized(cache) {
            cache[id]?.let { if (System.currentTimeMillis() - it.fetchedAt < 4 * 3600_000L) return it }
        }
        // An engine goes to the back of the queue for 10 minutes once it's failed on two songs running. One odd
        // song (taken down, or a link that went stale) doesn't cost every other song the slower engine.
        val now = System.currentTimeMillis()
        val order = sources.sortedBy { s -> health[s.name]?.let { it.streak >= 2 && now - it.lastFailAt < 600_000 } ?: false }
        val errors = mutableListOf<String>()
        for (s in order) {
            try {
                var d = s.details(id)
                // Only answers the player can use count: separate streams, or HLS (always HLS for live).
                if (d.item.isLive && d.hlsUrl.isBlank()) throw EngineException(s.name, "Live stream without an HLS address")
                if (!d.item.isLive && d.streams.isEmpty() && d.hlsUrl.isBlank()) throw EngineException(s.name, "No playable stream (only a DASH manifest)")
                if (verifyStreams && !d.item.isLive) {
                    var code = check(d)
                    // Links only work from the address that asked for them. A home with both old and new internet
                    // addresses (IPv4 and IPv6) can ask on one and play on the other: fresh links usually fix it.
                    if (code == 403) { d = s.details(id); code = check(d) }
                    if (code !in 200..299) throw EngineException(s.name, "Stream link refused (HTTP $code)")
                }
                mark(s.name, null)
                synchronized(cache) { cache[id] = d }
                return d
            } catch (t: Throwable) {
                mark(s.name, t)
                errors += "${s.name}: ${t.message ?: t.javaClass.simpleName}"
            }
        }
        throw EngineException("all", errors.joinToString(" · ").ifBlank { "No engines available" })
    }

    /** The player couldn't play what [engine] gave: its next turn waits until the others have had a go. */
    fun failed(engine: String, why: String) { if (engine.isNotBlank()) mark(engine, EngineException(engine, why), 2) }

    fun invalidate(id: String) = synchronized(cache) { cache.remove(id) }

    private fun mark(name: String, t: Throwable?, weight: Int = 1) {
        val h = health[name] ?: Health()
        health[name] = if (t == null) h.copy(ok = h.ok + 1, lastOkAt = System.currentTimeMillis(), streak = 0)
        else h.copy(failed = h.failed + 1, lastError = (t.message ?: t.javaClass.simpleName).take(200), lastFailAt = System.currentTimeMillis(), streak = h.streak + weight)
    }

    /** Asks the server for the first byte of the best audio stream: cheap proof the links work. */
    fun playable(d: VideoDetails): Boolean = check(d) in 200..299

    /** HTTP status for the first bytes of the best audio stream (200/206 = fine, 0 = no connection). */
    fun check(d: VideoDetails): Int {
        // The player plays separate streams and HLS. A DASH-only answer can't be played, so it counts as a
        // failure here and the next engine is tried instead of reporting success.
        if (d.streams.isEmpty()) return if (d.hlsUrl.isNotBlank()) 200 else 404
        d.streams.forEach(HttpDownloader::remember)
        val s = d.bestAudio() ?: d.muxed.firstOrNull() ?: d.streams.first()
        return runCatching {
            client.newCall(
                Request.Builder().url(s.url).header("Range", "bytes=0-1").header("User-Agent", HttpDownloader.userAgentFor(s.url)).build()
            ).execute().use { it.code }
        }.getOrDefault(0)
    }
}
