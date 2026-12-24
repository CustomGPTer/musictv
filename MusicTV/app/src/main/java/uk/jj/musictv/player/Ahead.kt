// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uk.jj.musictv.core.Core
import uk.jj.musictv.engine.StreamOption
import uk.jj.musictv.engine.Track
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads the next few songs ahead, so a short Wi-Fi drop never stops the music and changes are instant.
 * It is a buffer, not a download: a song is deleted once it has been played, and all of it when Music TV starts.
 */
@OptIn(UnstableApi::class)
object Ahead {
    private val dir by lazy { File(Core.app.cacheDir, "ahead").apply { mkdirs() } }
    private val ready = ConcurrentHashMap<String, File>()
    private val busy = ConcurrentHashMap<String, CompletableDeferred<File?>>()
    private var job: Job? = null
    @Volatile private var wanted: List<Track> = emptyList()

    fun clear() { runCatching { dir.listFiles()?.forEach { it.delete() } }; ready.clear() }

    fun file(id: String): File? = ready[id]?.takeIf { it.exists() && it.length() > 0 }
    fun drop(id: String) { ready.remove(id)?.delete() }

    /** Which songs should be here: [keep] (playing now and the one before) stay; [next] are fetched in order. */
    fun want(keep: List<String>, next: List<Track>) {
        wanted = next.filter { !it.isLocal }
        val stay = keep.toSet() + wanted.map { it.id }
        ready.keys.filter { it !in stay }.forEach { drop(it) }
        if (job?.isActive == true) return
        job = Core.scope.launch {
            while (isActive) {
                val t = wanted.firstOrNull { file(it.id) == null && it.id !in failed } ?: break
                fetch(t)
            }
        }
    }

    private val failed: MutableSet<String> = java.util.Collections.newSetFromMap(ConcurrentHashMap())
    fun retry() { failed.clear() }

    /** Waits for a song that's on its way (or gives up after [ms]). */
    suspend fun await(id: String, ms: Long): File? { file(id)?.let { return it }; val d = busy[id] ?: return null; return kotlinx.coroutines.withTimeoutOrNull(ms) { d.await() } }

    private fun fetch(t: Track) {
        val done = CompletableDeferred<File?>(); busy[t.id] = done
        val f = File(dir, "${t.id}.part"); val out = File(dir, "${t.id}.audio")
        val r = runCatching {
            if (dir.usableSpace < 120L * 1024 * 1024) error("The TV is nearly full")
            val id = Core.library.value.swaps[t.id]?.id ?: t.id
            val s = audioFor(Core.chain.details(id).audioOnly) ?: error("No sound")
            val src = ChunkedDataSource.Factory().createDataSource()
            try {
                src.open(DataSpec(Uri.parse(s.url)))
                f.outputStream().use { o -> val b = ByteArray(64 * 1024); var n: Int; var all = 0L
                    while (true) { n = src.read(b, 0, b.size); if (n < 0) break; o.write(b, 0, n); all += n; if (all > 60L * 1024 * 1024) error("Too long to load ahead"); if (wanted.none { it.id == t.id }) error("No longer next") } }
            } finally { runCatching { src.close() } }
            check(f.length() > 10_000 && (s.sizeBytes <= 0 || f.length() >= s.sizeBytes * 0.98))
            out.delete(); check(f.renameTo(out)); out
        }.onFailure { f.delete(); if (wanted.any { w -> w.id == t.id }) failed += t.id }.getOrNull()
        if (r != null) ready[t.id] = r
        busy.remove(t.id); done.complete(r)
    }

    /** Set when this TV's own Opus decoder has let us down: AAC is used instead until Music TV is next opened. */
    @Volatile var noOpus = false

    /** The best sound there is, or a light stream with "Use less data" on. */
    fun audioFor(l: List<StreamOption>): StreamOption? {
        val all = l.filter { it.isOriginalAudio }.ifEmpty { l }
        val own = if (noOpus) all.filter { !it.codec.startsWith("opus") && !it.mime.contains("webm") }.ifEmpty { all } else all
        if (!Core.settings.value.saveData) return own.maxByOrNull { it.bitrate }
        return own.filter { it.bitrate in 45_000..90_000 }.minByOrNull { it.bitrate } ?: own.minByOrNull { it.bitrate }
    }
}
