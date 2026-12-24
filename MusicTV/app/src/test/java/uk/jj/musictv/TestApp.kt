// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.allowHardware
import coil3.imageDecoderEnabled
import uk.jj.musictv.core.Core
import uk.jj.musictv.player.Playback
import java.io.File

/** Pictures on the web become local test pictures, so screenshots show real images offline. */
object Pics {
    fun file(name: String): String {
        val f = File(System.getProperty("java.io.tmpdir"), "musictvpics/$name").apply { parentFile!!.mkdirs() }
        if (!f.exists()) javaClass.classLoader!!.getResourceAsStream("pics/$name")!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        return "file://" + f.absolutePath
    }
    val byId = HashMap<String, Int>()
}

class TestApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() { super.onCreate(); Core.init(this); Playback.init(this) }
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).allowHardware(false).imageDecoderEnabled(false).components {
        add(object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                val d = chain.request.data as? String
                val n = d?.let { Regex("/vi/([^/]+)/").find(it)?.groupValues?.get(1) }?.let { Pics.byId[it] }
                return if (n != null) chain.withRequest(chain.request.newBuilder().data(Pics.file(if ("hq720" in d) "w$n.jpg" else "c$n.jpg")).build()).proceed() else chain.proceed()
            }
        })
    }.build()
}
