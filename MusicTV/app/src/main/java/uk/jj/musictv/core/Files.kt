// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import uk.jj.musictv.data.SafeFile
import uk.jj.musictv.engine.Track
import uk.jj.musictv.engine.sha256Hex
import java.io.File

/** Music on a USB stick or drive, or in the TV's own storage. Nothing is copied; songs play straight from the drive. */
object Files {
    data class Drive(val name: String, val removable: Boolean, val tracks: List<Track>, val folders: Map<String, List<Track>>)
    @Serializable private data class Tags(val title: String = "", val artist: String = "", val album: String = "", val sec: Long = 0, val art: String = "")

    val drives = MutableStateFlow<List<Drive>>(emptyList())
    val scanning = MutableStateFlow(false)
    /** Kinds the player can really play (it has no way of reading WMA or AIFF). */
    internal val TYPES = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "mka")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val store by lazy { File(Core.app.filesDir, "data/tags.json") }
    private val tags = HashMap<String, Tags>()
    private var job: Job? = null
    private var listening = false

    val permission: String get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED

    fun id(where: String) = "file-" + sha256Hex(where).take(16)

    /** Looks again when a drive goes in or comes out. */
    fun listen(c: Context) {
        if (listening) return; listening = true
        runCatching {
            c.applicationContext.registerReceiver(object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { if (allowed(x)) scan(x) } },
                IntentFilter().apply { addAction(Intent.ACTION_MEDIA_MOUNTED); addAction(Intent.ACTION_MEDIA_UNMOUNTED); addAction(Intent.ACTION_MEDIA_REMOVED); addAction(Intent.ACTION_MEDIA_BAD_REMOVAL); addDataScheme("file") })
        }
    }

    fun scan(c: Context) {
        val app = c.applicationContext
        job?.cancel()
        job = Core.scope.launch {
            scanning.value = true
            try {
                if (tags.isEmpty()) SafeFile.read(store) { json.decodeFromString(MapSerializer(String.serializer(), Tags.serializer()), it) }?.let { tags.putAll(it) }
                val out = ArrayList<Drive>()
                for ((name, dir, usb) in places(app)) { val files = walk(dir); if (files.isNotEmpty() || usb) out += drive(name, usb, dir, files); drives.value = out.toList() }
                // Some TVs only show a drive through Android's media list, or through a folder someone picked.
                val seen = out.flatMap { it.tracks }.map { File(Uri.parse(it.uri).path ?: "").name }.toSet()
                val listed = listed(app).filter { it.second !in seen }.map { it.first }
                if (listed.isNotEmpty()) out += Drive("More on this TV", false, listed, listed.groupBy { it.album.ifBlank { "Songs" } })
                chosen(app)?.let { out += it }
                drives.value = out.toList()
                SafeFile.write(store, json.encodeToString(MapSerializer(String.serializer(), Tags.serializer()), tags))
            } finally { scanning.value = false }
        }
    }

    private fun places(c: Context): List<Triple<String, File, Boolean>> {
        val out = ArrayList<Triple<String, File, Boolean>>()
        val sm = c.getSystemService(StorageManager::class.java)
        for (v in sm.storageVolumes) {
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory else runCatching { v.javaClass.getMethod("getPath").invoke(v) as? String }.getOrNull()?.let(::File)
            if (dir == null || !dir.canRead()) continue
            if (v.isPrimary) File(dir, Environment.DIRECTORY_MUSIC).takeIf { it.isDirectory }?.let { out += Triple("This TV", it, false) }
            else out += Triple(runCatching { v.getDescription(c) }.getOrNull() ?: "USB drive", dir, true)
        }
        // Drives that aren't announced as volumes still appear here on many TVs.
        File("/storage").listFiles()?.filter { it.isDirectory && it.canRead() && it.name !in setOf("emulated", "self") && out.none { o -> o.second.absolutePath == it.absolutePath } }?.forEach { out += Triple("USB drive", it, true) }
        return out
    }

    private fun walk(dir: File): List<File> = runCatching {
        dir.walkTopDown().maxDepth(9).onEnter { !it.name.startsWith(".") && it.name != "Android" }.filter { it.isFile && it.extension.lowercase() in TYPES && !it.name.startsWith(".") }.take(6000).toList()
    }.getOrDefault(emptyList())

    private suspend fun drive(name: String, usb: Boolean, root: File, files: List<File>): Drive {
        val l = ArrayList<Track>(); val folders = LinkedHashMap<String, MutableList<Track>>()
        for (f in files.sortedBy { it.absolutePath.lowercase() }) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) break
            val t = track(Uri.fromFile(f), f.absolutePath, f.length(), f.nameWithoutExtension) { it.setDataSource(f.absolutePath) }
            l += t; folders.getOrPut(f.parentFile?.relativeTo(root)?.path?.ifBlank { name } ?: name) { ArrayList() } += t
        }
        return Drive(name, usb, l, folders)
    }

    private fun track(uri: Uri, where: String, size: Long, file: String, open: (MediaMetadataRetriever) -> Unit): Track {
        val k = "$where|$size"; val id = id(where)
        // Covers are kept where the TV may clear them; one that has gone is taken from the song again.
        tags[k]?.let { if (it.art.isNotBlank() && Uri.parse(it.art).path?.let { p -> File(p).exists() } != true) tags.remove(k) }
        val g = tags.getOrPut(k) {
            val m = MediaMetadataRetriever()
            try {
                open(m)
                fun s(n: Int) = m.extractMetadata(n)?.trim().orEmpty()
                val pic = runCatching { m.embeddedPicture }.getOrNull()?.let { b -> File(Core.app.cacheDir, "art").apply { mkdirs() }.resolve("$id.jpg").also { it.writeBytes(b) }.let { Uri.fromFile(it).toString() } } ?: ""
                Tags(s(MediaMetadataRetriever.METADATA_KEY_TITLE), s(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifBlank { s(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) }, s(MediaMetadataRetriever.METADATA_KEY_ALBUM), (s(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0) / 1000, pic)
            } catch (t: Throwable) { Tags() } finally { runCatching { m.release() } }
        }
        // No tags: "Artist - Title.mp3" is the usual way of naming a file.
        val bare = file.replace(Regex("^\\d{1,3}[ ._-]+"), "").replace('_', ' ').trim()
        val title = g.title.ifBlank { bare.substringAfter(" - ", bare) }; val artist = g.artist.ifBlank { bare.substringBefore(" - ", "") }
        return Track(id, title, artist, album = g.album, durationSec = g.sec, thumb = g.art, uri = uri.toString())
    }

    private fun listed(c: Context): List<Pair<Track, String>> {
        val out = ArrayList<Pair<Track, String>>()
        val from = if (Build.VERSION.SDK_INT >= 29) MediaStore.getExternalVolumeNames(c).map { MediaStore.Audio.Media.getContentUri(it) } else listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        for (base in from) runCatching {
            c.contentResolver.query(base, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DISPLAY_NAME),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE")?.use { q ->
                while (q.moveToNext() && out.size < 6000) { if ((q.getString(5) ?: "").substringAfterLast('.', "mp3").lowercase() !in TYPES) continue
                    val u = ContentUris.withAppendedId(base, q.getLong(0)).toString()
                    out += Track(id(u), q.getString(1) ?: "Song", q.getString(2)?.takeIf { it != "<unknown>" } ?: "", album = q.getString(3)?.takeIf { it != "<unknown>" } ?: "", durationSec = q.getLong(4) / 1000, uri = u) to (q.getString(5) ?: "") }
            }
        }
        return out
    }

    // ---------------- a folder picked by hand, for TVs that hide their USB drives from apps
    private fun prefs(c: Context) = c.getSharedPreferences("musictv_folder", Context.MODE_PRIVATE)
    fun picker(c: Context): Intent? = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).takeIf { it.resolveActivity(c.packageManager) != null }
    fun choose(c: Context, u: Uri) { runCatching { c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }; prefs(c).edit().putString("tree", u.toString()).apply(); scan(c) }

    private fun chosen(c: Context): Drive? {
        val root = prefs(c).getString("tree", null)?.let { DocumentFile.fromTreeUri(c, Uri.parse(it)) }?.takeIf { runCatching { it.canRead() }.getOrDefault(false) } ?: return null
        val folders = LinkedHashMap<String, MutableList<Track>>(); var n = 0
        fun go(d: DocumentFile, path: String, depth: Int) {
            for (f in d.listFiles()) {
                val name = f.name ?: continue
                if (f.isDirectory && depth < 8 && !name.startsWith(".")) go(f, if (path.isEmpty()) name else "$path/$name", depth + 1)
                else if (f.isFile && name.substringAfterLast('.', "").lowercase() in TYPES && n++ < 4000) folders.getOrPut(path.ifEmpty { root.name ?: "Folder" }) { ArrayList() } += track(f.uri, f.uri.toString(), f.length(), name.substringBeforeLast('.')) { m -> m.setDataSource(c, f.uri) }
            }
        }
        runCatching { go(root, "", 0) }
        val all = folders.values.flatten()
        return if (all.isEmpty()) null else Drive(root.name ?: "Chosen folder", true, all, folders)
    }
}
