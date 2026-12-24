// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import uk.jj.musictv.BuildConfig
import uk.jj.musictv.MainActivity
import uk.jj.musictv.engine.Find
import uk.jj.musictv.engine.Hit
import uk.jj.musictv.engine.Ids
import uk.jj.musictv.engine.Track
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.LinkInput
import uk.jj.musictv.ui.Nav
import uk.jj.musictv.ui.Overlays
import uk.jj.musictv.ui.PanelItem
import uk.jj.musictv.ui.PanelSpec
import uk.jj.musictv.ui.Tab
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** One linked phone. Only a hash of its key is kept. It controls the profile it was linked from. */
@Serializable data class LinkDevice(val id: String, val keyHash: String, val name: String, val profileId: String, val addedAt: Long, val lastSeen: Long = 0)

/** Linked phones, kept on the TV only (never in backups). Each can be disconnected on its own. */
object LinkDevices {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun prefs() = Core.app.getSharedPreferences("musictv_link", Context.MODE_PRIVATE)
    val list = MutableStateFlow<List<LinkDevice>>(emptyList())
    private var loaded = false
    /** A phone that hasn't been near the TV for this long is forgotten, and has to scan the code again. */
    const val KEEP_MS = 30L * 86_400_000L
    fun expired(d: LinkDevice, now: Long = System.currentTimeMillis()) = now - maxOf(d.addedAt, d.lastSeen) > KEEP_MS
    /** Used today: its 30 days start again. Saved at most once an hour. */
    @Synchronized fun seen(d: LinkDevice) { val now = System.currentTimeMillis(); if (now - d.lastSeen in 0..3_600_000L) return; list.value = list.value.map { if (it.id == d.id) it.copy(lastSeen = now) else it }; save() }
    @Synchronized fun load() { if (loaded) return; loaded = true; list.value = runCatching { json.decodeFromString(ListSerializer(LinkDevice.serializer()), prefs().getString("devices", "[]") ?: "[]") }.getOrDefault(emptyList()) }
    @Synchronized private fun save() { prefs().edit().putString("devices", json.encodeToString(ListSerializer(LinkDevice.serializer()), list.value)).apply() }
    @Synchronized fun add(d: LinkDevice) { load(); list.value = list.value + d; save() }
    @Synchronized fun remove(id: String) { load(); list.value = list.value.filterNot { it.id == id }; save() }
    @Synchronized fun clear() { load(); list.value = emptyList(); save() }
}

/**
 * The phone page: a tiny web server on the home network, only while Music TV is open (or a party is on), and only
 * once it's wanted: nothing listens until the phone page or a party is opened, or a phone has been linked.
 * It is never announced on the network; the only way in is the code on the TV.
 * The QR code on the TV carries a one-time code that changes every 10 minutes; a phone that uses it gets its own
 * key for 30 days. Party guests get a separate, weaker key for the evening. Nothing goes through the internet and
 * there is no account. The home network itself is plain HTTP, so the page never carries history or searches made on the TV.
 */
object LinkServer {
    const val PORT = 8775
    @Volatile private var server: ServerSocket? = null
    /** Phones open spare connections and say nothing on them, so there's room for a full party's worth, and a silent one is soon let go. */
    private val pool = ThreadPoolExecutor(0, 96, 20, TimeUnit.SECONDS, SynchronousQueue<Runnable>(), ThreadFactory { r -> Thread(r, "music-phone").apply { isDaemon = true } })
    private val main = Handler(Looper.getMainLooper())
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val lastSeen = MutableStateFlow(0L)

    private fun hash(k: String) = MessageDigest.getInstance("SHA-256").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun same(a: String, b: String) = a.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** One-time code in the QR; it changes after each use and every 10 minutes. */
    @Volatile private var pair = ""; @Volatile private var pairUntil = 0L
    @Synchronized fun pairCode(): String { if (pair.isBlank() || System.currentTimeMillis() > pairUntil) { pair = Party.token(8); pairUntil = System.currentTimeMillis() + 600_000L }; return pair }
    @Synchronized private fun usePair(c: String): Boolean { val ok = pair.isNotBlank() && System.currentTimeMillis() <= pairUntil && same(c, pair); if (ok) { pair = ""; pairUntil = 0 }; return ok }

