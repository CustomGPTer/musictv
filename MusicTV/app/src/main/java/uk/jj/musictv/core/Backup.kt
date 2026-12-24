// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import uk.jj.musictv.BuildConfig
import uk.jj.musictv.data.Library
import uk.jj.musictv.data.LibraryData
import uk.jj.musictv.data.Profile
import uk.jj.musictv.data.Settings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One file with everything: settings, every profile, and each one's songs, playlists and artists. */
@Serializable data class BackupFile(val app: String = "", val version: String = "", val made: Long = 0, val settings: Settings? = null, val profiles: List<Profile> = emptyList(), val libraries: Map<String, LibraryData> = emptyMap())

/**
 * Backups are files you keep: a weekly one on the TV, and one you can save to a phone from the phone page.
 * PINs, linked phones and listening history are left out.
 */
object Backup {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    fun make(): String {
        val ps = Core.profiles.list.value
        return json.encodeToString(BackupFile.serializer(), BackupFile("Music TV", BuildConfig.VERSION_NAME, System.currentTimeMillis(), Core.settings.value.copy(parentPinHash = "", parentCodeHash = ""),
            ps.map { it.copy(pinHash = "", pinCodeHash = "") }, ps.associate { it.id to Core.libraryFor(it.id).value.copy(history = emptyList(), searches = emptyList(), resume = uk.jj.musictv.data.Resume()) }))
    }

    fun name() = "Music TV backup ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.UK).format(Date())}.json"

    /** Reads and checks the whole file before anything on the TV changes. */
    fun read(text: String): BackupFile {
        val b = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrElse { throw IllegalArgumentException("That file isn't a Music TV backup.") }
        if (b.app != "Music TV" || b.profiles.isEmpty()) throw IllegalArgumentException("That file isn't a Music TV backup.")
        return b
    }

    fun summary(b: BackupFile): String = b.profiles.joinToString("\n") { p -> val d = b.libraries[p.id]; "${p.name}: ${d?.songs?.size ?: 0} songs, ${d?.playlists?.size ?: 0} playlists, ${d?.artists?.size ?: 0} artists" }

    /** The profile a new TV starts with, never renamed, recoloured or given a song: it takes on the one in the backup. */
    private fun untouched(p: Profile): Boolean = p.name == "Me" && p.colour == 0 && p.icon == 0 && !p.kids && !p.locked &&
        Core.libraryFor(p.id).value.let { it.songs.isEmpty() && it.playlists.isEmpty() && it.artists.isEmpty() && it.albums.isEmpty() && it.stations.isEmpty() }

    /**
     * Adds everything in [b] to what's here; nothing on the TV is lost. If any part can't be saved, it is all put back.
     * [settings] brings the backup's settings too, all but what belongs to this TV: its PIN and whether phones may connect.
     */
    fun restore(b: BackupFile, settings: Boolean = false): String {
        val before = Core.profiles.list.value; val done = ArrayList<Pair<Library, LibraryData>>()
        val list = before.map { mine -> b.profiles.firstOrNull { it.id == mine.id }?.takeIf { untouched(mine) }?.copy(pinHash = "", pinCodeHash = "") ?: mine } +
            b.profiles.filter { p -> before.none { it.id == p.id } }.map { it.copy(pinHash = "", pinCodeHash = "") }
        if (!Core.profiles.replaceAll(list)) return "Nothing was changed: the TV couldn't save the profiles."
        var songs = 0; var lists = 0
        for (p in b.profiles) {
            val lib = Core.libraryFor(p.id); val old = lib.value
            val (s, l) = lib.merge(b.libraries[p.id] ?: continue); songs += s; lists += l
            if (!lib.flushNow()) { lib.replaceAll(old); done.forEach { (x, o) -> x.replaceAll(o) }; Core.profiles.replaceAll(before); return "Nothing was changed: the TV's storage is full." }
            done += lib to old
        }
        val s = b.settings.takeIf { settings } ?: return "Restored: $songs songs and $lists playlists added."
        val region = Core.settings.value.region
        Core.settings.update { now -> s.copy(parentPinHash = now.parentPinHash, parentCodeHash = now.parentCodeHash, linkEnabled = now.linkEnabled, voiceNoticeShown = now.voiceNoticeShown, onboarded = now.onboarded, tipsShown = now.tipsShown) }
        if (s.region != region) Core.setRegion(s.region)
        return "Restored: $songs songs and $lists playlists added, and your settings."
    }

    private fun folder(c: Context) = File(c.getExternalFilesDir(null) ?: c.filesDir, "Backups").apply { mkdirs() }

    private const val WEEKLY = " weekly"
    /** Only the weekly ones are ever tidied away; one you made yourself stays until you delete it. */
    internal fun isWeekly(name: String) = name.removeSuffix(".json").replace(Regex(" \\(\\d+\\)$"), "").endsWith(WEEKLY)

    /** Saves to Documents › Music TV (Android 10 and later) or Music TV's own folder. Returns where, in words. */
    fun save(c: Context, weekly: Boolean = false): String {
        val text = make(); val name = if (weekly) name().removeSuffix(".json") + WEEKLY + ".json" else name()
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "application/json"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/Music TV") }
            val u = c.contentResolver.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v)
            if (u != null) {
                try { c.contentResolver.openOutputStream(u, "wt")!!.use { it.write(text.toByteArray()) }; return "Documents › Music TV" } catch (t: Throwable) { runCatching { c.contentResolver.delete(u, null, null) } }
            }
        }
        File(folder(c), name).writeText(text)
        return "Music TV's own folder on this TV"
    }

    /** What's on the TV, newest first: a name and a way to read it. */
    fun saved(c: Context): List<Pair<String, () -> String>> {
        val out = ArrayList<Pair<String, () -> String>>()
        ours(c).forEach { (n, u) -> out += n to { c.contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() } } }
        folder(c).listFiles()?.filter { it.name.endsWith(".json") }?.forEach { f -> out += f.name to { f.readText() } }
        return out.sortedByDescending { it.first }
    }

    private fun ours(c: Context): List<Pair<String, Uri>> {
        if (Build.VERSION.SDK_INT < 29) return emptyList()
        val base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY); val out = ArrayList<Pair<String, Uri>>()
        runCatching {
            c.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf(Environment.DIRECTORY_DOCUMENTS + "/Music TV%", "Music TV backup%"), "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { q -> while (q.moveToNext()) out += q.getString(1) to ContentUris.withAppendedId(base, q.getLong(0)) }
        }
        return out
    }

    /** Keeps the last [keep] weekly backups. */
    fun rotate(c: Context, keep: Int) {
        ours(c).filter { isWeekly(it.first) }.drop(keep).forEach { (_, u) -> runCatching { c.contentResolver.delete(u, null, null) } }
        folder(c).listFiles()?.filter { isWeekly(it.name) }?.sortedByDescending { it.name }?.drop(keep)?.forEach { it.delete() }
    }
}
