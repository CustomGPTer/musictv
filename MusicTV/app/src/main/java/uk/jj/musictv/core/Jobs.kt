// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import uk.jj.musictv.MainActivity
import uk.jj.musictv.data.Gone
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Daily self-repair: the signed fix file, the newest backup engine and a real test of both. */
class RepairWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result { Core.repair(); Core.library.prune(Core.settings.value.historyKeepDays); return Result.success() }
}

/**
 * Twice a day: checks the signed catalogue, fetches a new Music TV, and on Android 12 and later installs it while
 * nobody is using the app. If Android wants a press, it waits for the next time Music TV is opened.
 */
class UpdateWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val auto = Core.settings.value.autoUpdate
        val e = runCatching { SelfUpdate.check(applicationContext, fetch = auto) }.getOrNull()
        Core.setUpdate(e?.version)
        if (e == null || !auto) return Result.success()
        if (SelfUpdate.state.value.phase != SelfUpdate.Phase.READY) return Result.retry()
        val idle = !MainActivity.visible && !Playback.active.value && !Party.on.value
        if (idle && Build.VERSION.SDK_INT >= 31 && SelfUpdate.allowed(applicationContext)) SelfUpdate.install(applicationContext, quiet = true)
        return Result.success()
    }
}

/** Weekly: finds saved songs that have been taken down and lines up another copy for each. Daily: new music from followed artists. */
class SongsWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        for (p in Core.profiles.list.value) runCatching { Releases.refresh(p.id) }
        val prefs = applicationContext.getSharedPreferences("musictv_checks", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("songs", 0) > 6.5 * 86_400_000L) {
            for (p in Core.profiles.list.value) runCatching { SongCheck.run(p.id) }
            prefs.edit().putLong("songs", System.currentTimeMillis()).apply()
        }
        runCatching { HomeRow.publish(applicationContext) }
        return Result.success()
    }
}

class BackupWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        if (!Core.settings.value.weeklyBackup) return Result.success()
        return if (runCatching { Backup.save(applicationContext, weekly = true) }.isSuccess) { runCatching { Backup.rotate(applicationContext, Core.settings.value.backupKeep) }; Result.success() } else if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}

/** New albums and singles from the artists someone follows. */
object Releases {
    suspend fun refresh(profile: String) {
        val lib = Core.libraryFor(profile); val year = Calendar.getInstance().get(Calendar.YEAR)
        val follow = lib.value.artists.take(40); if (follow.isEmpty()) return
        val found = ArrayList<uk.jj.musictv.engine.Album>()
        for (a in follow) { runCatching { found += Core.finder.newestFrom(a, year).take(3) }; delay(250) }
        if (found.isEmpty()) return
        // Newest year first, with each artist's newest ahead of everybody's second.
        val byArtist = found.groupBy { it.artist }; val woven = (0 until 3).flatMap { i -> byArtist.values.mapNotNull { it.getOrNull(i) } }.sortedByDescending { it.year.toIntOrNull() ?: 0 }
        lib.update { it.copy(releases = woven.distinctBy { r -> r.id }.take(40)) }
    }
}

/** Checks that saved songs still exist, without asking for their sound. */
object SongCheck {
    private enum class Answer { OK, GONE, UNSURE }

    private fun ask(id: String): Answer = try {
        val u = "https://www.youtube.com/oembed".toHttpUrl().newBuilder().addQueryParameter("url", "https://www.youtube.com/watch?v=$id").addQueryParameter("format", "json").build()
        Core.http.newCall(Request.Builder().url(u).build()).execute().use { when (it.code) { 200 -> Answer.OK; 400, 401, 403, 404 -> Answer.GONE; else -> Answer.UNSURE } }
    } catch (e: Exception) { Answer.UNSURE }

    /** Returns how many songs have gone. */
    suspend fun run(profile: String, limit: Int = 600, progress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val lib = Core.libraryFor(profile); val all = lib.keepers().shuffled().take(limit); var gone = 0
        all.forEachIndexed { i, t ->
            progress(i, all.size)
            when (ask(t.id)) {
                Answer.OK -> lib.notGone(t.id)
                Answer.GONE -> {
                    // Asked twice in different ways before a song is marked: "maybe" is never enough.
                    val really = try { Core.np.track(t.id); false } catch (e: org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException) { true } catch (e: Exception) { false }
                    if (really) { gone++; lib.setGone(Gone(t.id, copyOf(t))) } else lib.notGone(t.id)
                }
                Answer.UNSURE -> {}
            }
            delay(200)
        }
        return gone
    }

    private fun copyOf(t: Track): Track? = runCatching { Core.finder.replacement(t) }.getOrNull()
}

object Jobs {
    fun schedule(c: Context) {
        val wm = WorkManager.getInstance(c)
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val keep = ExistingPeriodicWorkPolicy.KEEP
        wm.enqueueUniquePeriodicWork("repair", keep, PeriodicWorkRequestBuilder<RepairWorker>(1, TimeUnit.DAYS).setConstraints(net).build())
        wm.enqueueUniquePeriodicWork("songs", keep, PeriodicWorkRequestBuilder<SongsWorker>(1, TimeUnit.DAYS).setConstraints(net).setInitialDelay(3, TimeUnit.HOURS).build())
        wm.enqueueUniquePeriodicWork("update", keep, PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build()).build())
        wm.enqueueUniquePeriodicWork("backup", keep, PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS).setInitialDelay(1, TimeUnit.DAYS).build())
    }
}
