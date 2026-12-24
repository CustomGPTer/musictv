// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.SelfUpdate
import uk.jj.musictv.player.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Update now", from Home or Settings › About: allow once, download, check, install. */
object UpdateFlow {
    @Volatile var waitingForPermission = false

    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (!SelfUpdate.allowed(app)) { askPermission(ctx); return }
        if (SelfUpdate.state.value.phase == SelfUpdate.Phase.INSTALLING || SelfUpdate.state.value.phase == SelfUpdate.Phase.DOWNLOADING) { Overlays.toast("The update is already on its way"); return }
        Core.scope.launch {
            if (SelfUpdate.state.value.phase != SelfUpdate.Phase.READY) {
                withContext(Dispatchers.Main) { Overlays.toast("Downloading the update…") }
                SelfUpdate.check(app, fetch = true)
            }
            val st = SelfUpdate.state.value
            if (st.phase == SelfUpdate.Phase.READY) {
                // Only the on-screen bits run on the screen's thread; saving, checking and copying the
                // update happen here in the background, so a big file on slow storage can't freeze the remote.
                withContext(Dispatchers.Main) {
                    runCatching { Playback.pause(); Playback.keep(now = true) }
                    Overlays.toast("Installing Music TV ${st.version}. It closes for a moment; open it again from the home screen.")
                }
                runCatching { Core.library.flushNow() }
                val ok = SelfUpdate.install(app, quiet = false)
                if (!ok) withContext(Dispatchers.Main) { SelfUpdate.state.value.message?.let { Overlays.toast(it) } }
                return@launch
            }
            withContext(Dispatchers.Main) {
                when (st.phase) {
                    SelfUpdate.Phase.UP_TO_DATE -> { Core.setUpdate(null); Overlays.toast("Music TV is up to date") }
                    SelfUpdate.Phase.FAILED -> Overlays.toast(st.message ?: "The update didn't download. Try again later.")
                    else -> {}
                }
            }
        }
    }

    fun askPermission(ctx: Context) {
        Overlays.show(PanelSpec("Let Music TV update itself", listOf(
            PanelItem("Open the TV's settings", "Switch on Music TV, then press Back", icon = Icons.Rounded.Settings) {
                val i = SelfUpdate.permissionIntent(ctx)
                if (i != null && runCatching { ctx.startActivity(i) }.isSuccess) waitingForPermission = true
                else Overlays.toast("Open the TV's Settings and look for Install unknown apps or Unknown sources")
            },
            PanelItem("Not now", icon = Icons.Rounded.Close) {},
        ), subtitle = "The TV needs your OK once. In its settings, find “Install unknown apps” (on some TVs “Unknown sources”, under Security & restrictions) and switch Music TV on. After that, updates install by themselves."))
    }

    /** Short status line for the update row and chip. */
    fun label(st: SelfUpdate.State, version: String): String = when (st.phase) {
        SelfUpdate.Phase.DOWNLOADING -> "Downloading $version · ${(st.progress * 100).toInt()}%"
        SelfUpdate.Phase.READY -> "Install $version now"
        SelfUpdate.Phase.INSTALLING -> "Installing $version…"
        SelfUpdate.Phase.FAILED -> "Try again: update to $version"
        else -> "Update to $version"
    }
}