    fun port(): Int = server?.localPort ?: PORT
    @androidx.annotation.VisibleForTesting var testAddress: String? = null
    fun address(): String? = testAddress ?: runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.sortedBy { if (it.name.startsWith("eth")) 0 else if (it.name.startsWith("wlan")) 1 else 2 }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
    fun pairUrl(): String? = address()?.let { "http://$it:${port()}/?p=${pairCode()}" }
    fun partyUrl(): String? = if (!Party.on.value) null else address()?.let { "http://$it:${port()}/party?c=${Party.code}" }
    fun tvName(): String = Core.settings.value.tvName.ifBlank { "Living room TV" }

    /** The phone page has been opened since Music TV started. */
    @Volatile private var wanted = false
    /** When the app comes to the front: listens straight away only if a phone is linked, or the page was in use. */
    fun startIfLinked(c: Context) { LinkDevices.load(); if (Core.settings.value.linkEnabled && (wanted || LinkDevices.list.value.isNotEmpty() || Party.on.value)) start(c) }

    @Synchronized fun start(c: Context) {
        wanted = true
        if (server != null) return
        LinkDevices.load()
        val s = runCatching { ServerSocket(PORT) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return
        server = s
        Thread({
            while (!s.isClosed) { val sock = runCatching { s.accept() }.getOrNull() ?: break
                // One that slipped in as the page was being switched off: off means nobody is answered.
                if (server !== s) { runCatching { sock.close() }; break }
                runCatching { pool.execute { runCatching { handle(c.applicationContext, sock) }; runCatching { sock.close() } } }.onFailure { runCatching { sock.close() } } }
        }, "music-link").apply { isDaemon = true }.start()
    }

    @Synchronized fun stop() {
        val s = server; server = null; runCatching { s?.close() }
    }

    // ------------------------------------------------------------------ HTTP
    private class Req(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: String)

    private fun read(sock: Socket): Req? {
        sock.soTimeout = 2000
        val inp = BufferedInputStream(sock.getInputStream())
        fun line(): String? { val sb = StringBuilder(); while (true) { val b = inp.read(); if (b < 0) return if (sb.isEmpty()) null else sb.toString(); if (b == '\n'.code) return sb.toString().trimEnd('\r'); sb.append(b.toChar()); if (sb.length > 8192) return null } }
        val parts = (line() ?: return null).split(" "); if (parts.size < 2) return null
        sock.soTimeout = 8000       // it's really asking for something: give a slow phone time to finish
        val headers = HashMap<String, String>()
        while (headers.size < 60) { val l = line() ?: break; if (l.isEmpty()) break; val i = l.indexOf(':'); if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim() }
        val len = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 8_000_000) ?: 0
        val body = ByteArray(len); var got = 0
        while (got < len) { val n = inp.read(body, got, len - got); if (n < 0) break; got += n }
        fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault("")
        val query = parts[1].substringAfter('?', "").split('&').filter { it.contains('=') }.associate { dec(it.substringBefore('=')) to dec(it.substringAfter('=')) }
        return Req(parts[0], parts[1].substringBefore('?'), query, headers, String(body, 0, got, Charsets.UTF_8))
    }

