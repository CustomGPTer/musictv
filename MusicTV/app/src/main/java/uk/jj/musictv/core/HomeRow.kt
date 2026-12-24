// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import kotlinx.coroutines.launch
import uk.jj.musictv.R
import uk.jj.musictv.ui.Feed

/**
 * A "Music TV" row on the TV's own home screen: carry on listening, your mixes, and songs played lately.
 * Older Android TV home screens show it; Google TV mostly hides rows from apps that aren't on the Play Store,
 * and Fire TV has none, so every call here quietly does nothing where it isn't supported.
 */
object HomeRow {
    private const val CHANNEL = "music_foryou"
    private fun hidden(c: Context) = c.getSharedPreferences("musictv_home_row", Context.MODE_PRIVATE)
    private fun key() = "hidden_" + Core.profiles.current.id
    fun hide(c: Context, id: String) { val now = ((hidden(c).getStringSet(key(), emptySet()) ?: emptySet()).toList() + id).takeLast(300).toSet(); hidden(c).edit().putStringSet(key(), now).apply() }

    private class Tile(val id: String, val title: String, val sub: String, val art: String, val link: String)

    @Synchronized fun publish(c: Context) { runCatching { row(c) } }

    private fun row(c: Context) {
        val helper = PreviewChannelHelper(c)
        val mine = helper.allChannels.firstOrNull { it.internalProviderId == CHANNEL }
        // A PIN-locked or Kids profile's music never sits on the TV's own home screen for anyone to see.
        if (!Core.settings.value.tvHomeRow || Core.kids != null || Core.profiles.current.locked) { mine?.let { helper.deletePreviewChannel(it.id) }; return }
        val d = Core.library.value; val skip = hidden(c).getStringSet(key(), emptySet()) ?: emptySet()
        val tiles = buildList {
            d.resume.queue.getOrNull(d.resume.index)?.track?.let { add(Tile("resume:${it.id}", "Carry on: ${it.title}", it.artist, it.art(480), "musictv://resume")) }
            Feed.mixes.value.forEach { m -> m.seeds.firstOrNull()?.let { add(Tile("mix:${m.id}", m.name, m.blurb, it.art(480), "musictv://mix?id=${Uri.encode(m.id)}")) } }
            d.history.filter { !it.track.isLocal }.take(12).forEach { add(Tile("song:${it.track.id}", it.track.title, it.track.artist, it.track.art(480), "musictv://song?v=${it.track.id}")) }
        }.filter { it.id !in skip && it.art.startsWith("https") }.take(16)
        if (tiles.isEmpty()) return
        val id = mine?.id ?: helper.publishDefaultChannel(PreviewChannel.Builder().setDisplayName("Music TV").setInternalProviderId(CHANNEL).setAppLinkIntentUri(Uri.parse("musictv://home")).setLogo(logo(c)).build())
        c.contentResolver.delete(TvContractCompat.buildPreviewProgramsUriForChannel(id), null, null)
        tiles.forEachIndexed { i, t ->
            helper.publishPreviewProgram(PreviewProgram.Builder().setChannelId(id).setType(TvContractCompat.PreviewPrograms.TYPE_TRACK).setTitle(t.title).setDescription(t.sub)
                .setPosterArtUri(Uri.parse(t.art)).setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_1_1).setWeight(1000 - i).setIntentUri(Uri.parse(t.link)).setInternalProviderId(t.id).build())
        }
    }

    fun idOf(c: Context, u: Uri): String? = runCatching { c.contentResolver.query(u, arrayOf("internal_provider_id"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()

    private fun logo(c: Context): Bitmap { val d = ContextCompat.getDrawable(c, R.mipmap.ic_launcher)!!; val b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 160, 160); d.draw(Canvas(b)); return b }
}

/** The TV asks for the row after an install or a restart, and says when someone hides a tile: it isn't added again. */
class HomeRowReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        Core.scope.launch {
            runCatching {
                if (i.action == TvContractCompat.ACTION_PREVIEW_PROGRAM_BROWSABLE_DISABLED) HomeRow.idOf(c, TvContractCompat.buildPreviewProgramUri(i.getLongExtra(TvContractCompat.EXTRA_PREVIEW_PROGRAM_ID, -1)))?.let { HomeRow.hide(c, it) }
                else HomeRow.publish(c)
            }
            pending.finish()
        }
    }
}
