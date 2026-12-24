// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.player

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Screen
import uk.jj.musictv.data.Gone
import uk.jj.musictv.data.Look
import uk.jj.musictv.data.Resume
import uk.jj.musictv.data.SkipMode
import uk.jj.musictv.engine.HttpDownloader
import uk.jj.musictv.engine.Lyrics
import uk.jj.musictv.engine.LyricsSource
import uk.jj.musictv.engine.Names
import uk.jj.musictv.engine.QueueItem
import uk.jj.musictv.engine.Queues
import uk.jj.musictv.engine.SoundChain
import uk.jj.musictv.engine.SponsorBlock
import uk.jj.musictv.engine.Station
import uk.jj.musictv.engine.StreamOption
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.VideoDetails
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class Repeat { OFF, ALL, ONE }

data class Now(
    val queue: List<QueueItem> = emptyList(),
    val index: Int = -1,
    val loading: Boolean = false,
    val error: String? = null,
    /** A short line about something Music TV just did ("Playing another copy of this song"). */
    val note: String? = null,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val look: Look = Look.COVER,
    /** Where the music came from: a playlist, an album, a channel. */
    val from: String = "",
    val station: Station? = null,
    /** True while a picture is attached to what's playing. */
    val hasVideo: Boolean = false,
    val videoHeight: Int = 0,
    val lyrics: Lyrics? = null,
    val lyricsBusy: Boolean = false,
    val parts: List<SponsorBlock.Segment> = emptyList(),
    val sleepAt: Long = 0,
    val sleepEnd: Boolean = false,
) {
    val item: QueueItem? get() = queue.getOrNull(index)
    val track: Track? get() = item?.track
    val upcoming: List<QueueItem> get() = queue.drop(index + 1)
}

/** One of the two players. While one fades out the other fades in. */
@OptIn(UnstableApi::class)
class Deck(context: Context, private val low: Boolean) {
    val chain = SoundChain()
    private val renderers = MusicRenderers(context, chain)
    val sink get() = renderers.sink
    val player: ExoPlayer = ExoPlayer.Builder(context, renderers)
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 90_000, 700, 1_500).setTargetBufferBytes(if (low) 20 * 1024 * 1024 else 48 * 1024 * 1024).build())
        // Sound focus is looked after once for both players, below.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        .setHandleAudioBecomingNoisy(true).build()
    /** The queue place this player holds, and which upload and engine it came from. */
    var uid = 0L; var playingId = ""; var engine = ""
    fun empty() { runCatching { player.stop(); player.clearMediaItems() }; uid = 0; playingId = ""; engine = "" }
}

/**
 * Whether the TV's own decoder let us down, rather than the song. When a TV's decoder service falls over
 * completely, the player can only report "unexpected error", so where it happened is looked at too.
 */
internal fun isDecoderFault(e: Throwable, code: Int): Boolean = code in 4000..5999 || generateSequence(e) { it.cause }.take(6).any { t ->
    t is android.media.MediaCodec.CodecException || t.stackTrace.take(3).any { it.className == "android.media.MediaCodec" || it.className == "android.media.AudioTrack" }
}

/** Everything about playing: the queue, the two players, crossfade, repair, channels and Endless. Used from the main thread. */
@OptIn(UnstableApi::class)
object Playback {
    private lateinit var ctx: Context
    private lateinit var decks: Array<Deck>
    private var live = 0
    val deck: Deck get() = decks[live]
    private val spare: Deck get() = decks[1 - live]
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _now = MutableStateFlow(Now())
    val now: StateFlow<Now> = _now
    /** The player on air, for screens that show the picture or the clock. */
    val onAir = MutableStateFlow<ExoPlayer?>(null)
    /** True while sound is really coming out or about to. */
    val active = MutableStateFlow(false)
    /** False while the app is in the background: no point decoding a picture nobody sees. */
    private var inFront = true

    /** Goes up with every change of song; late answers for an older one are thrown away. */
    private var session = 0L
    private var loadJob: Job? = null; private var planJob: Job? = null; private var fadeJob: Job? = null; private var repairJob: Job? = null; private var topUpJob: Job? = null; private var noteJob: Job? = null
    private var mending = false; private var stage = 0; private var fails = 0; private var waitingForNet = false
    private var counted = false
    /** Whether the song in hand is meant to be sounding, and from where. A song still loading has nothing on the player to ask. */
    private var wantPlay = false; private var wantAt = 0L
    /** The sleep timer (or nobody answering "Still listening?") is fading the music out. Only a person choosing something else stops that. */
    private var dozing = false
    /** The list has played to its end and nothing has been pressed since. */
    private var finished = false
    /** A sing-along copy is on: which place in the queue it has, and the view to go back to after it. */
    private var singing: Pair<Long, Look>? = null
    private val ignored = HashSet<String>()

    private enum class Plan { NONE, APPENDED, READY }
    private var plan = Plan.NONE; private var planUid = 0L