    private fun send(out: OutputStream, code: Int, type: String, body: ByteArray, extra: String = "", cache: String = "no-store") {
        val status = when (code) { 200 -> "OK"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 409 -> "Conflict"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write(("HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: $cache\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n$extra\r\n").toByteArray())
        out.write(body); out.flush()
    }
    private fun html(out: OutputStream, code: Int, body: String, extra: String = "") = send(out, code, "text/html; charset=utf-8", body.toByteArray(), extra)
    private fun ok(out: OutputStream, extra: String = "", f: JsonObjectBuilder.() -> Unit = {}) = send(out, 200, "application/json; charset=utf-8", buildJsonObject { put("ok", true); f() }.toString().toByteArray(), extra)
    private fun no(out: OutputStream, code: Int, why: String) = send(out, code, "application/json; charset=utf-8", buildJsonObject { put("error", why) }.toString().toByteArray())

    private fun keep(k: String, v: String, sec: Long) = "Set-Cookie: $k=$v; Path=/; HttpOnly; SameSite=Strict; Max-Age=$sec\r\n"
    private fun cookie(r: Req, k: String) = r.headers["cookie"]?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("$k=") }?.substringAfter('=') ?: ""
    private fun phone(r: Req): LinkDevice? { val h = hash(cookie(r, "mt").ifEmpty { return null }); val d = LinkDevices.list.value.firstOrNull { MessageDigest.isEqual(it.keyHash.toByteArray(), h.toByteArray()) } ?: return null
        if (LinkDevices.expired(d)) { LinkDevices.remove(d.id); return null }
        LinkDevices.seen(d); return d
    }

    /** Why this phone can't act on what's on the TV right now (null = it can). */
    private fun blocked(d: LinkDevice): String? {
        if (!Core.unlocked) return "Pick who's listening on the TV first"
        if (d.profileId == Core.profiles.current.id) return null
        val name = Core.profiles.list.value.firstOrNull { it.id == d.profileId }?.name ?: "another profile"
        return "This phone is linked to $name. Pick $name on the TV, or scan the code again."
    }

