// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import uk.jj.musictv.MainActivity
import uk.jj.musictv.core.Idle

/** The player as the TV sees it: next and previous follow Music TV's own queue, not the player's short list. */
@OptIn(UnstableApi::class)
class SessionPlayer(p: Player) : ForwardingPlayer(p) {
    private val extra = intArrayOf(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon().addAll(*extra).build()
    override fun isCommandAvailable(command: Int) = command in extra || super.isCommandAvailable(command)
    override fun hasNextMediaItem() = true
    override fun hasPreviousMediaItem() = true
    override fun seekToNext() { Idle.touch(); Playback.next() }
    override fun seekToNextMediaItem() = seekToNext()
    override fun seekToPrevious() { Idle.touch(); Playback.previous() }
    override fun seekToPreviousMediaItem() = seekToPrevious()
    // Every one of these is somebody there, so it counts as an answer to "Still listening?".
    override fun play() { Idle.touch(); Playback.resume() }
    override fun pause() { Idle.touch(); Playback.pause() }
    override fun setPlayWhenReady(playWhenReady: Boolean) { if (playWhenReady) play() else pause() }
    /** The TV's own Stop. The song stays loaded, so Play works afterwards from here and from the TV. */
    override fun stop() { Idle.touch(); Playback.pause() }
}

/** Keeps the music going after you leave Music TV, and gives the TV's own Now playing card and media keys something to talk to. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        current = this
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("open_player", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, SessionPlayer(Playback.deck.player)).setSessionActivity(open).build()
    }

    /** The other player has taken over (a crossfade): the TV's card and keys follow it. */
    fun follow(p: Player) { session?.player = SessionPlayer(p) }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) { Playback.pause(); stopSelf() }

    override fun onDestroy() {
        if (current === this) current = null
        session?.release()   // the players themselves live on in Playback
        session = null
        super.onDestroy()
    }

    companion object { @Volatile var current: PlaybackService? = null; private set }
}
