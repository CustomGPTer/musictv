// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import uk.jj.musictv.BuildConfig
import uk.jj.musictv.data.Library
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.Profiles
import uk.jj.musictv.data.SettingsStore
import uk.jj.musictv.engine.Catalogue
import uk.jj.musictv.engine.DetailsSource
import uk.jj.musictv.engine.EngineChain
import uk.jj.musictv.engine.Finder
import uk.jj.musictv.engine.FixFile
import uk.jj.musictv.engine.HttpDownloader
import uk.jj.musictv.engine.NewPipeEngine
import uk.jj.musictv.engine.SponsorBlock
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.Tuner
import uk.jj.musictv.engine.VideoDetails

@Serializable
data class RepairStatus(
    val state: State = State.UNKNOWN,
    val ytdlpVersion: String = "",
    val lastCheck: Long = 0,
    val lastUpdate: Long = 0,
    val notice: String = "",
    val message: String = "Not checked yet",
    val engineOrder: List<String> = emptyList(),
    val mainOk: Boolean? = null,
    val backupOk: Boolean? = null,
    val mainError: String = "",
    val backupError: String = "",
    val blocked: Boolean = false,
    val offline: Boolean = false,
    /** Last backup-engine update that failed (blank when the last one worked). */
    val updateError: String = "",
    /** Songs mended while playing since Music TV was installed. */
    val mended: Int = 0,
) {
    @Serializable enum class State { UNKNOWN, OK, DEGRADED, DOWN }
}

