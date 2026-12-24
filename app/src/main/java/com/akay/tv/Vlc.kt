package com.akay.tv

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/** "adres|User-Agent=X&Referer=Y" biçimini (Kodi tarzı) adres ve başlıklara ayırır. */
fun splitHeaders(raw: String): Pair<String, Map<String, String>> {
    val i = raw.indexOf('|')
    if (i < 0) return raw to emptyMap()
    val h = LinkedHashMap<String, String>()
    raw.substring(i + 1).split('&').forEach { p ->
        val k = p.substringBefore('=', "").trim(); val v = p.substringAfter('=', "").trim()
        if (k.isNotEmpty() && v.isNotEmpty()) h[k] = try { java.net.URLDecoder.decode(v, "UTF-8") } catch (e: Exception) { v }
    }
    return raw.substring(0, i) to h
}

private val vlcOnlyRx = Regex("\\.(avi|wmv|asf|flv|mpg|mpeg|divx|xvid|rm|rmvb|vob|m2ts|mts|ogm|f4v|m3u)(\\?|#|\\|)|^(rtmp|rtmps|rtp|udp|mms|mmsh|rist|srt)://", RegexOption.IGNORE_CASE)

/** Hangi motor açsın? Ayar: 0 otomatik, 1 her zaman VLC, 2 her zaman ExoPlayer. */
fun useVlcFirst(url: String, pf: Prefs): Boolean = when (pf.int("engine", 0)) {
    1 -> true
    2 -> false
    else -> vlcOnlyRx.containsMatchIn(url.lowercase().let { if (it.contains('|')) it else "$it|" })
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private val VScales = listOf("Sığdır" to MediaPlayer.ScaleType.SURFACE_BEST_FIT, "Doldur" to MediaPlayer.ScaleType.SURFACE_FILL, "Kırp" to MediaPlayer.ScaleType.SURFACE_FIT_SCREEN, "16:9" to MediaPlayer.ScaleType.SURFACE_16_9, "4:3" to MediaPlayer.ScaleType.SURFACE_4_3, "Orijinal" to MediaPlayer.ScaleType.SURFACE_ORIGINAL)

/** VLC motorlu oynatıcı: AVI, MKV, WMV, FLV, TS, RTMP, M3U gibi neredeyse her biçimi açar. */
@Composable
fun VlcPlayerScreen(req: PlayReq, st: AppState, pid: String, onExo: (() -> Unit)?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val pf = st.prefs
    val live = req.live
    val queue = remember(req) { req.queue.ifEmpty { listOf(QItem(req.title, req.url, req.key, req.epgStreamId)) } }
    var cur by remember { mutableStateOf(queue.firstOrNull { it.key == req.key } ?: queue[0]) }
    val idx = queue.indexOfFirst { it.key == cur.key }.coerceAtLeast(0)

    val vlc = remember {
        val ua = pf.str("ua").ifBlank { "VLC/3.0.18 LibVLC/3.0.18" }
        LibVLC(ctx, arrayListOf("--network-caching=${pf.int("bufferSec", 50).coerceIn(1, 60) * 60}", "--http-reconnect", "--rtsp-tcp", "--http-user-agent=$ua", "-vv"))
    }
    val mp = remember { MediaPlayer(vlc) }
    var layoutRef by remember { mutableStateOf<VLCVideoLayout?>(null) }

    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var err by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var scale by remember { mutableIntStateOf(0) }
    var rate by remember { mutableFloatStateOf(1f) }
    var menu by remember { mutableStateOf("") }
    var ended by remember { mutableIntStateOf(0) }

    fun load(q: QItem) {
        cur = q; err = null; buffering = true; pos = 0; dur = 0
        val (u, h) = splitHeaders(q.url)
        val m = Media(vlc, Uri.parse(u))
        m.setHWDecoderEnabled(true, false)
        h.forEach { (k, v) ->
            when (k.lowercase()) {
                "user-agent" -> m.addOption(":http-user-agent=$v")
                "referer", "referrer" -> m.addOption(":http-referrer=$v")
                else -> {}
            }
        }
        mp.media = m
        m.release()
        mp.play()
        if (!live) { val sp = st.progressOf(pid, q.key); if (sp > 5000 && pf.bool("resume", true)) mp.time = sp - 3000 }
    }

    DisposableEffect(Unit) {
        mp.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> { playing = true; buffering = false; err = null }
                MediaPlayer.Event.Paused -> playing = false
                MediaPlayer.Event.Stopped -> playing = false
                MediaPlayer.Event.Buffering -> buffering = e.buffering < 100f
                MediaPlayer.Event.TimeChanged -> pos = e.timeChanged
                MediaPlayer.Event.LengthChanged -> dur = e.lengthChanged
                MediaPlayer.Event.EncounteredError -> { err = "Yayın VLC motoruyla da açılamadı (adres geçersiz, süresi dolmuş veya sunucu reddediyor olabilir)"; buffering = false }
                MediaPlayer.Event.EndReached -> ended++
            }
        }
        onDispose {
            try { if (!live) st.setProgress(pid, cur.key, mp.time) } catch (_: Throwable) {}
            try { mp.setEventListener(null); mp.stop(); mp.detachViews(); mp.release(); vlc.release() } catch (_: Throwable) {}
        }
    }
    LaunchedEffect(layoutRef) { layoutRef?.let { mp.attachViews(it, null, true, false); load(cur) } }
    LaunchedEffect(ended) { if (ended > 0 && !live && pf.bool("autoNext", true)) queue.getOrNull(idx + 1)?.let { load(it) } }
    LaunchedEffect(scale) { mp.videoScale = VScales[scale].second }
    LaunchedEffect(controls, touch, playing) { if (controls && playing) { delay(pf.int("hideSec", 4) * 1000L); controls = false } }
    LaunchedEffect(playing, live) { while (!live) { delay(15000); if (playing) try { st.setProgress(pid, cur.key, mp.time) } catch (_: Throwable) {} } }
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { controls = !controls; touch++ }) {
        AndroidView(factory = { c -> VLCVideoLayout(c).also { layoutRef = it } }, modifier = Modifier.fillMaxSize())
        if (buffering && err == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(42.dp), color = Violet)

        if (controls || err != null) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xAA000000), Color(0x11000000), Color(0xAA000000))))) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonBtn("←") { onClose() }
                    Text(cur.title, Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    NeonBtn("▭ ${VScales[scale].first}") { touch++; scale = (scale + 1) % VScales.size }
                    NeonBtn("🎧") { touch++; menu = if (menu == "a") "" else "a" }
                    NeonBtn("💬") { touch++; menu = if (menu == "s") "" else "s" }
                    if (!live) NeonBtn("⏩ ${"%.2f".format(rate).trimEnd('0').trimEnd('.')}x") { touch++; rate = if (rate >= 2f) 0.75f else rate + 0.25f; mp.rate = rate }
                    onExo?.let { NeonBtn("ExoPlayer") { it() } }
                }
                if (menu == "a" || menu == "s") {
                    val tracks = (if (menu == "a") mp.audioTracks else mp.spuTracks)?.toList().orEmpty()
                    Column(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 64.dp, end = 12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xDD0E0F1A)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(12.dp)).padding(8.dp)) {
                        if (tracks.isEmpty()) Text("Parça bulunamadı", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                        tracks.take(12).forEach { t ->
                            Text(t.name ?: "Parça ${t.id}", Modifier.clickable { if (menu == "a") mp.audioTrack = t.id else mp.spuTrack = t.id; menu = "" }.padding(horizontal = 12.dp, vertical = 8.dp), color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (queue.size > 1) NeonBtn("⏮") { touch++; queue.getOrNull(idx - 1)?.let { load(it) } }
                    if (!live) NeonBtn("⏪ 10") { touch++; mp.time = (mp.time - 10000).coerceAtLeast(0) }
                    Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0x99262220)).border(1.dp, Color(0x55FFFFFF), CircleShape).clickable { touch++; if (mp.isPlaying) mp.pause() else mp.play() }, contentAlignment = Alignment.Center) {
                        Text(if (playing) "⏸" else "▶", fontSize = 28.sp, color = Color.White)
                    }
                    if (!live) NeonBtn("10 ⏩") { touch++; mp.time = mp.time + 10000 }
                    if (queue.size > 1) NeonBtn("⏭") { touch++; queue.getOrNull(idx + 1)?.let { load(it) } }
                }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (live || dur <= 0) Text("● CANLI", color = Color(0xFFFF4D4D), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    else {
                        var drag by remember { mutableStateOf<Float?>(null) }
                        Text(fmt(pos), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = drag ?: (pos.toFloat() / dur).coerceIn(0f, 1f),
                            onValueChange = { drag = it; touch++ },
                            onValueChangeFinished = { drag?.let { f -> mp.time = (f * dur).toLong() }; drag = null },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(fmt(dur), color = Color.White, fontSize = 12.sp)
                    }
                    Text("VLC motoru", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }

        err?.let { e ->
            Column(Modifier.align(Alignment.Center).padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xDD000000)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Yayın açılamadı", color = Color.White, fontWeight = FontWeight.Bold)
                Text(e, color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonBtn("↻ Tekrar dene") { load(cur) }
                    if (queue.size > 1) NeonBtn("⏭ Sıradaki") { (queue.getOrNull(idx + 1) ?: queue.getOrNull(idx - 1))?.let { load(it) } }
                    onExo?.let { NeonBtn("ExoPlayer ile dene") { it() } }
                    NeonBtn("↗ Harici") {
                        try { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(Uri.parse(splitHeaders(cur.url).first), "video/*"), "Aç").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (ex: Exception) { android.widget.Toast.makeText(ctx, "Harici oynatıcı bulunamadı", android.widget.Toast.LENGTH_LONG).show() }
                    }
                }
            }
        }
    }
}
