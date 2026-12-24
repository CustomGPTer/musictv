// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.SelfUpdate
import kotlinx.coroutines.delay

/**
 * The update box: when torusapps.com has a newer Music TV, it comes up by itself with
 * "Update now" and "Later". It shows once each time the app is opened, so Later (or Back)
 * keeps it away until the next time. It never covers the playing screen; it waits until you leave it.
 * Music TV looks for a new version every time it's opened, and every hour while it's left open.
 * The Update button on Home and the automatic install stay as they were.
 */
object UpdatePopup {
    /** The version the box has already been shown for since the app was last opened. */
    @Volatile var shownFor: String? = null
    /** Goes up each time the app comes to the front, so the box gets its fresh chance even if nothing else changed. */
    var opens by androidx.compose.runtime.mutableIntStateOf(0)
    private var lastCheck = 0L

    /** Called each time the app comes to the front: a fresh chance for the box, and a fresh check every time. */
    fun onAppOpened() {
        shownFor = null
        opens++
        check()
    }

    /** Asks torusapps.com for a newer version (calls a few seconds apart count as one). */
    fun check() {
        val now = System.currentTimeMillis()
        if (now - lastCheck < 10_000L) return
        lastCheck = now
        Core.checkForUpdate()
    }
}

@Composable
fun UpdatePopupHost(ready: Boolean) {
    val ctx = LocalContext.current
    val version by Core.update.collectAsState()
    val st by SelfUpdate.state.collectAsState()
    val playing = Nav.stack.any { it is Route.Player }
    val busy = Overlays.any
    // Left open on its home screen: look again every hour while the TV is showing it.
    val updLife = (androidx.compose.ui.platform.LocalContext.current as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    androidx.compose.runtime.LaunchedEffect(ready && !playing) {
        if (!(ready && !playing)) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(3_600_000L)
            if (updLife?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) != false) UpdatePopup.check()
        }
    }
    LaunchedEffect(version, ready, playing, busy, st.phase, UpdatePopup.opens) {
        val v = version ?: return@LaunchedEffect
        if (!ready || playing || busy || UpdatePopup.shownFor == v) return@LaunchedEffect
        if (st.phase == SelfUpdate.Phase.DOWNLOADING || st.phase == SelfUpdate.Phase.INSTALLING) return@LaunchedEffect
        delay(1500)
        if (Overlays.any || Nav.stack.any { it is Route.Player }) return@LaunchedEffect
        UpdatePopup.shownFor = v
        Overlays.show(PanelSpec("Music TV $v is ready", listOf(
            PanelItem("Update now", "Takes about a minute. Your profiles, library and settings stay.", icon = Icons.Rounded.SystemUpdate) { UpdateFlow.start(ctx) },
            PanelItem("Later", "Ask again next time Music TV is opened", icon = Icons.Rounded.Schedule) {},
        ), subtitle = "A new version of Music TV is out on torusapps.com.", focusIndex = 0))
    }
}