/** The app's shared parts, created once in [uk.jj.musictv.MusicApp]. */
object Core {
    lateinit var app: Context; private set
    lateinit var settings: SettingsStore; private set
    lateinit var profiles: Profiles; private set
    /** The current profile's library. Swapped when someone else picks their profile. */
    lateinit var library: Library; private set
    private val libraries = HashMap<String, Library>()
    lateinit var np: NewPipeEngine; private set
    lateinit var ytdlp: YtDlpEngine; private set
    lateinit var chain: EngineChain; private set
    lateinit var catalogue: Catalogue; private set
    lateinit var finder: Finder
    lateinit var tuner: Tuner
    lateinit var skips: SponsorBlock; private set
    val http: OkHttpClient by lazy { HttpDownloader.defaultClient() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _status = MutableStateFlow(RepairStatus())
    val status: StateFlow<RepairStatus> = _status
    fun previewStatus(s: RepairStatus) { _status.value = s }

    private val _update = MutableStateFlow<String?>(null)   // newer version, when one exists
    val update: StateFlow<String?> = _update

    fun init(context: Context) {
        app = context.applicationContext
        settings = SettingsStore(app)
        profiles = Profiles(app)
        library = libraryFor(profiles.active.value)
        np = NewPipeEngine(HttpDownloader(http), settings.value.region)
        ytdlp = YtDlpEngine(app)
        chain = EngineChain(listOf(np, ytdlp), http)
        catalogue = Catalogue(http, settings.value.region)
        finder = Finder(catalogue, np)
        tuner = Tuner(finder)
        skips = SponsorBlock(http)
        runCatching { prefs().getString("status", null)?.let { _status.value = json.decodeFromString(RepairStatus.serializer(), it) } }
        if (_status.value.engineOrder.isNotEmpty()) chain.setOrder(_status.value.engineOrder)
        library.prune(settings.value.historyKeepDays)
    }

    private fun prefs() = app.getSharedPreferences("musictv_repair", Context.MODE_PRIVATE)

    fun libraryFor(id: String): Library = synchronized(libraries) { libraries.getOrPut(id) { Library(app, profiles.libraryFile(id)) } }
    /** Closes and forgets a deleted profile's library, so a restore later starts from a fresh file. */
    fun forgetLibrary(id: String) = synchronized(libraries) { libraries.remove(id)?.close() }

    // ---------------- who's listening
    /** True once someone has picked (and unlocked) a profile. Until then nothing personal is shown and requests wait. */
    val session = MutableStateFlow(false)
    val unlocked: Boolean get() = session.value
    private val waiting = ArrayList<() -> Unit>()
    fun whenUnlocked(f: () -> Unit) { if (unlocked) f() else synchronized(waiting) { waiting += f } }
    fun unlock() { session.value = true; val run = synchronized(waiting) { waiting.toList().also { waiting.clear() } }; run.forEach { it() } }
    /** Whatever is open belongs to the person who had it: a menu left up would still work without their PIN. */
    fun lock() { session.value = false; uk.jj.musictv.ui.Overlays.clear() }

    /** Goes up every time the profile changes, so work started for one listener is never shown to another. */
    @Volatile var profileEpoch = 0; private set
    fun switchProfile(id: String) { profileEpoch++; profiles.select(id); library = libraryFor(id); library.prune(settings.value.historyKeepDays) }

    /** Fills in artists that 1.0.0 lost, from the albums the songs came from. Does nothing once there are none. */
    fun mendNames() = scope.launch { val lib = library; for (a in lib.nameless().take(40)) { runCatching { lib.nameFrom(finder.album(a).tracks) }; kotlinx.coroutines.delay(400) } }

    val kids: Profile? get() = profiles.current.takeIf { it.kids }
    fun mayPlay(t: Track): Boolean = profiles.current.approves(t)
    /** What can be shown: no blocked artists or "not for me" songs, and in a Kids profile only what's approved. */
    fun visible(l: List<Track>): List<Track> { val p = profiles.current; return l.filter { library.allowed(it) && p.approves(it) } }

    fun historyPaused(): Boolean = settings.value.historyPaused || library.value.historyPaused

    fun setRegion(code: String) { settings.update { it.copy(region = code) }; np.setCountry(code); catalogue.country = code; finder = Finder(catalogue, np); tuner = Tuner(finder) }

    // ---------------- network
    fun online(): Boolean = runCatching {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    /** Runs [f] each time the TV gets back online. */
    fun onReconnect(f: () -> Unit) {
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { f() }
            })
        }
    }

    suspend fun details(id: String, fresh: Boolean = false): VideoDetails = withContext(Dispatchers.IO) { chain.details(id, useCache = !fresh) }

    // ---------------- loudness, remembered per song so the next play starts at the right volume
    private val gains by lazy { app.getSharedPreferences("musictv_gains", Context.MODE_PRIVATE) }
    fun gainFor(id: String): Float = runCatching { gains.getFloat(id, 0f) }.getOrDefault(0f)
    fun rememberGain(id: String, db: Float) {
        if (db.isNaN()) return
        runCatching { if (gains.all.size > 1500) gains.edit().clear().apply(); gains.edit().putFloat(id, db).apply() }
    }

    // ---------------- self-repair
    private const val TEST_VIDEO = "jNQXAC9IVRw"
    private val repairing = Mutex()
    @Volatile private var lastFix = 0L
    @Volatile private var lastQuick = 0L

    private fun saveStatus(s: RepairStatus) { _status.value = s; prefs().edit().putString("status", json.encodeToString(RepairStatus.serializer(), s)).apply() }
    fun countMended() { saveStatus(_status.value.copy(mended = _status.value.mended + 1)) }

    /** Turns a raw engine error into a short line without tool or site names. */
    fun clean(m: String) = m.replace(Regex("^\\s*ERROR:\\s*"), "").replace(Regex("\\[[a-zA-Z_:]+]\\s*[\\w-]{0,20}:\\s*"), "")
        .replace(Regex("youtube-?dl|yt-dlp", RegexOption.IGNORE_CASE), "the backup engine").replace("YouTube", "the video site", ignoreCase = true).trim().take(160).ifBlank { "Failed" }

    /**
     * The signed fix file, shared with Vidora and Vidora TV: one fix mends all of them. Music TV only obeys it
     * when the signature matches the key built into the app. Returns the status with the fix applied.
     */
    private fun readFix(st: RepairStatus): RepairStatus = runCatching {
        lastFix = System.currentTimeMillis()
        val text = http.newCall(Request.Builder().url("https://raw.githubusercontent.com/${BuildConfig.FIX_REPO}/main/fix.json").build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
        val fix = text?.let { FixFile.verify(it, BuildConfig.FIX_KEY) } ?: return st
        if (fix.engineOrder.isNotEmpty()) chain.setOrder(fix.engineOrder)
        st.copy(notice = fix.notice, engineOrder = fix.engineOrder, lastUpdate = if (fix.forceYtdlpUpdate && System.currentTimeMillis() - st.lastUpdate > 3 * 3600_000L) 0 else st.lastUpdate)
    }.getOrDefault(st)

    private fun updateBackup(st: RepairStatus): RepairStatus {
        val r = ytdlp.update()
        return if (r.ok) st.copy(lastUpdate = System.currentTimeMillis(), ytdlpVersion = ytdlp.version(), updateError = "") else st.copy(updateError = clean(r.message))
    }

    /**
     * A song wouldn't play with fresh links: fetch the fix file and the newest backup engine straight away
     * instead of waiting for tonight's check. At most once every ten minutes, and never longer than 45 seconds.
     */
    suspend fun quickRepair(): Boolean = withContext(Dispatchers.IO) {
        if (!settings.value.autoRepair || !online() || System.currentTimeMillis() - lastQuick < 600_000L) return@withContext false
        lastQuick = System.currentTimeMillis()
        withTimeoutOrNull(45_000) {
            repairing.withLock {
                var st = _status.value
                if (System.currentTimeMillis() - lastFix > 300_000L) st = readFix(st)
                if (System.currentTimeMillis() - st.lastUpdate > 6 * 3600_000L) st = updateBackup(st)
                saveStatus(st)
            }
            true
        } ?: false
    }

    /** Daily (or on demand): read the signed fix file, update the backup engine, then test both engines for real. */
    suspend fun repair(force: Boolean = false, updateEngine: Boolean = true): RepairStatus = withContext(Dispatchers.IO) {
        repairing.withLock {
            var st = _status.value.copy(message = "Checking…"); _status.value = st
            val online = online()
            if (online) st = readFix(st)
            // "Check now" always updates; the daily job only does when "Repair by itself" is on.
            if (online && updateEngine && (force || (settings.value.autoRepair && System.currentTimeMillis() - st.lastUpdate > 20 * 3600_000L))) st = updateBackup(st)
            fun test(src: DetailsSource): String = runCatching {
                val code = chain.check(src.details(TEST_VIDEO))
                if (code in 200..299) "" else if (code == 0) "No connection to the music server" else "Stream link refused (HTTP $code)"
            }.getOrElse { t -> clean((t.message ?: t.javaClass.simpleName).lineSequence().lastOrNull { it.isNotBlank() } ?: "Failed") }
            val main = if (online) test(np) else "No internet connection"
            // Starting the backup engine is slow on a TV, so at launch it's only tested when the main one is broken.
            val testBackup = updateEngine || main.isNotEmpty()
            val back = if (!online) "No internet connection" else if (testBackup) test(ytdlp) else st.backupError
            val mainOk = main.isEmpty(); val backupOk = back.isEmpty()
            val blocked = !mainOk && !backupOk && (HttpDownloader.looksBlocked(main) || HttpDownloader.looksBlocked(back))
            val offline = !online || (main.startsWith("No connection") && back.startsWith("No connection"))
            val state = when { mainOk -> RepairStatus.State.OK; backupOk -> RepairStatus.State.DEGRADED; else -> RepairStatus.State.DOWN }
            if (!mainOk && backupOk) chain.setOrder(listOf(ytdlp.name, np.name)) else if (mainOk && st.engineOrder.isEmpty()) chain.setOrder(listOf(np.name, ytdlp.name))
            st = st.copy(state = state, mainOk = mainOk, backupOk = if (testBackup) backupOk else st.backupOk, lastCheck = System.currentTimeMillis(), mainError = main, backupError = back, blocked = blocked, offline = offline,
                message = when (state) {
                    RepairStatus.State.OK -> "Everything is working"
                    RepairStatus.State.DEGRADED -> "Running on the backup engine while the main engine waits for a fix"
                    else -> if (offline) "This TV isn't connected to the internet. Check the network, then choose Check now."
                        else if (blocked) "The video site is blocking this internet connection. If a VPN is on, turn it off or leave Music TV out of it in the VPN's settings, then choose Check now."
                        else "Songs aren't loading right now. Music TV will keep checking for a fix."
                })
            saveStatus(st)
            st
        }
    }

    // ---------------- app updates
    /** Checks the signed torusapps.com catalogue; with automatic updates on, the new version is fetched and checked straight away. */
    fun checkForUpdate() = scope.launch { runCatching { _update.value = SelfUpdate.check(app, fetch = settings.value.autoUpdate)?.version } }
    fun setUpdate(v: String?) { _update.value = v }

    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }
}
