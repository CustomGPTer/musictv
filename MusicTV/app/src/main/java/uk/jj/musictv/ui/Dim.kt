// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uk.jj.musictv.core.Core
import uk.jj.musictv.core.Idle
import uk.jj.musictv.core.Party
import uk.jj.musictv.data.IdleView
import uk.jj.musictv.data.Look
import uk.jj.musictv.player.Now
import uk.jj.musictv.player.Playback
import uk.jj.musictv.ui.theme.LocalPalette
import uk.jj.musictv.ui.theme.Marquee
import kotlin.math.abs

/** Whether the screen should rest now. Videos, the visualiser, moving lyrics and party codes are never dimmed. */
fun shouldDim(idleMs: Long, minutes: Int, view: IdleView, now: Now, playerOpen: Boolean, party: Boolean, playing: Boolean): Boolean {
    if (minutes <= 0 || view == IdleView.STAY || party || idleMs < minutes * 60_000L) return false
    if (!playerOpen || !playing) return true
    return when (now.look) { Look.COVER -> true; Look.VIDEO -> !now.hasVideo && !now.loading; Look.LYRICS -> now.lyrics?.synced.isNullOrEmpty(); Look.VISUAL -> false }
}

@Composable
fun DimHost() {
    val s by Core.settings.flow.collectAsState()
    LaunchedEffect(Unit) {
        while (true) { delay(5_000); val x = Core.settings.value
            if (!Idle.dim && !Idle.asking && !Overlays.any && shouldDim(Idle.idleMs(), x.idleMinutes, x.idleView, Playback.now.value, Nav.top is Route.Player, Party.on.value, Playback.active.value)) Idle.dim = true
            // Something started that shouldn't be dimmed (a phone put a video on).
            else if (Idle.dim && Playback.now.value.let { it.look == Look.VIDEO && it.hasVideo } && Nav.top is Route.Player) Idle.dim = false }
    }
    LaunchedEffect(Idle.dim) { if (Idle.dim) { delay(1700); Idle.covered = true } else Idle.covered = false }
    AnimatedVisibility(Idle.dim, enter = fadeIn(tween(1500)), exit = fadeOut(tween(350))) { DimView(s.idleView == IdleView.BLACK) }
    AnimatedVisibility(Idle.asking, enter = fadeIn(tween(400)), exit = fadeOut(tween(250))) { StillListening() }
}

/** A dark room's view: the time, and a cover that wanders slowly so nothing marks the screen. */
@Composable
fun DimView(black: Boolean, at: Long? = null) {
    val now by Playback.now.collectAsState(); val unlocked by Core.session.collectAsState()
    var t by remember { mutableStateOf(at ?: System.currentTimeMillis()) }
    if (at == null) LaunchedEffect(Unit) { while (true) { t = System.currentTimeMillis(); delay(1000) } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        if (black) return@BoxWithConstraints
        // Two slow sweeps of different lengths: it takes hours to pass the same way twice.
        fun sweep(period: Double): Float { val k = (t / 1000.0 % period) / period; return (1 - abs(2 * k - 1)).toFloat() }
        val x = (maxWidth - 520.dp) * sweep(431.0); val y = (maxHeight - 190.dp) * sweep(277.0)
        Row(Modifier.offset(x + 20.dp, y + 20.dp).alpha(0.62f), verticalAlignment = Alignment.CenterVertically) {
            val tr = now.track.takeIf { unlocked }
            if (tr != null && tr.art(300).isNotBlank()) { Img(tr.art(300), Modifier.size(120.dp).clip(RoundedCornerShape(14.dp)), fallback = tr.still); Spacer(Modifier.width(24.dp)) }
            Column {
                Text(clockText(), fontFamily = Marquee, fontWeight = FontWeight.Medium, fontSize = 50.sp, color = Color(0xFFCBB7C6))
                if (tr != null) { Text(tr.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFBFA3B8), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 330.dp)); Text(tr.artist, fontSize = 14.sp, color = Color(0xFF8F7A8A), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 330.dp)) }
            }
        }
    }
}

@Composable
fun StillListening() {
    val pal = LocalPalette.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(26.dp)).background(pal.card).padding(horizontal = 46.dp, vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Still listening?", style = MaterialTheme.typography.displayMedium); Spacer(Modifier.height(2.dp))
            Text("Press any button to keep the music going.", style = MaterialTheme.typography.headlineSmall)
            Text("Otherwise it fades out in a minute.", style = MaterialTheme.typography.bodyLarge, color = pal.muted)
        }
    }
}

