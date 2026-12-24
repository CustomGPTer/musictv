// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.HomeRow
import uk.jj.musictv.core.Jobs
import uk.jj.musictv.core.Screen
import uk.jj.musictv.player.Playback

class MusicApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // Android 8's built-in secure connections can crash the whole app when a spare connection is closed (a fault inside
        // its SSL_shutdown). Bringing our own copy of the same library avoids that, and gives older TVs newer encryption too.
        if (android.os.Build.VERSION.SDK_INT <= 28) runCatching { java.security.Security.insertProviderAt(org.conscrypt.Conscrypt.newProvider(), 1) }
        Core.init(this)
        Playback.init(this)
        Jobs.schedule(this)
        // A quick health check at launch (the backup engine is only updated by the daily job, or when a song needs it).
        if (System.currentTimeMillis() - Core.status.value.lastCheck > 6 * 3600_000L) Core.scope.launch { delay(6_000); runCatching { Core.repair(updateEngine = false) } }
        Core.scope.launch { delay(40_000); HomeRow.publish(this@MusicApp) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { Core.http })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (Screen.lowEnd(context)) 0.12 else 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(200L * 1024 * 1024).build() }
        .crossfade(true).build()
}
