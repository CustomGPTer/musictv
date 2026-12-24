// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import uk.jj.musictv.core.Core
import uk.jj.musictv.engine.Album
import uk.jj.musictv.engine.Artist
import uk.jj.musictv.engine.ListRef
import uk.jj.musictv.engine.Track

/** The places in the side menu. */
enum class Tab(val label: String) { SEARCH("Search"), HOME("Home"), CHANNELS("Channels"), LIBRARY("Library"), PHONE("Phone and party"), SETTINGS("Settings") }

/** Screens opened on top of the side-menu places. */
sealed interface Route {
    data class Person(val a: Artist) : Route
    data class Record(val a: Album) : Route
    data class LocalList(val id: String) : Route
    data class RemoteList(val p: ListRef) : Route
    data object Saved : Route
    data object History : Route
    data object Gone : Route
    data object Files : Route
    data class Folder(val title: String, val tracks: List<Track>) : Route
    /** Making or changing one of your own channels ([id] is null for a new one). */
    data class MakeStation(val id: String?) : Route
    data object Profiles : Route
    data object Player : Route
}

object Nav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Route>()
    /** Set when the side menu should take focus (e.g. after Back on a top-level screen). */
    var railFocusTick by mutableStateOf(0)
    /** Search text set from elsewhere (voice, the phone page). */
    var pendingSearch by mutableStateOf<String?>(null)

    val top: Route? get() = stack.lastOrNull()

    fun go(r: Route) {
        if (r is Route.Player) { stack.removeAll { it is Route.Player } }
        stack.add(r)
    }

    fun tab(t: Tab) { stack.removeAll { it !is Route.Player }; tab = t }

    /** Returns false when there is nothing left to go back to. */
    fun back(): Boolean {
        if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); return true }
        return false
    }

    /** Opens the playing screen over whatever is showing. */
    fun openPlayer() { if (stack.none { it is Route.Player }) stack.add(Route.Player) }

    fun closePlayer() { stack.removeAll { it is Route.Player } }

    fun search(q: String) { pendingSearch = q; closePlayer(); tab(Tab.SEARCH) }
}

data class PanelItem(
    val label: String,
    val detail: String = "",
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val danger: Boolean = false,
    val keepOpen: Boolean = false,
    val onSelect: () -> Unit,
)

/** [live] panels rebuild their items after each keepOpen press, so ticks and values stay right. */
data class PanelSpec(val title: String, val items: List<PanelItem>, val subtitle: String = "", val image: String = "", val focusIndex: Int = -1, val live: (() -> PanelSpec)? = null)

/** One-at-a-time overlays drawn above every screen. */
object Overlays {
    var panel by mutableStateOf<PanelSpec?>(null)
    var toast by mutableStateOf<Pair<String, Long>?>(null)
    var keyboard by mutableStateOf<KeyboardAsk?>(null)
    var pin by mutableStateOf<PinAsk?>(null)
    var qr by mutableStateOf<QrAsk?>(null)

    /** Nothing opens over a locked profile but the PIN pad itself. */
    fun show(p: PanelSpec) { if (Core.unlocked) panel = p }
    /** Shuts everything at once: the profile has been locked, or somebody else is taking over. */
    fun clear() { panel = null; keyboard = null; pin = null; qr = null; LinkInput.text.value = null }
    fun close() { panel = null }
    fun toast(text: String) { toast = text to System.currentTimeMillis() }
    fun ask(title: String, initial: String = "", hint: String = "", onDone: (String) -> Unit) { if (Core.unlocked) keyboard = KeyboardAsk(title, initial, hint, onDone) }
    fun askPin(title: String, sub: String = "", forgot: Forgot? = null, onDone: (String) -> Boolean) { pin = PinAsk(title, sub, onDone, forgot) }
    fun showQr(title: String, url: String, body: String) { if (Core.unlocked) qr = QrAsk(title, url, body) }
    val any get() = panel != null || keyboard != null || pin != null || qr != null
}

data class KeyboardAsk(val title: String, val initial: String, val hint: String, val onDone: (String) -> Unit)
/** [onDone] returns true when the PIN was right (the pad closes) or false (it shakes and clears). */
data class PinAsk(val title: String, val sub: String, val onDone: (String) -> Boolean, val forgot: Forgot? = null)
/** The way in when a PIN is forgotten: the hash of the code shown when it was made (blank when there wasn't one), and what happens once it's typed. */
data class Forgot(val hash: String, val onRight: () -> Unit)
data class QrAsk(val title: String, val url: String, val body: String)
