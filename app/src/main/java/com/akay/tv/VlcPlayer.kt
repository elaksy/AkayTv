package com.akay.tv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

private fun Context.act(): Activity? { var c = this; while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }; return null }
private fun tm(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = s % 3600 / 60; val ss = s % 60; return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%02d:%02d".format(m, ss) }

/**
 * VLC motoru (libVLC): AVI, MKV, TS, MP4, M3U8, RTSP… neredeyse her biçimi çözer.
 * ExoPlayer açamadığında otomatik devreye girer; Ayarlar › Oynatıcı › "Oynatıcı motoru"ndan sabitlenebilir.
 */
@Composable
fun VlcPlayerScreen(req: PlayReq, st: AppState, pid: String, onExo: (QItem) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val act = remember { ctx.act() }
    val pf = st.prefs
    val live = req.live
    val queue = remember(req) { req.queue.ifEmpty { listOf(QItem(req.title, req.url, req.key, req.epgStreamId)) } }
    var cur by remember { mutableStateOf(queue.firstOrNull { it.key == req.key } ?: queue[0]) }
    val idx = queue.indexOfFirst { it.key == cur.key }.coerceAtLeast(0)

    val ua = remember { pf.str("ua").ifBlank { "VLC/3.0.18 LibVLC/3.0.18" } }
    val lib = remember { LibVLC(ctx, arrayListOf("--network-caching=2000", "--http-reconnect", "--no-drop-late-frames", "--no-skip-frames", "--avcodec-hw=any")) }
    val mp = remember { MediaPlayer(lib) }

    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var len by remember { mutableLongStateOf(0L) }
    var err by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var menu by remember { mutableIntStateOf(-1) }
    var aspect by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    var ended by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }

    fun load(q: QItem) {
        if (!live && started) st.setProgress(pid, cur.key, mp.time)
        cur = q; err = null; buffering = true; started = false; pos = 0; len = 0
        val m = Media(lib, Uri.parse(q.url))
        m.setHWDecoderEnabled(true, false)
        m.addOption(":http-user-agent=$ua")
        m.addOption(":http-reconnect=true")
        m.addOption(":network-caching=2000")
        mp.media = m
        m.release()
        mp.play()
        if (!live && pf.bool("resume", true)) { val sp = st.progressOf(pid, q.key); if (sp > 5000) mp.time = sp - 3000 }
    }

    DisposableEffect(Unit) {
        act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        mp.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> { playing = true; buffering = false; started = true; err = null }
                MediaPlayer.Event.Paused -> playing = false
                MediaPlayer.Event.Stopped -> playing = false
                MediaPlayer.Event.Buffering -> buffering = e.buffering < 100f
                MediaPlayer.Event.TimeChanged -> pos = e.timeChanged
                MediaPlayer.Event.LengthChanged -> len = e.lengthChanged
                MediaPlayer.Event.EndReached -> ended++
                MediaPlayer.Event.EncounteredError -> { err = "VLC bu yayını açamadı (bağlantı, bağlantı süresi veya biçim sorunu)"; buffering = false }
            }
        }
        load(cur)
        onDispose {
            try { if (!live && started) st.setProgress(pid, cur.key, mp.time) } catch (_: Throwable) { }
            try { mp.setEventListener(null); mp.stop(); mp.detachViews(); mp.release(); lib.release() } catch (_: Throwable) { }
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    LaunchedEffect(ended) { if (ended > 0 && !live && pf.bool("autoNext", true)) queue.getOrNull(idx + 1)?.let { load(it) } }
    LaunchedEffect(controls, touch, playing, menu) { if (controls && playing && menu < 0) { delay(pf.int("hideSec", 4) * 1000L); controls = false } }
    LaunchedEffect(aspect) {
        when (aspect) {
            0 -> { mp.setAspectRatio(null); mp.videoScale = MediaPlayer.ScaleType.SURFACE_BEST_FIT }
            1 -> { mp.setAspectRatio(null); mp.videoScale = MediaPlayer.ScaleType.SURFACE_FILL }
            2 -> { mp.setAspectRatio(null); mp.videoScale = MediaPlayer.ScaleType.SURFACE_FIT_SCREEN }
            3 -> { mp.videoScale = MediaPlayer.ScaleType.SURFACE_BEST_FIT; mp.setAspectRatio("16:9") }
            else -> { mp.videoScale = MediaPlayer.ScaleType.SURFACE_BEST_FIT; mp.setAspectRatio("4:3") }
        }
    }
    val aspectNames = listOf("Sığdır", "Doldur", "Yakınlaştır", "16:9", "4:3")
    BackHandler { if (menu >= 0) menu = -1 else onClose() }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onTap = { controls = !controls; touch++ }) }) {
        AndroidView(factory = { c -> VLCVideoLayout(c).also { mp.attachViews(it, null, true, false) } }, modifier = Modifier.fillMaxSize())
        if (buffering && err == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(42.dp), color = Violet)

        if (err != null) Column(Modifier.align(Alignment.Center).padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xDD000000)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Yayın açılamadı", color = Color.White, fontWeight = FontWeight.Bold)
            Text(err ?: "", color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(cur.url.take(90), color = Color.Gray, fontSize = 10.sp, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonBtn("↻ Tekrar dene") { load(cur) }
                NeonBtn("▶ ExoPlayer") { onExo(cur) }
                if (live && queue.size > 1) NeonBtn("⏭ Başka kanal") { (queue.getOrNull(idx + 1) ?: queue.getOrNull(idx - 1))?.let { load(it) } }
            }
        }

        if (controls && menu >= -1) {
            Box(Modifier.fillMaxSize().background(Color(0x55000000))) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
                    Text(cur.title, Modifier.weight(1f).padding(end = 10.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Column(horizontalAlignment = Alignment.End) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NeonBtn("🖼 Görüntü", menu == 0) { touch++; menu = if (menu == 0) -1 else 0 }
                            NeonBtn("🎧 Ses", menu == 1) { touch++; menu = if (menu == 1) -1 else 1 }
                            NeonBtn("💬 Altyazı", menu == 2) { touch++; menu = if (menu == 2) -1 else 2 }
                            NeonBtn("↩ Çıkış") { onClose() }
                        }
                        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (menu) {
                                0 -> {
                                    NeonBtn("▭ ${aspectNames[aspect]}") { aspect = (aspect + 1) % aspectNames.size }
                                    if (!live) NeonBtn("⏩ ${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x") { speed = when { speed >= 2f -> 0.5f; else -> speed + 0.25f }; mp.rate = speed }
                                    NeonBtn("↗ ExoPlayer ile dene") { onExo(cur) }
                                }
                                1 -> (mp.audioTracks ?: emptyArray()).forEach { t -> NeonBtn(t.name ?: "Parça ${t.id}", mp.audioTrack == t.id) { mp.audioTrack = t.id; touch++ } }
                                2 -> {
                                    NeonBtn("Kapalı", mp.spuTrack == -1) { mp.spuTrack = -1; touch++ }
                                    (mp.spuTracks ?: emptyArray()).filter { it.id >= 0 }.forEach { t -> NeonBtn(t.name ?: "Altyazı ${t.id}", mp.spuTrack == t.id) { mp.spuTrack = t.id; touch++ } }
                                }
                            }
                        }
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp)) {
                    if (live && queue.size > 1) {
                        val ls = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 1).coerceAtLeast(0))
                        LaunchedEffect(ls.isScrollInProgress) { if (ls.isScrollInProgress) touch++ }
                        LazyRow(state = ls, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            itemsIndexed(queue, key = { _, q -> q.key }) { _, q ->
                                val sel = q.key == cur.key
                                Text(q.title, Modifier.width(130.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) Color(0x55FFFFFF) else Color(0x33FFFFFF)).border(if (sel) 2.dp else 1.dp, if (sel) AkaiGradient else androidx.compose.ui.graphics.SolidColor(Color(0x44FFFFFF)), RoundedCornerShape(12.dp)).tvFocus(12.dp).clickable { touch++; load(q) }.padding(10.dp), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (live) Spacer(Modifier.weight(1f)) else {
                            var drag by remember { mutableStateOf<Float?>(null) }
                            Text(tm(pos), color = Color.White, fontSize = 13.sp)
                            Slider(
                                value = drag ?: (if (len > 0) (pos.toFloat() / len).coerceIn(0f, 1f) else 0f),
                                onValueChange = { drag = it; touch++ },
                                onValueChangeFinished = { drag?.let { f -> mp.time = (f * len).toLong() }; drag = null },
                                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                            )
                            Text(tm(len), color = Color.White, fontSize = 13.sp)
                        }
                        if (queue.size > 1) NeonBtn("⏮") { queue.getOrNull(idx - 1)?.let { load(it) } }
                        if (!live) NeonBtn("⏪") { mp.time = (mp.time - pf.int("seekSec", 10) * 1000L).coerceAtLeast(0); touch++ }
                        NeonBtn(if (playing) "⏸ Duraklat" else "▶ Oynat") { if (mp.isPlaying) mp.pause() else mp.play(); touch++ }
                        if (!live) NeonBtn("⏩") { mp.time = mp.time + pf.int("seekSec", 10) * 1000L; touch++ }
                        if (queue.size > 1) NeonBtn("⏭") { queue.getOrNull(idx + 1)?.let { load(it) } }
                    }
                }
            }
        }
    }
}
