package com.akis.tv

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PlayReq(
    val title: String, val url: String, val key: String, val live: Boolean,
    val epgStreamId: String? = null, val channel: String = ""
)

@Composable
fun PlayerScreen(req: PlayReq, st: AppState, pid: String, api: XtreamApi?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember { ExoPlayer.Builder(ctx).build() }
    var active by remember { mutableStateOf<Player>(exo) }
    val cast = remember { try { CastPlayer(CastContext.getSharedInstance(ctx)) } catch (e: Throwable) { null } }
    var epg by remember { mutableStateOf<List<Epg>>(emptyList()) }
    val mime = if (req.url.contains(".m3u8")) MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP4

    BackHandler { onClose() }

    DisposableEffect(req.url) {
        exo.setMediaItem(MediaItem.fromUri(req.url))
        if (!req.live) { val p = st.progressOf(pid, req.key); if (p > 5_000) exo.seekTo(p - 3_000) }
        exo.prepare(); exo.playWhenReady = true
        cast?.let { cp ->
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val pos = exo.currentPosition; exo.pause()
                    cp.setMediaItem(MediaItem.Builder().setUri(req.url).setMimeType(mime).build(), if (req.live) 0 else pos)
                    cp.prepare(); cp.play(); active = cp
                }
                override fun onCastSessionUnavailable() {
                    if (!req.live) exo.seekTo(cp.currentPosition)
                    exo.play(); active = exo
                }
            })
        }
        onDispose {
            if (!req.live) st.setProgress(pid, req.key, active.currentPosition)
            cast?.setSessionAvailabilityListener(null)
            cast?.release(); exo.release()
        }
    }

    // VOD ilerlemesini 10 sn'de bir kaydet
    LaunchedEffect(req.url) {
        while (!req.live) { delay(10_000); st.setProgress(pid, req.key, active.currentPosition) }
    }
    // Canlı yayında şimdi/sonra
    LaunchedEffect(req.epgStreamId) {
        val id = req.epgStreamId
        if (req.live && id != null && api != null) {
            while (true) {
                epg = try { withContext(Dispatchers.IO) { api.shortEpg(id) } } catch (e: Exception) { emptyList() }
                delay(120_000)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c -> PlayerView(c).apply { layoutParams = ViewGroup.LayoutParams(-1, -1); useController = true } },
            update = { it.player = active }
        )
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("← Geri") }
                Text(req.title, Modifier.weight(1f), maxLines = 1, color = Color.White)
                AndroidView(factory = { c ->
                    MediaRouteButton(c).also { b -> try { CastButtonFactory.setUpMediaRouteButton(c, b) } catch (e: Throwable) {} }
                }, modifier = Modifier.size(48.dp))
            }
            val now = System.currentTimeMillis() / 1000
            val cur = epg.firstOrNull { now in it.start until it.stop }
            val next = epg.firstOrNull { it.start > now }
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            if (cur != null) Text("Şimdi: ${cur.title}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (next != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sonra ${fmt.format(Date(next.start * 1000))}: ${next.title}", Modifier.weight(1f), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { scheduleReminder(ctx, next.title, req.channel, next.start * 1000) }) { Text("⏰ Hatırlat") }
            }
        }
    }
}
