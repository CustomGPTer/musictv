// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.HomeRow
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.LinkServer
import uk.jj.musictv.core.SelfUpdate
import uk.jj.musictv.engine.Ids
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.Feed
import uk.jj.musictv.ui.MusicRoot
import uk.jj.musictv.ui.Nav
import uk.jj.musictv.ui.Route
import uk.jj.musictv.ui.UpdateFlow
import uk.jj.musictv.ui.UpdatePopup

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        setContent { MusicRoot(this) }
        if (savedInstanceState == null) handle(intent)
        // While music plays here, Music TV's own dim view looks after the screen, so the TV's screensaver stays away.
        lifecycleScope.launch { Playback.active.collect { on -> if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }

    override fun onStart() {
        super.onStart()
        visible = true
        Idle.wake()
        UpdatePopup.onAppOpened()
        Playback.inFront(true)
        LinkServer.startIfLinked(this)
    }

    override fun onResume() {
        super.onResume()
        uk.jj.musictv.ui.SearchState.afterVoice()
        // Back from "Install unknown apps": carry on with the update if it's now allowed.
        if (UpdateFlow.waitingForPermission && SelfUpdate.allowed(this)) { UpdateFlow.waitingForPermission = false; UpdateFlow.start(this) }
    }

    override fun onStop() {
        super.onStop()
        visible = false
        if (!isChangingConfigurations) {
            Playback.inFront(false)
            Core.library.flushAsync()
            // A PIN-locked profile asks again next time, but its music carries on.
            if (Core.profiles.current.locked) Core.lock()
        }
        // A party keeps going with another app on screen; otherwise the phone page rests until Music TV is back.
        if (!uk.jj.musictv.core.Party.on.value) LinkServer.stop()
        Core.scope.launch { runCatching { HomeRow.publish(applicationContext) } }
    }

    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }

    /** The key that woke the dim view: its release is swallowed too, so it can't press what's behind. */
    private var wokeWith = -1

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP && event.keyCode == wokeWith) { wokeWith = -1; return true }
        if (event.action == KeyEvent.ACTION_DOWN && wokeWith == event.keyCode) return true
        // Volume and play keys work without waking the screen.
        val quiet = event.keyCode in setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
        // They're still somebody there, so the screen and "Still listening?" count them.
        if (quiet) { Idle.touch(); return super.dispatchKeyEvent(event) }
        // While the question is up, any button only answers it: Play mustn't pause the music it's asking about.
        if (!Idle.asking && media(event)) { Idle.touch(); return true }
        if (Idle.wake()) { if (event.action == KeyEvent.ACTION_DOWN) wokeWith = event.keyCode; return true }
        return super.dispatchKeyEvent(event)
    }

    /** The remote's own music keys work from every screen. */
    private fun media(e: KeyEvent): Boolean {
        val f: () -> Unit = when (e.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> ({ Playback.toggle() })
            KeyEvent.KEYCODE_MEDIA_PLAY -> ({ Playback.resume() })
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> ({ Playback.pause() })
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> ({ Playback.next() })
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> ({ Playback.previous() })
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> ({ Playback.seekBy(10_000) })
            KeyEvent.KEYCODE_MEDIA_REWIND -> ({ Playback.seekBy(-10_000) })
            else -> return false
        }
        val repeats = e.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || e.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND
        if (e.action == KeyEvent.ACTION_DOWN && (e.repeatCount == 0 || repeats)) f()
        return true
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = if (Idle.wake()) true else super.dispatchTouchEvent(ev)
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { Idle.wake(); return super.dispatchGenericMotionEvent(ev) }

    /** The TV's home-screen row, voice search, shared links and the Now playing card. */
    private fun handle(i: Intent?) {
        i ?: return
        when (i.action) {
            Intent.ACTION_SEARCH, "com.google.android.gms.actions.SEARCH_ACTION", "android.media.action.MEDIA_PLAY_FROM_SEARCH" ->
                i.getStringExtra(SearchManager.QUERY)?.takeIf { it.isNotBlank() }?.let { q -> Core.whenUnlocked { Nav.search(q) } }
            Intent.ACTION_VIEW, Intent.ACTION_SEND -> {
                val d = i.data
                if (d?.scheme == "musictv") Core.whenUnlocked {
                    when (d.host) {
                        "resume" -> { Playback.resumeLast(); Nav.openPlayer() }
                        "mix" -> Feed.playMix(d.getQueryParameter("id") ?: "")
                        "song" -> d.getQueryParameter("v")?.let { openSong(it) }
                    }
                } else Ids.videoId(i.dataString ?: i.getStringExtra(Intent.EXTRA_TEXT) ?: "")?.let { id -> Core.whenUnlocked { openSong(id) } }
            }
        }
        if (i.getBooleanExtra("open_player", false)) Core.whenUnlocked { if (Playback.now.value.track != null) Nav.openPlayer() }
    }

    private fun openSong(id: String) {
        val known = Core.library.value.let { l -> l.history.firstOrNull { it.track.id == id }?.track ?: l.songs.firstOrNull { it.id == id } }
        Core.scope.launch {
            val t = known ?: runCatching { Core.finder.track(id) }.getOrNull() ?: return@launch
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { Playback.play(listOf(t), from = t.title); if (Nav.stack.none { it is Route.Player }) Nav.openPlayer() }
        }
    }

    companion object {
        @Volatile var current: MainActivity? = null
        @Volatile var visible = false
    }
}