    fun init(context: Context) {
        ctx = context.applicationContext
        val low = Screen.lowEnd(ctx)
        decks = Array(2) { Deck(ctx, low) }
        decks.forEach { d -> d.player.addListener(Ears(d)); d.player.addAnalyticsListener(Eyes(d)) }
        onAir.value = deck.player
        _now.value = Now(look = Core.settings.value.songLook)
        applySound()
        scope.launch { Core.settings.flow.map { Triple(it.eq, it.evenVolume, it.night) }.distinctUntilChanged().collect { applySound() } }
        scope.launch { Core.settings.flow.map { it.crossfade to it.saveData }.distinctUntilChanged().collect { if (_now.value.track != null) replan() } }
        Core.onReconnect { scope.launch { delay(1200); if (waitingForNet && wantPlay) { waitingForNet = false; retry() } else Ahead.retry() } }
        // TV switched off or gone to standby: stop, rather than play on to a dark room.
        runCatching { ctx.registerReceiver(object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { pause() } }, IntentFilter(Intent.ACTION_SCREEN_OFF)) }
        scope.launch { Core.scope.launch { Ahead.clear() } }
        tick()
    }

    private fun applySound() { val p = soundParams(); decks.forEach { it.chain.params = p } }

    // ------------------------------------------------------------------ playing things
    /** Plays [tracks] from [start]. [shuffle] mixes the rest; [from] says where they came from. */
    fun play(tracks: List<Track>, start: Int = 0, from: String = "", shuffle: Boolean = false, look: Look? = null) {
        val ok = tracks.withIndex().filter { Core.mayPlay(it.value) }
        if (ok.isEmpty()) { say(if (tracks.isEmpty()) "Nothing to play there" else "That isn't on ${Core.kids?.name ?: "this profile"}'s approved list"); return }
        val first = if (shuffle && start == 0) ok.indices.random() else ok.indexOfFirst { it.index >= start }.coerceAtLeast(0)
        var q = Queues.make(ok.map { it.value }); var at = first
        if (shuffle) { q = listOf(q[first]) + q.filterIndexed { i, _ -> i != first }; at = 0; q = Queues.shuffle(q, 0) }
        q = withGuests(q, at)
        fails = 0
        // A new list starts as itself: Repeat belonged to the last one, and would stop a mix from ever growing.
        _now.value = _now.value.copy(queue = q, index = at, shuffle = shuffle, from = from, station = null, repeat = Repeat.OFF, look = look ?: songLook())
        singing = null
        begin(at)
    }

    /** During a party, songs guests are still waiting for stay in line behind whatever the host puts on. */
    private fun withGuests(q: List<QueueItem>, at: Int, old: Now = _now.value) = if (uk.jj.musictv.core.Party.on.value) Queues.keepGuests(old.queue, old.index, q, at) else q

    /** Coming from a channel (video) back to ordinary songs goes back to the look you like for songs. */
    private fun songLook(): Look = singing?.second ?: if (_now.value.station != null || _now.value.track == null) Core.settings.value.songLook else _now.value.look

    /** Turns on a music channel: videos, one after another, for as long as you like. */
    fun playStation(st: Station) {
        if (Core.kids != null && !st.own) { say("Channels aren't on ${Core.kids?.name}'s approved list"); return }
        session++; val sid = session; val before = _now.value
        halt()
        fails = 0; wantPlay = true; wantAt = 0; waitingForNet = false; singing = null
        _now.value = _now.value.copy(queue = emptyList(), index = -1, loading = true, error = null, from = st.name, station = st, look = Look.VIDEO, shuffle = false, repeat = Repeat.OFF, lyrics = null)
        loadJob = scope.launch {
            // Two quickly so it starts at once; topUp brings the rest.
            var got = withContext(Dispatchers.IO) { Core.visible(Core.tuner.more(st, 2, emptySet())) }
            if (got.isEmpty()) got = withContext(Dispatchers.IO) { Core.visible(Core.tuner.more(st, 3, emptySet())) }
            if (sid != session) return@launch
            if (got.isEmpty()) { _now.value = _now.value.copy(loading = false, error = if (Core.online()) "Couldn't tune in to ${st.name}. Press OK to try again." else NO_NET); waitingForNet = !Core.online() && wantPlay; return@launch }
            _now.value = _now.value.copy(queue = withGuests(Queues.make(got), 0, before), index = 0)
            begin(0, play = wantPlay)
        }
    }

    /** Songs that go with [t], starting with it. */
    fun radio(t: Track) { play(listOf(t), from = "${t.title} mix"); endless(true) }

    private fun endless(on: Boolean) { if (Core.settings.value.endless != on) Core.settings.update { it.copy(endless = on) }; replan() }
    fun toggleEndless(): Boolean { val on = !Core.settings.value.endless; endless(on); return on }

    fun resumeLast(r: Resume = Core.library.value.resume, play: Boolean = true) {
        if (r.queue.isEmpty()) return
        // The list may be from before this became a Kids profile, or a song may have come off the approved list since.
        val was = r.index.coerceIn(0, r.queue.size - 1); val ok = r.queue.withIndex().filter { Core.mayPlay(it.value.track) }
        if (ok.isEmpty()) { say("That isn't on ${Core.kids?.name ?: "this profile"}'s approved list"); return }
        val i = ok.indexOfFirst { it.index >= was }.takeIf { it >= 0 } ?: 0
        val st = r.stationId.takeIf { it.isNotBlank() }?.let { id -> uk.jj.musictv.engine.Stations.byId(id) ?: Core.library.value.stations.firstOrNull { it.id == id } }?.takeIf { Core.kids == null || it.own }
        singing = null
        _now.value = _now.value.copy(queue = withGuests(ok.map { it.value }, i), index = i, from = r.from, station = st, look = if (st != null) Look.VIDEO else Core.settings.value.songLook, shuffle = false)
        begin(i, if (ok[i].index == was) r.positionMs else 0, play)
    }

    fun next() {
        val n = _now.value
        val to = following(user = true)
        if (to == null) {
            // Something else may be chosen while the next songs are being found: then this Next is no longer wanted.
            if (n.station != null || (Core.settings.value.endless && Core.kids == null)) { val sid = session; scope.launch { _now.value = _now.value.copy(loading = true); topUp(force = true)?.join(); if (sid != session) return@launch; following(true)?.let { begin(it) } ?: run { _now.value = _now.value.copy(loading = false) } } }
            else say("That's the last song")
            return
        }
        fails = 0
        begin(to)
    }

    fun previous() {
        val n = _now.value
        if (n.track == null) return
        if (deck.player.currentPosition > 5000 || n.index <= 0) seekTo(0) else begin(n.index - 1)
    }

    fun jump(uid: Long) { val i = _now.value.queue.indexOfFirst { it.uid == uid }; if (i >= 0) { fails = 0; begin(i) } }

    fun toggle() {
        val n = _now.value
        when {
            n.track == null -> when { !Core.unlocked -> {}; n.station != null && n.error != null -> playStation(n.station); n.station != null && n.loading -> if (wantPlay) pause() else wantPlay = true; else -> resumeLast() }
            n.error != null -> retry(); wantPlay -> pause(); else -> resume()
        }
    }

    fun resume() {
        if (_now.value.error != null) { retry(); return }
        if (_now.value.track == null) return
        if (!focus()) { say("Another app is using the sound"); return }
        pausedByOther = false; finished = false; wantPlay = true
        // Stopped from outside, or taken off the player some other way: it has to be loaded again.
        if ((!onDeck() || deck.player.playbackState == Player.STATE_IDLE) && loadJob?.isActive != true && repairJob?.isActive != true) { begin(_now.value.index, place()); return }
        if (deck.player.playbackState == Player.STATE_ENDED) deck.player.seekTo(0)
        deck.player.play()
    }
    /** Quiet until somebody asks for music again: nothing that was waiting (the internet, another app) starts it by itself. */
    fun pause() {
        if (_now.value.error == NO_NET) _now.value = _now.value.copy(error = NO_NET_PAUSED)
        wantPlay = false; waitingForNet = false; pausedByOther = false; deck.player.pause(); finishFade(); keep(now = true)
    }

    /** The player holds the song the queue says is on. */
    private fun onDeck() = _now.value.item?.uid.let { it != null && it == deck.uid } && deck.player.mediaItemCount > 0
    /** How far in the song is, or where it's going to start when it hasn't loaded yet. */
    private fun place(): Long = if (onDeck()) deck.player.currentPosition else wantAt

    fun seekTo(ms: Long) { if (!onDeck()) return; finished = false; deck.player.seekTo(ms.coerceIn(0, (length() - 1500).coerceAtLeast(0))); if (!dozing) replanIfFading() }
    fun seekBy(ms: Long) = seekTo(deck.player.currentPosition + ms)
    /** Tests only: a fixed place in the song. */
    @androidx.annotation.VisibleForTesting var testPosition: Long? = null
    /** Milliseconds that never jump: TVs often correct their clock a while after they start. */
    fun ticks(): Long = android.os.SystemClock.elapsedRealtime()
    fun position(): Long = testPosition ?: if (::decks.isInitialized) deck.player.currentPosition else 0
    fun length(): Long = (if (::decks.isInitialized) deck.player.duration.takeIf { it > 0 } else null) ?: ((_now.value.track?.durationSec ?: 0) * 1000)

    fun stop() {
        session++; halt(); abandon()
        wantPlay = false; wantAt = 0; waitingForNet = false; pausedByOther = false; finished = false; singing = null
        _now.value = Now(look = Core.settings.value.songLook, repeat = _now.value.repeat)
        refreshActive()
    }

    /** Stops both players and everything planned, without touching the queue. */
    private fun halt() {
        remember(); loadJob?.cancel(); planJob?.cancel(); repairJob?.cancel(); fadeJob?.cancel(); topUpJob?.cancel()
        plan = Plan.NONE; planUid = 0; dozing = false
        decks.forEach { it.empty(); it.player.volume = duck }
    }

    // ------------------------------------------------------------------ the queue
    private fun setQueue(q: List<QueueItem>, index: Int = _now.value.index) { _now.value = _now.value.copy(queue = q, index = index); replan(); keep() }
    fun playNext(l: List<Track>): Boolean = add(l) { q, i, t -> Queues.next(q, i, t) }
    fun addToEnd(l: List<Track>): Boolean = add(l) { q, i, t -> Queues.end(q, i, t) }
    private fun add(l: List<Track>, how: (List<QueueItem>, Int, List<Track>) -> List<QueueItem>): Boolean {
        val ok = l.filter { Core.mayPlay(it) }; if (ok.isEmpty()) return false
        val n = _now.value
        if (n.track == null) { play(ok, from = "Your queue"); return true }
        setQueue(how(n.queue, n.index, ok)); return true
    }
    fun removeFromQueue(uid: Long) { val n = _now.value; val (q, i) = Queues.remove(n.queue, n.index, uid); setQueue(q, i) }
    fun moveInQueue(uid: Long, delta: Int) { val n = _now.value; setQueue(Queues.move(n.queue, n.index, uid, delta)) }
    fun clearUpcoming() { val n = _now.value; setQueue(n.queue.take(n.index + 1)) }
    fun toggleShuffle(): Boolean { val n = _now.value; val on = !n.shuffle; _now.value = n.copy(shuffle = on); setQueue(if (on) Queues.shuffle(n.queue, n.index) else Queues.unshuffle(n.queue, n.index)); return on }
    fun cycleRepeat(): Repeat { val r = Repeat.entries[(_now.value.repeat.ordinal + 1) % 3]; _now.value = _now.value.copy(repeat = r); replan(); return r }

    /** A party guest's song. Starts the music if nothing is playing. */
    fun guestAdd(t: Track, guest: String, name: String) {
        val n = _now.value
        if (n.track == null) { _now.value = n.copy(queue = listOf(QueueItem(t, Queues.uid(), by = name, guest = guest, votes = setOf(guest))), index = 0, from = "Party", station = null, look = songLook()); begin(0) }
        else {
            // A list that had finished (or stuck on a song that won't play) has nobody else to start it again.
            val over = n.upcoming.isEmpty() && (finished || (n.error != null && !waitingForNet))
            setQueue(Queues.guest(n.queue, n.index, t, guest, name))
            if (over && _now.value.upcoming.isNotEmpty()) { fails = 0; begin(_now.value.index + 1) }
        }
    }
    fun guestVote(uid: Long, guest: String, on: Boolean) { val n = _now.value; setQueue(Queues.vote(n.queue, n.index, uid, guest, on)) }

    /** Finds a sing-along copy and plays it now, with the words on screen; the original carries on after it. */
    fun karaoke() {
        val t = _now.value.track ?: return
        say("Looking for a sing-along version…", 8000)
        val sid = session
        scope.launch {
            val k = withContext(Dispatchers.IO) { runCatching { Core.finder.karaoke(t) }.getOrNull() }
            if (sid != session) return@launch
            if (k == null || !Core.mayPlay(k)) { say("No sing-along version found. The lyrics are on the Lyrics view."); setLook(Look.LYRICS); return@launch }
            singNow(k)
        }
    }
    internal fun singNow(k: Track) {
        val n = _now.value; val q = Queues.make(listOf(k)).first(); val back = singing?.second ?: n.look
        _now.value = n.copy(queue = n.queue.take(n.index + 1) + q + n.queue.drop(n.index + 1), look = Look.VIDEO)
        singing = q.uid to back
        begin(n.index + 1)
    }

    // ------------------------------------------------------------------ cover, lyrics, video, visualiser
    fun looks(): List<Look> = if (_now.value.track?.isLocal == true) listOf(Look.COVER, Look.LYRICS, Look.VISUAL) else Look.entries
    fun cycleLook() { val l = looks(); setLook(l[(l.indexOf(_now.value.look) + 1) % l.size]) }

    fun setLook(l: Look) {
        val n = _now.value; if (n.look == l) return
        singing = null      // a view picked by hand is kept
        _now.value = n.copy(look = l)
        if (n.station == null) Core.settings.update { it.copy(songLook = l) }
        if (n.track == null) return
        if (l == Look.VIDEO) {
            if (deck.player.currentMediaItem != null && holdsVideo) { picture(true); _now.value = _now.value.copy(hasVideo = true) } else showVideo()
        } else { picture(false); if (n.hasVideo) _now.value = _now.value.copy(hasVideo = false); replan() }
    }

    /** The picture format on the live player ("vp9", "avc", "av1"). */
    private var liveKind = ""
    /** The source on the live player includes a picture, even if it's switched off just now. */
    private var holdsVideo = false
    private fun picture(on: Boolean) { val p = deck.player; p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build() }

    /** Swaps the sound-only stream for one with a picture, at the same spot when it's the same recording. */
    private fun showVideo() {
        val item = _now.value.item ?: return; val t = item.track; val sid = session; val uid = item.uid
        if (t.isLocal || dozing) return
        // Nothing playable of this song is on the player yet (still loading, or being mended): start it again with its picture.
        val cold = !onDeck() || deck.player.playbackState == Player.STATE_IDLE; val from = place()
        repairJob?.cancel(); planJob?.cancel(); finishFade()
        loadJob?.cancel()
        loadJob = scope.launch {
            if (cold) {
                wantAt = from; _now.value = _now.value.copy(loading = true, error = null)
                try { load(sid, item, from) } catch (c: CancellationException) { throw c } catch (e: Throwable) { if (sid == session) trouble(e, from); return@launch }
                if (sid == session && _now.value.look == Look.VIDEO && !_now.value.hasVideo) { say("There's no video for this song"); setLook(Look.COVER) }
                return@launch
            }
            _now.value = _now.value.copy(note = "Finding the video…")
            val s = try { resolve(t, true) } catch (c: CancellationException) { throw c } catch (e: Throwable) { null }
            if (sid != session) return@launch
            _now.value = _now.value.copy(note = null)
            if (s == null || !s.video) { say("There's no video for this song"); setLook(Look.COVER); return@launch }
            if (_now.value.look != Look.VIDEO) return@launch
            val at = deck.player.currentPosition
            val same = s.id == deck.playingId || (s.seconds > 0 && t.durationSec > 0 && abs(s.seconds - t.durationSec) <= 3)
            put(deck, s, uid, if (same) at else 0, wantPlay)
            _now.value = _now.value.copy(hasVideo = true, videoHeight = s.height)
            skipsFor(t, s.id)
        }
    }

    fun inFront(on: Boolean) {
        inFront = on
        if (_now.value.look == Look.VIDEO && holdsVideo) picture(on)
        if (!on && Core.settings.value.onLeave == uk.jj.musictv.data.OnLeave.STOP) pause()
        if (!on) keep(now = true)
    }

    // ------------------------------------------------------------------ finding a stream
    private class Source(val media: MediaSource, val id: String, val engine: String, val video: Boolean, val height: Int, val seconds: Long = 0, val kind: String = "")

    private val chunks by lazy { ChunkedDataSource.Factory() }
    private fun meta(t: Track) = MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album.ifBlank { null }).setArtworkUri(t.art(544).takeIf { it.isNotBlank() }?.let(Uri::parse)).build()
    private fun item(t: Track, url: String, uid: Long = 0) = MediaItem.Builder().setMediaId(t.id).setTag(uid).setUri(url).setMediaMetadata(meta(t)).build()

    /** For a catalogue song (sound with a still picture), the real music video of the same song. */
    private val videoIds = HashMap<String, Track?>()

    private suspend fun resolve(t: Track, video: Boolean): Source {
        if (t.isLocal) return Source(ProgressiveMediaSource.Factory(DefaultDataSource.Factory(ctx)).createMediaSource(item(t, t.uri)), t.id, "", false, 0)
        val swap = Core.library.value.swaps[t.id]
        var id = swap?.id ?: t.id
        if (!video) Ahead.file(t.id)?.let { return Source(ProgressiveMediaSource.Factory(DefaultDataSource.Factory(ctx)).createMediaSource(item(t, Uri.fromFile(it).toString())), id, "ahead", false, 0) }
        if (video && !(swap ?: t).video) {
            // A child's comes from the artist's own page and nowhere else, whatever anyone has called an upload.
            val kid = Core.kids; val key = if (kid != null) "kid:" + t.id else t.id; val who = t.artist.split(',').first()
            val v = if (key in videoIds) videoIds[key] else withContext(Dispatchers.IO) { runCatching { if (kid == null) Core.finder.videoFor(who, t.title) else if (t.artistId.isBlank()) null else Core.finder.ownVideo(t.artistId, who, t.title) }.getOrNull() }.also { videoIds[key] = it }
            if (v != null && (kid == null || kid.approves(v))) id = v.id
        }
        val d = Core.details(id)
        if (d.item.isLive || (d.streams.isEmpty() && d.hlsUrl.isNotBlank())) return Source(HlsMediaSource.Factory(chunks).createMediaSource(item(t, d.hlsUrl)), id, d.engine, true, 0)
        d.streams.forEach(HttpDownloader::remember)
        val prog = ProgressiveMediaSource.Factory(chunks)
        val sound = Ahead.audioFor(d.audioOnly)
        if (!video) {
            val s = sound ?: d.muxed.minByOrNull { it.height } ?: throw IllegalStateException("No sound for this song")
            return Source(prog.createMediaSource(item(t, s.url)), id, d.engine, false, 0, d.item.durationSec)
        }
        val pic = pickVideo(d); val muxed = if ("avc" in badKinds) null else d.muxed.filter { it.height <= 720 }.maxByOrNull { it.height } ?: d.muxed.minByOrNull { it.height }
        return when {
            pic != null && sound != null -> Source(MergingMediaSource(true, prog.createMediaSource(item(t, pic.url)), prog.createMediaSource(MediaItem.fromUri(sound.url))), id, d.engine, true, pic.height, d.item.durationSec, kind(pic))
            muxed != null -> Source(prog.createMediaSource(item(t, muxed.url)), id, d.engine, true, muxed.height, d.item.durationSec, "avc")
            sound != null -> Source(prog.createMediaSource(item(t, sound.url)), id, d.engine, false, 0, d.item.durationSec)
            else -> throw IllegalStateException("No playable stream")
        }
    }

    /** Puts a source on a player. */
    private fun put(d: Deck, s: Source, uid: Long, at: Long, play: Boolean) {
        d.uid = uid; d.playingId = s.id; d.engine = s.engine
        d.player.setMediaSource(s.media, at.coerceAtLeast(0))
        if (d === deck) { holdsVideo = s.video; liveKind = s.kind; picture(s.video && inFront && _now.value.look == Look.VIDEO); settle() }
        d.player.prepare(); d.player.playWhenReady = play
        plan = if (d === deck) Plan.NONE else plan
    }

    // ------------------------------------------------------------------ starting a song
    private fun begin(index: Int, at: Long = 0, play: Boolean = true) {
        val q = _now.value.queue; val it = q.getOrNull(index) ?: return
        session++; val sid = session
        halt()
        stage = 0; codecFails = 0; mending = false; waitingForNet = false; pausedByOther = false; finished = false
        // The sing-along copy is over: back to the view that was on before it.
        singing?.let { (uid, look) -> if (uid != it.uid) { singing = null; _now.value = _now.value.copy(look = look) } }
        val (tq, ti) = trimmed(q, index)
        _now.value = _now.value.copy(queue = tq, index = ti, loading = true, error = null, note = null, hasVideo = false, lyrics = null, lyricsBusy = false, parts = emptyList())
        wantAt = at; wantPlay = play && focus()
        if (play && !wantPlay) say("Another app is using the sound. Press Play to try again.", 6000)
        loadJob = scope.launch {
            try { load(sid, it, at) } catch (c: CancellationException) { throw c } catch (e: Throwable) { if (sid == session) trouble(e, at) }
        }
        around(it.track)
        refreshActive()
    }

    /** Pressing Pause or Play while it loads counts, so whether it starts is only decided once it's here. */
    private suspend fun load(sid: Long, it: QueueItem, at: Long) {
        val s = resolve(it.track, _now.value.look == Look.VIDEO)
        if (sid != session) return
        deck.chain.newSong(Core.gainFor(it.track.id)); deck.player.volume = duck
        put(deck, s, it.uid, at, wantPlay)
        _now.value = _now.value.copy(hasVideo = s.video && _now.value.look == Look.VIDEO, videoHeight = s.height)
        ensureService()
        if (s.video && _now.value.look != Look.VIDEO) picture(false)
        skipsFor(it.track, s.id)
    }

    /** Channels and long evenings of Endless shed old songs. A list you chose is never shortened, or Repeat all would lose its start. */
    private fun trimmed(q: List<QueueItem>, index: Int): Pair<List<QueueItem>, Int> = when { _now.value.station != null -> Queues.trim(q, index); _now.value.repeat == Repeat.ALL -> q to index; else -> Queues.trim(q, index, 1500) }

    private val lyricsCache = object : LinkedHashMap<String, Lyrics?>(32, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Lyrics?>?) = size > 40 }

    /** Everything that goes with a song: lyrics, the parts to skip, the last-played note. */
    private fun around(t: Track) {
        counted = false; ignored.clear()
        keep(now = true)
        if (lyricsCache.containsKey(t.id)) _now.value = _now.value.copy(lyrics = lyricsCache[t.id], lyricsBusy = false)
        else {
            _now.value = _now.value.copy(lyricsBusy = true)
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { LyricsSource.fetch(Core.http, t) } }
                if (r.isSuccess) lyricsCache[t.id] = r.getOrNull()
                if (_now.value.track?.id == t.id) _now.value = _now.value.copy(lyrics = r.getOrNull(), lyricsBusy = false)
            }
        }
    }

    /** The parts to skip, for the upload that's really playing: another copy, or the video, has its own times. */
    private fun skipsFor(t: Track, id: String) {
        if (_now.value.parts.isNotEmpty()) _now.value = _now.value.copy(parts = emptyList())
        if (t.isLocal || Core.settings.value.skip == SkipMode.OFF) return
        val uid = _now.value.item?.uid
        scope.launch {
            val p = withContext(Dispatchers.IO) { runCatching { Core.skips.segments(id, listOf("music_offtopic", "sponsor", "selfpromo", "interaction", "intro", "outro")) }.getOrDefault(emptyList()) }
            if (_now.value.item?.uid == uid && deck.playingId == id) _now.value = _now.value.copy(parts = p.filter { s -> s.action == "skip" && s.end - s.start >= 1.0 })
        }
    }

    // ------------------------------------------------------------------ what comes next
    private fun following(user: Boolean = false): Int? {
        val n = _now.value
        return when { n.queue.isEmpty() -> null; !user && n.repeat == Repeat.ONE -> n.index; n.index + 1 < n.queue.size -> n.index + 1; n.repeat == Repeat.ALL -> 0; else -> null }
    }

    private fun fadeMs(next: Track): Long {
        val s = Core.settings.value; val t = _now.value.track ?: return 0
        // Albums keep the joins their makers intended, and pictures change cleanly.
        if (s.crossfade == 0 || _now.value.look == Look.VIDEO || (t.album.isNotBlank() && t.album == next.album)) return 0
        return s.crossfade * 1000L
    }

    /** Works out and readies the next song. Called whenever something that could change it changes. */
    private fun replan() {
        if (!::decks.isInitialized) return
        planJob?.cancel()
        val sid = session
        planJob = scope.launch {
            delay(350)
            topUp()
            val n = _now.value; val i = following()
            // Nothing is lined up behind a song that's set to be the last one tonight.
            if (i == null || n.sleepEnd) { dropPlan(); return@launch }
            val nx = n.queue[i]
            if (plan != Plan.NONE && (planUid != nx.uid || (plan == Plan.READY) != (fadeMs(nx.track) > 0))) dropPlan()
            if (deck.player.playbackState != Player.STATE_READY) return@launch
            val coming = (listOf(nx) + n.queue.drop(i + 1).take(2)).map { it.track }
            if (n.look == Look.VIDEO) {
                // Videos start fresh, but their links are fetched early so the change is quick.
                delay(4000)
                if (!nx.track.isLocal) runCatching { resolve(nx.track, true) }
                return@launch
            }
            Ahead.want(listOfNotNull(n.track?.id, n.queue.getOrNull(n.index - 1)?.track?.id), coming)
            if (plan != Plan.NONE) return@launch
            // Wait for the loaded copy unless this song is nearly over.
            while (Ahead.file(nx.track.id) == null && !nx.track.isLocal && length() - position() > 45_000) { Ahead.await(nx.track.id, 5_000) ?: delay(1_000) }
            val s = try { resolve(nx.track, false) } catch (c: CancellationException) { throw c } catch (e: Throwable) { return@launch }   // begin() will mend it when its turn comes
            if (sid != session || following()?.let { _now.value.queue[it].uid } != nx.uid) return@launch
            planUid = nx.uid
            if (fadeMs(nx.track) > 0) {
                fadeJob?.join()     // the other player is still fading out the last song
                if (sid != session) return@launch
                spare.chain.newSong(Core.gainFor(nx.track.id)); spare.player.volume = 0f
                spare.player.trackSelectionParameters = spare.player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
                put(spare, s, nx.uid, 0, false); plan = Plan.READY
            } else { while (deck.player.mediaItemCount > 1) deck.player.removeMediaItem(deck.player.mediaItemCount - 1); deck.player.addMediaSource(s.media); plannedId = s.id; plannedEngine = s.engine; plan = Plan.APPENDED }
        }
    }
    private var plannedId = ""; private var plannedEngine = ""

    private fun dropPlan() {
        if (plan == Plan.READY && fadeJob?.isActive != true) spare.empty()
        if (plan == Plan.APPENDED) runCatching { val p = deck.player; while (p.mediaItemCount > p.currentMediaItemIndex + 1) p.removeMediaItem(p.mediaItemCount - 1) }
        plan = Plan.NONE; planUid = 0
    }

    /** The next song has taken over by itself (joined on, or faded in): move everything along. */
    private fun advance(uid: Long) {
        val i = _now.value.queue.indexOfFirst { it.uid == uid }; if (i < 0) return
        session++; stage = 0
        plan = Plan.NONE; planUid = 0
        finished = false; wantAt = 0
        val (q, x) = trimmed(_now.value.queue, i)
        _now.value = _now.value.copy(queue = q, index = x, loading = false, error = null, note = null, hasVideo = false, lyrics = null, parts = emptyList())
        around(q[x].track); skipsFor(q[x].track, deck.playingId)
        if (dozing) { sleepNow(); return }
        if (_now.value.sleepEnd) { _now.value = _now.value.copy(sleepEnd = false); pause(); return }
        replan()
    }

    private fun crossfade(ms: Long) {
        val old = deck; val new = spare; val uid = planUid
        if (_now.value.sleepEnd) return
        remember()
        live = 1 - live; onAir.value = new.player; holdsVideo = false
        new.player.volume = 0f; new.player.play()
        PlaybackService.current?.follow(new.player)
        advance(uid)
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val t0 = ticks()
            while (isActive) {
                val k = ((ticks() - t0).toFloat() / ms).coerceIn(0f, 1f)
                new.player.volume = sin(k * PI / 2).toFloat() * duck; old.player.volume = cos(k * PI / 2).toFloat() * duck
                if (k >= 1f) break
                delay(40)
            }
            old.empty(); old.player.volume = duck
        }
    }
    private fun finishFade() { dozing = false; if (fadeJob?.isActive == true) { fadeJob?.cancel(); spare.empty(); deck.player.volume = duck } }
    private fun replanIfFading() { finishFade() }

    /** Keeps a channel or Endless a few songs ahead. */
    private fun topUp(force: Boolean = false): Job? {
        val n = _now.value; val st = n.station
        if (n.upcoming.size >= 3 && !force) return null
        if (topUpJob?.isActive == true) return topUpJob
        val seed = n.queue.lastOrNull()?.track ?: return null
        if (st == null && (!Core.settings.value.endless || n.repeat != Repeat.OFF || Core.kids != null || seed.isLocal)) return null
        if (st == null && n.upcoming.size >= 2 && !force) return null
        val epoch = Core.profileEpoch
        topUpJob = scope.launch {
            val have = n.queue.map { it.track }
            val more = withContext(Dispatchers.IO) {
                if (st != null) Core.visible(Core.tuner.more(st, 4, have.map { it.id }.toSet()))
                else { val keys = have.map { Names.songKey(it) }.toSet()
                    val a = runCatching { Core.finder.radio(seed) }.getOrDefault(emptyList()).ifEmpty { have.dropLast(1).lastOrNull { !it.isLocal }?.let { runCatching { Core.finder.radio(it) }.getOrNull() }.orEmpty() }
                    Core.visible(a).filter { Names.songKey(it) !in keys }.take(12) }
            }
            // A different queue, or a different person, since then: these songs belong to nobody.
            val m = _now.value
            if (more.isEmpty() || epoch != Core.profileEpoch || m.station?.id != st?.id || m.queue.none { it.uid == n.queue.last().uid }) return@launch
            _now.value = m.copy(queue = Queues.end(m.queue, m.index, more.filter { t -> m.queue.none { it.track.id == t.id } }))
            if (plan == Plan.NONE) replan()
        }
        return topUpJob
    }

    // ------------------------------------------------------------------ mending a song that won't play
    /**
     * Four steps, each only if the one before didn't work: fresh links from the next engine; tonight's repair right
     * now (fix file and newest backup engine); another copy of the same song; then say why and move on.
     */
    private fun trouble(e: Throwable, at: Long) {
        val it = _now.value.item ?: return; val t = it.track; val sid = session
        wantAt = at
        if (dozing) { sleepNow(); return }
        stage++; mending = true
        val id = Core.library.value.swaps[t.id]?.id ?: t.id
        // The first refusal is nearly always just links that have grown old (a song paused overnight), so it doesn't count against the engine.
        val stale = stage == 1 && generateSequence(e) { x -> x.cause }.any { x -> (x as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode in setOf(403, 410) }
        if (deck.engine.isNotBlank() && deck.engine != "ahead" && !stale) Core.chain.failed(deck.engine, e.message ?: "Didn't play")
        Core.chain.invalidate(id); if (deck.playingId.isNotBlank()) Core.chain.invalidate(deck.playingId)
        Ahead.drop(t.id); videoIds.remove(t.id); videoIds.remove("kid:" + t.id)
        dropPlan()
        repairJob?.cancel()
        repairJob = scope.launch {
            if (t.isLocal) { giveUp("This file can't be played. Is the USB drive still plugged in?"); return@launch }
            if (!Core.online()) { waitingForNet = wantPlay; _now.value = _now.value.copy(loading = false, error = if (wantPlay) NO_NET else NO_NET_PAUSED); return@launch }
            _now.value = _now.value.copy(loading = true, error = null, hasVideo = false)
            val gone = GONE.containsMatchIn(generateSequence(e) { x -> x.cause }.mapNotNull { x -> x.message }.joinToString(" "))
            // A song that has been taken down won't come back with a repair: go straight to another copy.
            if (gone && stage < 3) stage = 3
            try {
                when (stage) {
                    1 -> load(sid, it, at)
                    2 -> { _now.value = _now.value.copy(note = "Mending this song…"); Core.quickRepair(); if (sid == session) load(sid, it, at) }
                    3 -> {
                        _now.value = _now.value.copy(note = "Looking for another copy…")
                        val r = withContext(Dispatchers.IO) { runCatching { Core.finder.replacement(t) }.getOrNull() }
                        if (sid != session) return@launch
                        if (r == null || !Core.mayPlay(r)) { if (gone) Core.library.setGone(Gone(t.id)); giveUp(friendly(e)); return@launch }
                        Core.library.swap(t.id, r); if (gone) Core.library.setGone(Gone(t.id, r))
                        load(sid, it, 0)
                        if (sid == session) say("Playing another copy of this song", 5000)
                    }
                    else -> giveUp(friendly(e))
                }
                if (sid == session && _now.value.note?.endsWith("…") == true) _now.value = _now.value.copy(note = null)
            } catch (c: CancellationException) { throw c } catch (x: Throwable) { if (sid == session) scope.launch { trouble(x, at) } }
        }
    }

    /** Picture formats this TV has failed to decode since Music TV was opened. */
    private val badKinds = HashSet<String>()
    private var codecFails = 0

    /**
     * The song is fine but the TV's own decoder failed, which happens on older TVs. A different engine wouldn't help,
     * so change the format instead: another picture format, then sound only; for sound, once more and then AAC.
     * Returns false when there's nothing left to change, and the usual mending takes over.
     */
    private fun codecTrouble(): Boolean {
        val it = _now.value.item ?: return false; val sid = session; val at = deck.player.currentPosition
        if (it.track.isLocal) return false
        val video = _now.value.look == Look.VIDEO && holdsVideo
        if (video) { if (liveKind.isBlank() || !badKinds.add(liveKind)) return false }
        else when (codecFails++) { 0 -> {}; 1 -> { Ahead.noOpus = true; Ahead.drop(it.track.id) }; else -> return false }
        mending = true; dropPlan(); repairJob?.cancel()
        _now.value = _now.value.copy(loading = true, error = null, hasVideo = false)
        repairJob = scope.launch {
            delay(1200)     // a TV's decoder service needs a moment to start again
            if (sid != session) return@launch
            try {
                val s = resolve(it.track, _now.value.look == Look.VIDEO)
                if (sid != session) return@launch
                if (_now.value.look == Look.VIDEO && !s.video) { say("This TV can't show this video, so here's the sound", 5000); _now.value = _now.value.copy(look = Look.COVER) }
                put(deck, s, it.uid, at, wantPlay)
                _now.value = _now.value.copy(hasVideo = s.video && _now.value.look == Look.VIDEO, videoHeight = s.height)
            } catch (c: CancellationException) { throw c } catch (e: Throwable) { if (sid == session) scope.launch { trouble(e, at) } }
        }
        return true
    }

    private suspend fun giveUp(why: String) {
        fails++
        _now.value = _now.value.copy(loading = false, error = why, note = null); refreshActive()
        val sid = session
        // One bad song is skipped; three in a row means something bigger, so stop and say so.
        if (fails < 3 && following() != null) { delay(5000); if (sid == session && wantPlay && !dozing && _now.value.error != null) { val f = fails; following(true)?.let { begin(it) }; fails = f } }
    }

    fun retry() {
        val n = _now.value
        if (n.track == null) { n.station?.let { playStation(it) }; return }
        fails = 0; Core.chain.invalidate(n.track!!.id); begin(n.index, place())
    }

    const val NO_NET = "No internet connection. Music TV carries on by itself when it's back."
    const val NO_NET_PAUSED = "No internet connection. Press Play when it's back."
    const val BLOCKED = "The video site is blocking this internet connection. If a VPN is on, turn it off or leave Music TV out of it in the VPN's settings."
    private val AGE = Regex("""\b(age[- ]?(restricted|gate|verification|limit)|confirm your age|inappropriate for some users)\b""", RegexOption.IGNORE_CASE)
    private val GONE = Regex("""\b(video unavailable|private video|video is private|no longer available|has been removed|been terminated|isn't available|is not available|ContentNotAvailable)\b""", RegexOption.IGNORE_CASE)

    fun friendly(e: Throwable): String {
        val l = generateSequence(e) { it.cause }.toList(); val m = l.joinToString(" | ") { (it.message ?: "") + " " + it.javaClass.simpleName }
        return when {
            l.any { it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.SocketTimeoutException || it is java.net.NoRouteToHostException } || !Core.online() -> NO_NET
            AGE.containsMatchIn(m) || m.contains("AgeRestricted") -> "This song is age-restricted and can't be played without signing in."
            HttpDownloader.looksBlocked(m) -> BLOCKED
            GONE.containsMatchIn(m) -> "This song has been taken down, and there's no other copy."
            else -> "This song wouldn't play. Music TV tried both engines and looked for another copy."
        }
    }

    /** A line at the bottom of the playing screen (or a message elsewhere) that goes away by itself. */
    fun say(text: String, ms: Long = 3500) {
        _now.value = _now.value.copy(note = text); noteJob?.cancel()
        noteJob = scope.launch { delay(ms); if (_now.value.note == text) _now.value = _now.value.copy(note = null) }
        if (_now.value.track == null) uk.jj.musictv.ui.Overlays.toast(text)
    }

    // ------------------------------------------------------------------ listening to the players
    private class Ears(val d: Deck) : Player.Listener {
        override fun onPlaybackStateChanged(s: Int) {
            if (d !== deck) return
            if (s == Player.STATE_READY) { if (_now.value.loading) _now.value = _now.value.copy(loading = false); fails = 0; if (mending) { mending = false; Core.countMended() }; if (plan == Plan.NONE) replan() }
            if (s == Player.STATE_ENDED) ended()
            refreshActive()
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (d === deck) { refreshActive(); if (isPlaying) ensureService() } }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (d !== deck) return
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) wantPlay = false       // the soundbar or TV went off
            refreshActive()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (d !== deck || reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || plan != Plan.APPENDED) return
            val uid = planUid
            Core.rememberGain(_now.value.track?.id ?: "", d.chain.learned)
            d.uid = uid; d.playingId = plannedId; d.engine = plannedEngine
            _now.value.queue.firstOrNull { it.uid == uid }?.let { d.chain.newSong(Core.gainFor(it.track.id)) }
            advance(uid)
            while (d.player.currentMediaItemIndex > 0) d.player.removeMediaItem(0)
        }
        override fun onPlayerError(error: PlaybackException) {
            if (d !== deck) { d.empty(); plan = Plan.NONE; return }     // the song being readied failed: it's mended when its turn comes
            if (dozing) { sleepNow(); return }
            // The joined-on next song failed while loading, not this one: carry on from it.
            if (plan == Plan.APPENDED && d.player.currentMediaItemIndex == 0 && length() > 0 && length() - position() < 1500) { val u = planUid; dropPlan(); _now.value.queue.indexOfFirst { it.uid == u }.takeIf { it >= 0 }?.let { begin(it) }; return }
            if (isDecoderFault(error, error.errorCode) && codecTrouble()) return
            trouble(error.cause ?: error, d.player.currentPosition)
        }
        override fun onPositionDiscontinuity(o: Player.PositionInfo, n: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK && d === deck) settle() }
    }

    private fun ended() {
        remember()
        if (dozing) { sleepNow(); return }
        if (_now.value.sleepEnd) { _now.value = _now.value.copy(sleepEnd = false); wantPlay = false; deck.player.pause(); return }
        val i = following()
        if (i != null) begin(i)
        else if (growing()) next()
        else { wantPlay = false; deck.player.pause(); deck.player.seekTo(0); finished = true }
    }
    /** More songs can be found when this list runs out: a channel, or Endless. */
    private fun growing() = _now.value.station != null || (Core.settings.value.endless && Core.kids == null && _now.value.track?.isLocal == false)

    private fun refreshActive() { active.value = deck.player.isPlaying || (deck.player.playWhenReady && (deck.player.playbackState == Player.STATE_BUFFERING || _now.value.loading)) }

    /** What this song's volume settled at, so next time it starts there. */
    private fun remember() { _now.value.track?.let { Core.rememberGain(it.id, deck.chain.learned) } }

    private fun tick() = scope.launch {
        var n = 0; var steady = 0
        while (isActive) {
            delay(200); n++
            val s = _now.value; val t = s.track ?: continue; val p = deck.player
            if (s.sleepAt > 0 && ticks() >= s.sleepAt) { fadeToSleep(); continue }
            if (n % 25 == 0) stillThere(p.isPlaying)
            if (!p.isPlaying) continue
            steady++; if (steady % 75 == 0) { stage = 0; codecFails = 0 }        // fifteen good seconds: the song is mended
            val pos = p.currentPosition; val len = length()
            if (!counted && (pos > 30_000 || (len in 1..60_000 && pos > len / 2))) { counted = true; Core.library.heard(t, Core.historyPaused()) }
            if (n % 50 == 0) keep()
            val skipping = when (Core.settings.value.skip) { SkipMode.ALWAYS -> true; SkipMode.SOUND -> s.look != Look.VIDEO; SkipMode.OFF -> false }
            var end = len
            if (skipping && s.parts.isNotEmpty()) {
                val sec = pos / 1000.0
                s.parts.firstOrNull { sec >= it.start && sec < it.end - 0.4 && "${t.id}:${it.start}" !in ignored }?.let { seg ->
                    ignored += "${t.id}:${seg.start}"
                    val skipped = if (len > 0 && seg.end * 1000 > len - 2500) {
                        // The rest of the upload isn't music, so the song is over, exactly as if it had run out: Repeat one and "After this song" still hold.
                        val on = following() != null || growing(); if (on || s.sleepEnd || dozing) ended(); on && !s.sleepEnd && !dozing
                    } else { p.seekTo((seg.end * 1000).toLong()); true }
                    if (skipped) say("Skipped the part that isn't music", 3000)
                }
                s.parts.lastOrNull { len > 0 && it.end * 1000 > len - 2500 }?.let { end = (it.start * 1000).toLong() }
            }
            if (plan == Plan.READY && fadeJob?.isActive != true && end > 0) {
                val nx = s.queue.firstOrNull { it.uid == planUid }?.track; val ms = nx?.let { fadeMs(it) } ?: 0
                val left = end - pos
                if (ms > 0 && left in 1..minOf(ms, end / 3)) crossfade(left.coerceAtLeast(400))
            }
        }
    }

    /** After hours with nobody touching the remote (or a phone), asks; with no answer in a minute the music fades out. */
    private var askedAt = 0L
    private fun stillThere(playing: Boolean) {
        val h = Core.settings.value.stillHours; val idle = uk.jj.musictv.core.Idle
        if (!playing || h <= 0) { idle.asking = false; return }
        if (idle.asking) { if (ticks() - askedAt > 60_000L) { idle.asking = false; fadeToSleep() } }
        else if (idle.idleMs() > h * 3_600_000L) { askedAt = ticks(); idle.asking = true }
    }

    // ------------------------------------------------------------------ sleep timer
    fun sleepIn(min: Int) { _now.value = _now.value.copy(sleepAt = if (min <= 0) 0 else ticks() + min * 60_000L, sleepEnd = false) }
    fun sleepAtEnd() { _now.value = _now.value.copy(sleepAt = 0, sleepEnd = true); dropPlan() }
    private fun fadeToSleep() {
        _now.value = _now.value.copy(sleepAt = 0)
        if (dozing || !wantPlay) return
        finishFade(); val d = deck; dozing = true
        fadeJob = scope.launch { for (i in 100 downTo 0) { d.player.volume = i / 100f * duck; delay(120) }; sleepNow() }
    }
    /** The music stops for the night, whether the fade got to its end or the song did first. */
    private fun sleepNow() { dozing = false; wantPlay = false; waitingForNet = false; pausedByOther = false; deck.player.pause(); val f = fadeJob; fadeJob = null; f?.cancel(); deck.player.volume = duck; _now.value = _now.value.copy(sleepEnd = false, loading = false); dropPlan(); keep(now = true); refreshActive() }

    // ------------------------------------------------------------------ remembering the place
    private var keptAt = 0L
    fun keep(now: Boolean = false) {
        val n = _now.value; if (n.track == null || Core.historyPaused()) return
        if (!now && ticks() - keptAt < 3000) return
        keptAt = ticks()
        val from = (n.index - 5).coerceAtLeast(0)
        // Until the song has loaded its place is where it's going to start from, not the beginning.
        Core.library.setResume(Resume(n.queue.subList(from, minOf(n.queue.size, n.index + 150)).toList(), n.index - from, place(), n.from, n.station?.id ?: "", System.currentTimeMillis()))
    }

    // ------------------------------------------------------------------ sharing the speakers with other apps
    private val am by lazy { ctx.getSystemService(AudioManager::class.java) }
    private var hasFocus = false; private var duck = 1f; private var pausedByOther = false
    private val request by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setWillPauseWhenDucked(false).setOnAudioFocusChangeListener { c -> scope.launch { focusChanged(c) } }.build()
    }
    private fun focus(): Boolean { if (hasFocus) return true; hasFocus = runCatching { am.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_FAILED }.getOrDefault(true); return hasFocus }
    private fun abandon() { runCatching { am.abandonAudioFocusRequest(request) }; hasFocus = false }
    private fun focusChanged(c: Int) {
        when (c) {
            AudioManager.AUDIOFOCUS_LOSS -> { hasFocus = false; pausedByOther = false; pause() }
            // Kept until the other app has finished, unless somebody presses Pause meanwhile or the music was fading out for the night.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { val on = (wantPlay || pausedByOther) && !dozing; pause(); hasFocus = false; pausedByOther = on }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { duck = 0.25f; if (fadeJob?.isActive != true) deck.player.volume = duck }
            AudioManager.AUDIOFOCUS_GAIN -> { hasFocus = true; duck = 1f; if (fadeJob?.isActive != true) deck.player.volume = 1f; if (pausedByOther) { pausedByOther = false; wantPlay = true; deck.player.play() } }
        }
    }

    private var controller: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    /** Connecting a controller starts the playback service; Media3 then looks after its notification and foreground state. */
    private fun ensureService() {
        if (controller != null) { PlaybackService.current?.follow(deck.player); return }
        controller = runCatching { MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync() }.getOrNull()
    }

    /** For previews and tests only: show a state without loading anything. */
    fun preview(n: Now) { _now.value = n }

    // ------------------------------------------------------------------ a smooth picture
    private var capFps = Int.MAX_VALUE; private var capHeight = Int.MAX_VALUE; private var avoidSoftware = false; private var steadyFrom = 0L
    private val drops = ArrayDeque<Pair<Long, Int>>()
    /** The first seconds after a start or a jump, when a few dropped frames are normal, don't count. */
    private fun settle() { steadyFrom = ticks() + 5_000; drops.clear() }

    private class Eyes(val d: Deck) : AnalyticsListener {
        override fun onVideoDecoderInitialized(e: AnalyticsListener.EventTime, decoderName: String, at: Long, took: Long) { if (d === deck && Screen.isSoftwareDecoder(decoderName) && !avoidSoftware) { avoidSoftware = true; scope.launch { lighter() } } }
        override fun onDroppedVideoFrames(e: AnalyticsListener.EventTime, count: Int, elapsedMs: Long) {
            val now = ticks()
            if (d !== deck || now < steadyFrom || !d.player.isPlaying || count <= 0) return
            drops.addLast(now to count); while (drops.isNotEmpty() && now - drops.first().first > 20_000) drops.removeFirst()
            if (drops.sumOf { it.second } >= 40 || (count >= 50 && elapsedMs in 1..6_000)) {
                drops.clear()
                val f = d.player.videoFormat ?: return
                if (f.frameRate > 32 && capFps > 30) capFps = 30 else capHeight = listOf(1080, 720, 480, 360, 240).firstOrNull { it < minOf(f.height, f.width) } ?: return
                lighter()
            }
        }
    }

    /** The TV can't keep up with this picture: load a lighter one at the same spot. */
    private fun lighter() {
        val t = _now.value.track ?: return; val sid = session; val uid = _now.value.item!!.uid
        if (_now.value.look != Look.VIDEO || t.isLocal) return
        scope.launch {
            val s = runCatching { resolve(t, true) }.getOrNull() ?: return@launch
            if (sid != session || _now.value.look != Look.VIDEO) return@launch
            put(deck, s, uid, deck.player.currentPosition, wantPlay)
            _now.value = _now.value.copy(videoHeight = s.height)
        }
    }

    private fun pickVideo(d: VideoDetails): StreamOption? {
        val s = Core.settings.value
        val target = minOf(s.videoQuality, Screen.maxHeight(ctx), capHeight, if (s.saveData) 480 else Int.MAX_VALUE)
        val left = d.videoOnly.filter { kind(it) !in badKinds }
        return pickVideoFor(left, target, Screen.decoders(), if (avoidSoftware) "h264" else s.codec, capFps)
            // A format the TV doesn't claim to decode quickly, but might manage when it's small.
            ?: if (badKinds.isEmpty()) null else left.filter { !it.hdr && kind(it).isNotEmpty() && it.height <= 480 && it.fps <= 30 }.maxByOrNull { it.height }
    }

    private fun kind(x: StreamOption) = if (x.codec.startsWith("av01")) "av1" else if (x.codec.startsWith("vp9") || x.codec.startsWith("vp09")) "vp9" else if (x.codec.startsWith("avc")) "avc" else ""

    /** Pure rule, kept apart for tests: the sharpest picture at or under [target] that this TV's chip decodes smoothly. */
    fun pickVideoFor(list: List<StreamOption>, target: Int, dec: Screen.Decoders, prefer: String, maxFps: Int = Int.MAX_VALUE): StreamOption? {
        fun playable(x: StreamOption) = !x.hdr && when (kind(x)) { "av1" -> dec.av1; "vp9" -> dec.vp9; "avc" -> x.height <= dec.maxAvc; else -> false } && dec.keepsUp(kind(x), x.width, x.height, x.fps)
        val ok = list.filter(::playable).ifEmpty { list.filter { kind(it) == "avc" && it.height <= 720 && it.fps <= 30 } }
        if (ok.isEmpty()) return null
        val steady = ok.filter { it.fps <= maxFps }.ifEmpty { ok }
        val under = steady.filter { it.height <= target }.ifEmpty { listOf(steady.minBy { it.height }) }
        val h = under.maxOf { it.height }
        val order = when (prefer) { "h264" -> listOf("avc", "vp9", "av1"); "av1" -> listOf("av1", "vp9", "avc"); else -> listOf("vp9", "avc", "av1") }
        return under.filter { it.height == h }.sortedWith(compareBy<StreamOption> { order.indexOf(kind(it)) }.thenByDescending { it.fps }.thenByDescending { it.bitrate }).first()
    }

}