    // ------------------------------------------------------------------ songs the page may name
    /** Search results by id: a phone can only ask for songs the TV itself found, so it can't slip in made-up titles. */
    private val known = object : LinkedHashMap<String, Track>(256, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Track>?) = size > 800 }
    private fun learn(l: List<Track>) = synchronized(known) { l.forEach { known[it.id] = it } }
    private fun song(id: String): Track? = synchronized(known) { known[id] }
    private val art = object : LinkedHashMap<String, ByteArray>(64, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ByteArray>?) = size > 120 }

    private fun find(q: String, kind: Find): List<Track> = Core.visible(runCatching { Core.finder.songs(q, kind) }.getOrDefault(emptyList())).take(24).also { learn(it) }
    private fun JsonObjectBuilder.songs(l: List<Track>) = putJsonArray("songs") { l.forEach { t -> addJsonObject { put("id", t.id); put("title", t.title); put("artist", t.artist); put("dur", t.durationSec); put("video", t.video) } } }

    private fun JsonObjectBuilder.state(guest: String?) {
        val latch = CountDownLatch(1); var pos = 0L; var dur = 0L; var playing = false
        main.post { runCatching { pos = Playback.position(); dur = Playback.length(); playing = Playback.active.value }; latch.countDown() }
        latch.await(800, TimeUnit.MILLISECONDS)
        val n = Playback.now.value
        put("tv", tvName()); put("party", Party.on.value); put("locked", Party.locked.value); put("guests", Party.guests.value)
        put("pos", pos); put("dur", dur); put("playing", playing)
        val show = Core.unlocked || guest != null
        if (show) n.track?.let { t -> learn(listOf(t)); put("id", t.id); put("title", t.title); put("artist", t.artist); put("by", n.item?.by ?: ""); put("from", n.from) }
        if (show) putJsonArray("queue") { n.upcoming.take(40).also { l -> learn(l.map { it.track }) }.forEach { q -> addJsonObject {
            put("uid", q.uid.toString()); put("id", q.track.id); put("title", q.track.title); put("artist", q.track.artist); put("by", q.by); put("votes", q.votes.size); put("guest", q.guest.isNotEmpty()); put("mine", guest != null && guest in q.votes) } } }
    }

    private fun handle(c: Context, sock: Socket) {
        val r = read(sock) ?: return; val out = sock.getOutputStream()
        val body = runCatching { json.parseToJsonElement(r.body.ifBlank { "{}" }).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        fun str(k: String) = runCatching { body[k]?.jsonPrimitive?.content }.getOrNull() ?: r.query[k] ?: ""
        when {
            r.path == "/party" -> {
                var key = cookie(r, "mg"); if (Party.who(key) == null) key = Party.join(r.query["c"] ?: "") ?: return html(out, 401, LinkPage.closed(tvName()))
                html(out, 200, LinkPage.page(tvName(), host = false), "Set-Cookie: mg=$key; Path=/; HttpOnly; SameSite=Strict; Max-Age=43200\r\n")
            }
            r.path.startsWith("/g/") -> guest(r, out, ::str)
            r.path == "/" -> {
                if (!Core.settings.value.linkEnabled) return html(out, 403, LinkPage.off(tvName()))
                if (phone(r) != null) return html(out, 200, LinkPage.page(tvName(), host = true), keep("mt", cookie(r, "mt"), LinkDevices.KEEP_MS / 1000))
                val code = r.query["p"] ?: ""
                if (code.isEmpty() || !usePair(code)) return html(out, 401, LinkPage.locked(tvName()))
                val key = Party.token(18); val ua = r.headers["user-agent"] ?: ""
                val name = when { ua.contains("iPhone") -> "iPhone"; ua.contains("iPad") -> "iPad"; ua.contains("Android") -> "Android phone"; else -> "Phone" }
                LinkDevices.add(LinkDevice(Party.token(6), hash(key), name, Core.profiles.current.id, System.currentTimeMillis()))
                onMain { Overlays.toast("$name linked to ${Core.profiles.current.name}") }
                lastSeen.value = System.currentTimeMillis()
                html(out, 200, LinkPage.page(tvName(), host = true), keep("mt", key, LinkDevices.KEEP_MS / 1000))
            }
            r.path == "/art" -> {
                // Covers come through the TV, so a phone never contacts an image server itself.
                if (phone(r) == null && Party.who(cookie(r, "mg")) == null) return no(out, 401, "Not linked")
                val t = song(r.query["id"] ?: "") ?: return no(out, 404, "")
                val pic = synchronized(art) { art[t.id] } ?: runCatching {
                    val u = t.art(160)
                    if (u.startsWith("file:")) java.io.File(android.net.Uri.parse(u).path!!).readBytes()
                    else Core.http.newCall(okhttp3.Request.Builder().url(u).build()).execute().use { if (it.isSuccessful) it.body?.bytes() else null }
                }.getOrNull()?.also { b -> synchronized(art) { art[t.id] = b } } ?: return no(out, 404, "")
                send(out, 200, "image/jpeg", pic, cache = "private, max-age=3600")
            }
            r.path.startsWith("/api/") -> {
                val d = phone(r) ?: return no(out, 401, "This phone isn't linked any more. Scan the code on the TV again.")
                if (!Core.settings.value.linkEnabled) return no(out, 403, "The phone remote is switched off on the TV.")
                lastSeen.value = System.currentTimeMillis()
                host(c, d, r, out, ::str)
            }
            else -> no(out, 404, "Not found")
        }
    }

    // ------------------------------------------------------------------ party guests
    private fun guest(r: Req, out: OutputStream, str: (String) -> String) {
        val g = Party.who(cookie(r, "mg")) ?: return no(out, 401, "The party's over, or the code has changed. Scan the one on the TV again.")
        // Only somebody who's been let in can light the screen up.
        if (r.path == "/g/add" || r.path == "/g/vote") onMain { Idle.wake() }
        when (r.path) {
            "/g/state" -> ok(out) { put("name", g.name); state(g.id) }
            "/g/name" -> { g.name = str("name").trim().take(20).ifBlank { g.name }; ok(out) { put("name", g.name) } }
            "/g/search" -> {
                val now = System.currentTimeMillis(); if (now - g.lastSearch < 700) return no(out, 429, "One moment…"); g.lastSearch = now
                val q = str("q").trim().take(80); if (q.length < 2) return ok(out) { songs(emptyList()) }
                val l = find(q, if (str("kind") == "videos") Find.VIDEOS else Find.SONGS); ok(out) { songs(l) }
            }
            "/g/add" -> {
                if (Party.locked.value) return no(out, 403, "The host has closed the queue")
                val t = song(str("id")) ?: return no(out, 404, "Search for it again")
                // Counted and added in one go on the TV's own thread, so quick taps can't slip past the limit.
                val waiting = onMainWait {
                    val n = Playback.now.value.upcoming.count { it.guest == g.id }; val max = Core.settings.value.guestLimit
                    if (max > 0 && n >= max) n else { Playback.guestAdd(t, g.id, g.name); Overlays.toast("${g.name} added ${t.title}"); -1 }
                } ?: return no(out, 503, "The TV is busy. Try again")
                if (waiting >= 0) no(out, 403, "You have $waiting songs waiting. Add more once one has played.") else ok(out)
            }
            "/g/vote" -> { val uid = str("uid").toLongOrNull() ?: return no(out, 404, "That song has gone"); val on = str("on") != "false"; onMain { Playback.guestVote(uid, g.id, on) }; ok(out) }
            else -> no(out, 404, "Not found")
        }
    }

    // ------------------------------------------------------------------ your own phone
    private fun host(c: Context, d: LinkDevice, r: Req, out: OutputStream, str: (String) -> String) {
        if (r.path == "/api/state") { val b = blocked(d); return ok(out) { put("profile", Core.profiles.list.value.firstOrNull { it.id == d.profileId }?.name ?: ""); put("version", BuildConfig.VERSION_NAME); if (b != null) put("blocked", b); state(null) } }
        if (r.path == "/api/forget") { LinkDevices.remove(d.id); onMain { Overlays.toast("${d.name} disconnected") }; return ok(out, "Set-Cookie: mt=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0\r\n") }
        // Every button too: this phone belongs to one profile, and does nothing while another is in use or it's locked.
        blocked(d)?.let { return no(out, 409, it) }
        when (r.path) {
            "/api/key" -> { key(c, str("key")); ok(out) }
            "/api/search" -> { val l = find(str("q").trim().take(80), if (str("kind") == "videos") Find.VIDEOS else Find.SONGS); ok(out) { songs(l) } }
            "/api/play", "/api/queue", "/api/next" -> {
                val t = song(str("id")) ?: Ids.videoId(str("url"))?.let { id -> runCatching { Core.finder.track(id) }.getOrNull() } ?: return no(out, 404, "That isn't a song link")
                if (!Core.mayPlay(t)) return no(out, 403, "That isn't on ${Core.profiles.current.name}'s approved list")
                onMain { Idle.wake(); when (r.path) { "/api/queue" -> Playback.addToEnd(listOf(t)); "/api/next" -> Playback.playNext(listOf(t)); else -> { Playback.play(listOf(t), from = "Your phone"); Nav.openPlayer() } } }
                ok(out)
            }
            "/api/remove" -> { str("uid").toLongOrNull()?.let { u -> onMain { Playback.removeFromQueue(u) } }; ok(out) }
            "/api/jump" -> { str("uid").toLongOrNull()?.let { u -> onMain { Playback.jump(u) } }; ok(out) }
            "/api/seek" -> { str("ms").toLongOrNull()?.let { ms -> onMain { Playback.seekTo(ms) } }; ok(out) }
            "/api/text" -> { val t = str("text").take(120); onMain { Idle.wake(); if (Overlays.keyboard != null || (Nav.tab == Tab.SEARCH && Nav.stack.isEmpty())) LinkInput.text.value = t else Nav.search(t) }; ok(out) }
            "/api/party" -> {
                if (Core.kids != null) return no(out, 403, "Parties are off in a Kids profile")
                when (str("do")) { "start" -> Party.start(); "stop" -> Party.stop(); "lock" -> Party.locked.value = true; "unlock" -> Party.locked.value = false }
                ok(out) { put("party", Party.on.value); put("locked", Party.locked.value) }
            }
            "/api/backup" -> {
                if (Core.kids != null) return no(out, 403, "Not available in a Kids profile")
                if (ask("Save a backup to ${d.name}?", "Every profile's songs, playlists and artists, and your settings. Never history or PINs.") == 0) return no(out, 403, "Not allowed on the TV")
                send(out, 200, "application/json; charset=utf-8", Backup.make().toByteArray(), "Content-Disposition: attachment; filename=\"${Backup.name()}\"\r\n")
            }
            "/api/restore" -> {
                if (Core.kids != null) return no(out, 403, "Not available in a Kids profile")
                val b = runCatching { Backup.read(r.body) }.getOrElse { return no(out, 404, it.message ?: "That file isn't a Music TV backup.") }
                val yes = ask("Restore from ${d.name}?", Backup.summary(b) + "\nEverything is added to what's here; nothing is removed.", more = "Allow, with its settings too".takeIf { b.settings != null })
                if (yes == 0) return no(out, 403, "Not allowed on the TV")
                val kid = Core.kids != null; val msg = Backup.restore(b, settings = yes == 2); onMain { uk.jj.musictv.ui.afterRestore(kid); Overlays.toast(msg) }; ok(out) { put("message", msg) }
            }
            else -> no(out, 404, "Not found")
        }
    }

    /** Tests only: answers the TV's question without a screen. */
    @androidx.annotation.VisibleForTesting @Volatile var testAnswer: Boolean? = null

    /** Asks on the TV and waits up to 30 seconds. 0 is no (or no answer), 1 yes, 2 the bigger yes named by [more]. */
    private fun ask(title: String, sub: String, more: String? = null): Int {
        testAnswer?.let { return if (it) 1 else 0 }
        val latch = CountDownLatch(1); var yes = 0
        onMain { Idle.wake(); Overlays.show(PanelSpec(title, listOfNotNull(PanelItem("Allow") { yes = 1; latch.countDown() }, more?.let { PanelItem(it) { yes = 2; latch.countDown() } }, PanelItem("Don't allow") { latch.countDown() }), subtitle = sub)) }
        latch.await(30, TimeUnit.SECONDS)
        if (yes == 0) onMain { Overlays.close() }
        return yes
    }

    private fun onMain(f: () -> Unit) = main.post { runCatching(f) }
    /** The same, but waits for the answer. Null when the TV didn't get to it in time. */
    private fun <T : Any> onMainWait(f: () -> T): T? { val latch = CountDownLatch(1); var r: T? = null; main.post { r = runCatching(f).getOrNull(); latch.countDown() }; latch.await(4, TimeUnit.SECONDS); return r }

    /** Buttons on the phone become real key presses inside Music TV. */
    private fun key(c: Context, k: String) {
        val am = c.getSystemService(AudioManager::class.java)
        onMain { Idle.touch() }
        fun vol(a: Int) = runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, a, AudioManager.FLAG_SHOW_UI) }
        when (k) {
            "volup" -> vol(AudioManager.ADJUST_RAISE); "voldown" -> vol(AudioManager.ADJUST_LOWER); "mute" -> vol(AudioManager.ADJUST_TOGGLE_MUTE)
            "playpause" -> onMain { Playback.toggle() }; "next" -> onMain { Playback.next() }; "prev" -> onMain { Playback.previous() }
            "look" -> onMain { Idle.wake(); Playback.cycleLook() }
            "home" -> onMain { Idle.wake(); Nav.closePlayer(); Nav.tab(Tab.HOME) }
            else -> {
                val code = when (k) { "up" -> KeyEvent.KEYCODE_DPAD_UP; "down" -> KeyEvent.KEYCODE_DPAD_DOWN; "left" -> KeyEvent.KEYCODE_DPAD_LEFT; "right" -> KeyEvent.KEYCODE_DPAD_RIGHT; "ok" -> KeyEvent.KEYCODE_DPAD_CENTER; "back" -> KeyEvent.KEYCODE_BACK; "menu" -> KeyEvent.KEYCODE_MENU; else -> return }
                onMain {
                    val a = MainActivity.current ?: return@onMain
                    // Android 16 no longer acts on Back sent as a key press, so the app is asked to go back directly.
                    if (code == KeyEvent.KEYCODE_BACK) { if (!Idle.wake()) a.onBackPressedDispatcher.onBackPressed(); return@onMain }
                    val t = SystemClock.uptimeMillis()
                    a.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); a.dispatchKeyEvent(KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0))
                }
            }
        }
    }
}
