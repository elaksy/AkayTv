@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.akay.tv

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.media3.datasource.HttpDataSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sıradaki kanal / bölüm listesindeki bir öğe. */
data class QItem(val title: String, val url: String, val key: String, val epgId: String? = null, val image: String = "", val cat: String = "")

data class PlayReq(
    val title: String, val url: String, val key: String, val live: Boolean,
    val epgStreamId: String? = null, val channel: String = "", val queue: List<QItem> = emptyList(),
    val cats: List<Pair<String, String>> = emptyList()
)

/** Picture-in-picture durumu (MainActivity ile paylaşılır). */
object PipState {
    var inPip by mutableStateOf(false)
    var active = false
    var auto = false
}

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private fun trackLabel(f: Format, i: Int): String =
    listOfNotNull(
        f.label?.takeIf { it.isNotBlank() },
        f.language?.takeIf { it != "und" }?.let { Locale(it).displayLanguage },
        f.channelCount.takeIf { it > 0 }?.let { "${it}ch" }
    ).joinToString(" • ").ifBlank { "Parça ${i + 1}" }

val CtlStyleNames = listOf("Hap", "Neon yuvarlak", "Cam çubuk", "Kare karo", "Minimal", "Bölmeli şerit")

/** Bölmeli şerit: geniş, simge üstte yazı altta; aralarında renkli "/" ayraçları. */
@Composable
fun CtlSeg(label: String, onClick: () -> Unit) {
    val icon = label.substringBefore(' ')
    val text = label.substringAfter(' ', "")
    Column(
        Modifier.width(84.dp).clip(RoundedCornerShape(14.dp)).tvFocus(14.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 22.sp)
        Text(text, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Oynatıcı alt düğmeleri için 5 stil (Ayarlar › Görünüm › Oynatıcı düğmeleri). */
@Composable
fun CtlChip(style: Int, label: String, onClick: () -> Unit) {
    val icon = label.substringBefore(' ')
    val text = label.substringAfter(' ', "")
    when (style) {
        1 -> Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0x33000000)).border(1.5.dp, AkaiGradient, CircleShape).tvFocus(23.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Text(icon, fontSize = 18.sp, color = Color.White)
        }
        2 -> Text(label, Modifier.tvFocus(10.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), color = Color.White, fontSize = 12.sp)
        3 -> Column(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(Violet.copy(alpha = 0.35f), Color(0x33000000))))
                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(12.dp)).tvFocus(12.dp).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { Text(icon, fontSize = 18.sp); if (text.isNotEmpty()) Text(text, fontSize = 10.sp, color = Color.White) }
        4 -> Text(label, Modifier.tvFocus(6.dp).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp), color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        5 -> CtlSeg(label, onClick)
        else -> Text(label, Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x33FFFFFF)).tvFocus(20.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp), color = Color.White, fontSize = 12.sp)
    }
}

private fun errText(e: PlaybackException): String {
    val http = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
    return when {
        http != null -> "Sunucu hata döndürdü (HTTP $http)"
        e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Bağlantı kurulamadı / zaman aşımı"
        e.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Yayın bulunamadı"
        e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED || e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "Biçim desteklenmiyor"
        e.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED || e.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED -> "Çözücü hatası (Ayarlar › Oynatıcı › Decoder yedekleme)"
        else -> e.errorCodeName
    }
}

/**
 * Bir adresin sunucudaki gerçek karşılığı. ExoPlayer'ın varsayılan kaynak seçimi yalnızca dosya uzantısına bakar;
 * oysa bazı sağlayıcılar HLS master listesini `/vs/tt2321555/` gibi uzantısız bir adresten,
 * bazıları da `application/x-mpegURL` başlığıyla döndürür. Bu ön kontrol içeriği okuyup doğru kaynak türünü seçer.
 */
private data class StreamInfo(
    val ok: Boolean,
    val url: String,
    val ua: String,
    val code: Int = 0,
    val contentType: String = "",
    val kind: String = "",
    val mime: String? = null,
    val error: String = ""
) {
    val isHtml: Boolean get() = kind.startsWith("web sayfası")
    val summary: String
        get() = if (error.isNotEmpty()) "Sunucuya ulaşılamadı: $error"
        else buildString {
            append("Sunucu yanıtı: HTTP ").append(code)
            if (kind.isNotBlank()) append(" · ").append(kind)
            when {
                code == 401 || code == 403 -> append(" · erişim reddedildi")
                code == 404 || code == 410 -> append(" · adres yok / süresi dolmuş")
                code == 416 -> append(" · istek reddedildi")
                code !in 200..299 -> append(" · beklenmeyen yanıt")
            }
        }
}

/** HTTP yanıtının Content-Type başlığına ve ilk baytlarına bakarak gerçek medya türünü ve Media3 MIME'ını bulur. */
private fun describeStream(headRaw: String, contentType: String, finalUrl: String): Pair<String, String?> {
    val head = headRaw.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
    val path = finalUrl.substringBefore('#').substringBefore('?').lowercase()
    // Önce gövdenin kendisine bak. Bu sağlayıcı MPEG-TS parçalarını `image/jpeg` ya da `application/x-mpegURL` gibi
    // yanlış başlıklarla gönderebiliyor; bu yüzden uzantı ve Content-Type yalnızca yedek ipuçlarıdır.
    val hlsBody = head.startsWith("#EXTM3U")
    val dashBody = head.startsWith("<?xml", true) && head.contains("<MPD", true)
    val htmlBody = head.startsWith("<!DOC", true) || head.startsWith("<html", true)
    val mp4Body = head.contains("ftyp")
    val tsBody = headRaw.startsWith("G") && headRaw.contains('\u0000')
    val byPath: Pair<String, String?>? = when {
        path.endsWith(".mp4") || path.endsWith(".m4v") -> "MP4 videosu" to MimeTypes.VIDEO_MP4
        path.endsWith(".webm") -> "WebM videosu" to "video/webm"
        path.endsWith(".mkv") -> "Matroska videosu" to "video/x-matroska"
        path.endsWith(".ts") -> "MPEG-TS akışı" to MimeTypes.VIDEO_MP2T
        path.endsWith(".mp3") -> "MP3 sesi" to "audio/mpeg"
        path.endsWith(".aac") -> "AAC sesi" to "audio/aac"
        else -> null
    }
    return when {
        hlsBody -> "HLS/M3U listesi" to MimeTypes.APPLICATION_M3U8
        dashBody -> "DASH listesi" to "application/dash+xml"
        htmlBody -> "web sayfası (video değil)" to null
        tsBody -> "MPEG-TS akışı" to MimeTypes.VIDEO_MP2T
        mp4Body -> "MP4 videosu" to MimeTypes.VIDEO_MP4
        contentType.startsWith("video/") || contentType.startsWith("audio/") -> contentType to contentType
        contentType.contains("mpegurl") || path.endsWith(".m3u8") -> "HLS/M3U listesi" to MimeTypes.APPLICATION_M3U8
        contentType.contains("dash+xml") || path.endsWith(".mpd") -> "DASH listesi" to "application/dash+xml"
        contentType == "text/html" -> "web sayfası (video değil)" to null
        byPath != null -> byPath
        else -> contentType.ifBlank { "bilinmiyor" } to null
    }
}

/** GET isteğiyle yalnızca yanıt başlıklarını ve ilk 256 baytı okur; gövdenin tamamını indirmez. */
private fun inspectStream(raw: String, ua: String, range: Boolean = true): StreamInfo {
    var usedUa = ua
    return try {
        val (url, hdrs) = splitHeaders(raw)
        hdrs.entries.firstOrNull { it.key.equals("user-agent", true) && it.value.isNotBlank() }?.let { usedUa = it.value }
        val rb = okhttp3.Request.Builder().url(url).header("User-Agent", usedUa)
        hdrs.forEach { (k, v) -> if (!k.equals("user-agent", true)) rb.header(k, v) }
        if (range && hdrs.keys.none { it.equals("range", true) }) rb.header("Range", "bytes=0-2047")
        Http.client.newCall(rb.build()).execute().use { r ->
            val finalUrl = r.request.url.toString()
            val ct = r.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
            val head = r.body?.source()?.let { src -> try { src.request(256); src.buffer.snapshot().utf8().take(256) } catch (e: Exception) { "" } }.orEmpty()
            if (r.code in 200..299) {
                val (kind, mime) = describeStream(head, ct, finalUrl)
                StreamInfo(ok = true, url = finalUrl, ua = usedUa, code = r.code, contentType = ct, kind = kind, mime = mime)
            } else {
                val kind = when {
                    head.startsWith("<!DOC", true) || head.contains("<html", true) -> "web sayfası (video değil)"
                    else -> ct.ifBlank { "bilinmiyor" }
                }
                StreamInfo(ok = false, url = finalUrl, ua = usedUa, code = r.code, contentType = ct, kind = kind)
            }
        }
    } catch (e: Exception) {
        StreamInfo(ok = false, url = raw, ua = usedUa, error = "${e.javaClass.simpleName}${e.message?.trim()?.takeIf { it.isNotEmpty() }?.let { " – ${it.take(80)}" } ?: ""}")
    }
}

/**
 * Kaynağı aday istek kimlikleriyle sırayla yoklar. Sunucu VLC/okhttp kimliğini 403 ile reddedip tarayıcı kimliğini
 * kabul ediyorsa ilk başarılı yanıtı döndürür. Listeye yazılmış açık bir User-Agent varsa yalnızca o kullanılır.
 */
private fun negotiateStream(raw: String, candidates: List<String>): StreamInfo {
    val explicitUa = splitHeaders(raw).second.entries.firstOrNull { it.key.equals("user-agent", true) }?.value?.takeIf { it.isNotBlank() }
    val list = if (explicitUa != null) listOf(explicitUa) else candidates.filter { it.isNotBlank() }.distinct()
    var last: StreamInfo? = null
    for (ua in list) {
        var info = inspectStream(raw, ua)
        if (info.code == 416 || info.code == 400) info = inspectStream(raw, ua, range = false)
        last = info
        if (info.ok && !info.isHtml) return info
        // Yalnızca istek kimliğine göre değişebilecek yanıtlarda sıradaki adayı dene; 404 veya ağ hatasında boşuna uzatma.
        val identityMatters = info.isHtml || info.code in listOf(400, 401, 403, 406, 415, 429, 451, 503)
        if (!identityMatters) return info
    }
    return last ?: StreamInfo(ok = false, url = raw, ua = "", error = "adres boş")
}

private class Opt(val label: String, val sel: Boolean, val act: () -> Unit)

private val AspectNames = listOf("Sığdır", "Doldur", "Yakınlaştır", "16:9", "4:3")

@Composable
fun PlayerScreen(req: PlayReq, st: AppState, pid: String, api: XtreamApi?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val act = remember { ctx.findActivity() }
    val view = LocalView.current
    val pf = st.prefs
    val live = req.live
    val allQ = remember(req) { req.queue.ifEmpty { listOf(QItem(req.title, req.url, req.key, req.epgStreamId)) } }
    var cur by remember { mutableStateOf(allQ.firstOrNull { it.key == req.key } ?: allQ[0]) }
    // Oynatıcı içi kategori şeridi: seçili kategori ve arama, kanal listesini (ve CH+/CH−) süzer
    var catSel by remember { mutableStateOf(if (req.cats.isNotEmpty()) cur.cat.ifEmpty { "all" } else "all") }
    var qry by remember { mutableStateOf("") }
    val queue = remember(allQ, catSel, qry) {
        allQ.filter { (catSel == "all" || it.cat == catSel) && (qry.isBlank() || it.title.contains(qry, true)) }.ifEmpty { allQ }
    }

    // Cloudflare gibi korumalar eski VLC/okhttp kimliklerini 403 ile reddedip tarayıcı kimliğini kabul edebilir.
    // Varsayılan olarak önce tarayıcı kimliği denenir; Ayarlar'da özel bir kimlik yazılmışsa o yine ilk sırada kalır.
    val uaList = remember {
        val legacyVlc = "VLC/3.0.18 LibVLC/3.0.18"
        val custom = pf.str("ua").trim()
        buildList {
            if (custom.isNotEmpty() && custom != legacyVlc) add(custom)
            add("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
            add("Dalvik/2.1.0 (Linux; U; Android 13; Pixel 7 Build/TQ3A.230901.001)")
            add("Lavf/60.16.100")
            add(legacyVlc)
            add("okhttp/4.12.0")
        }.distinct()
    }
    var attempt by remember { mutableIntStateOf(0) }   // 0 = ön kontrolün seçtiği kimlik · 1+ = yedek kimlik sırası
    var activeUa by remember { mutableStateOf("") }
    var fmtTick by remember { mutableIntStateOf(0) }
    var resolveGeneration by remember { mutableIntStateOf(0) }
    val resolveScope = rememberCoroutineScope()
    val httpF = remember {
        val to = pf.int("connTimeout", 15) * 1000
        DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(to).setReadTimeoutMs(to).setUserAgent(uaList[0])
    }
    val exo = remember {
        val http = httpF
        val maxMs = pf.int("bufferSec", 50) * 1000
        val lc = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minOf(15000, maxMs), maxMs, minOf(2500, maxMs), minOf(5000, maxMs)).build()
        val rf = DefaultRenderersFactory(ctx).setEnableDecoderFallback(pf.bool("fallback", true)).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        ExoPlayer.Builder(ctx, rf).setMediaSourceFactory(DefaultMediaSourceFactory(http)).setLoadControl(lc)
            .experimentalSetDynamicSchedulingEnabled(pf.bool("dynSched", false)).build().apply {
            setHandleAudioBecomingNoisy(true)
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguage(pf.str("audioLang", "tr").ifBlank { null })
                .setPreferredTextLanguage(pf.str("subLang", "tr").ifBlank { null })
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !pf.bool("subOn", false))
                .build()
        }
    }
    val cast = remember { try { CastPlayer(CastContext.getSharedInstance(ctx)) } catch (e: Throwable) { null } }
    var active by remember { mutableStateOf<Player>(exo) }

    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var radioScene by remember { mutableIntStateOf(pf.int("radioScene", 0).coerceIn(0, RadioSceneNames.lastIndex)) }
    var ambient by remember { mutableIntStateOf(pf.int("ambient", 1).coerceIn(0, 3)) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var err by remember { mutableStateOf<String?>(null) }
    var errTick by remember { mutableIntStateOf(0) }
    var probeInfo by remember { mutableStateOf("") }
    var streamInfo by remember { mutableStateOf<StreamInfo?>(null) }
    var behind by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var ended by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var fs by remember { mutableStateOf(pf.bool("autoFs", false)) }
    var resetTick by remember { mutableIntStateOf(0) }
    var aspect by remember { mutableIntStateOf(pf.int("aspect", 0)) }
    var speed by remember { mutableFloatStateOf(pf.int("speed", 100) / 100f) }
    var sleepMin by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf(false) }
    var numBuf by remember { mutableStateOf("") }
    val rootFr = remember { FocusRequester() }
    val playFr = remember { FocusRequester() }
    val panelFr = remember { FocusRequester() }
    val topFr = remember { FocusRequester() }
    var hud by remember { mutableStateOf("") }
    var extSub by remember { mutableStateOf<Uri?>(null) }
    var subShift by remember { mutableStateOf(0L) }       // dosyadan yüklenen altyazının gecikmesi (ms)
    var boostMb by remember { mutableStateOf(0) }          // ses artırma (milibel)
    var enhancer by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }
    fun applyBoost() {
        try {
            enhancer?.release(); enhancer = null
            if (boostMb > 0) enhancer = android.media.audiofx.LoudnessEnhancer(exo.audioSessionId).apply { setTargetGain(boostMb); enabled = true }
        } catch (e: Exception) { Toast.makeText(ctx, "Bu cihazda ses artırma desteklenmiyor", Toast.LENGTH_SHORT).show() }
    }
    var epg by remember { mutableStateOf<List<Epg>>(emptyList()) }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val full = fs || landscape
    val inPip = PipState.inPip
    val seekSec = pf.int("seekSec", 10)
    val idx = queue.indexOfFirst { it.key == cur.key }.coerceAtLeast(0)

    fun mi(q: QItem, forCast: Boolean): MediaItem {
        val (originalUrl, hdrs) = splitHeaders(q.url)
        val plan = streamInfo?.takeIf { it.ok && q.key == cur.key }
        // Ön kontrol başarılıysa yönlendirmelerden sonraki son adres kullanılır; Cast alıcısı ham adresi alır.
        val cleanUrl = if (forCast) originalUrl else plan?.url ?: originalUrl
        if (!forCast) {
            httpF.setDefaultRequestProperties(hdrs.filterKeys { !it.equals("user-agent", true) })
            hdrs.entries.firstOrNull { it.key.equals("user-agent", true) }?.value?.takeIf { it.isNotBlank() }?.let { httpF.setUserAgent(it) }
                ?: httpF.setUserAgent(activeUa.ifBlank { plan?.ua?.takeIf { it.isNotBlank() } ?: uaList[0] })
        }
        val b = MediaItem.Builder().setUri(cleanUrl)
        val sub = extSub?.let { shiftedSubtitle(ctx, it, subShift) }
        if (!forCast && sub != null && q.key == cur.key) {
            val nm = (sub.lastPathSegment ?: "").substringBefore('?').lowercase()
            val mt = when {
                nm.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                nm.endsWith(".ass") || nm.endsWith(".ssa") -> MimeTypes.TEXT_SSA
                nm.endsWith(".ttml") || nm.endsWith(".xml") || nm.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            b.setSubtitleConfigurations(listOf(
                MediaItem.SubtitleConfiguration.Builder(sub).setMimeType(mt).setLanguage("tr")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
        }
        if (forCast) {
            val path = cleanUrl.substringBefore('?').lowercase()
            when {
                path.endsWith(".m3u8") -> b.setMimeType(MimeTypes.APPLICATION_M3U8)
                path.endsWith(".mpd") -> b.setMimeType("application/dash+xml")
                else -> b.setMimeType(MimeTypes.VIDEO_MP4)
            }
        }
        // Uzantısı olmayan HLS/DASH adreslerinde türü ExoPlayer'ın tahminine bırakma; sunucudan okuduğumuz türü açıkça ver.
        else plan?.mime?.let { b.setMimeType(it) }
        return b.build()
    }
    fun loadItem(q: QItem) {
        if (!live) st.setProgress(pid, cur.key, active.currentPosition)
        Diag.log("oynatıcı", "kaynak açılıyor ${Diag.safe(q.url)}")
        cur = q; err = null; probeInfo = ""; streamInfo = null; retry = 0; attempt = 0; activeUa = ""
        val generation = ++resolveGeneration
        resolveScope.launch {
            if (generation != resolveGeneration) return@launch
            var start = 0L
            if (!live && pf.bool("resume", true)) { val sp = st.progressOf(pid, q.key); if (sp > 5000) start = sp - 3000 }
            val p = active
            // Önce küçük bir ön istekle kaynağın ne döndürdüğünü öğren: doğrudan video mu, uzantısız HLS master listesi mi,
            // yoksa yanlış istek kimliğine verilmiş bir 403 mü? Yanıt başlığı ve ilk baytlar gerçek türü belirler.
            val info = withContext(Dispatchers.IO) { negotiateStream(q.url, uaList) }
            if (generation != resolveGeneration) return@launch
            streamInfo = info
            probeInfo = info.summary
            activeUa = if (info.ok) info.ua else uaList[0]
            Diag.log("oynatıcı", "ön kontrol · ${info.summary} · tür=${info.mime ?: "-"} · ${if (info.ua == uaList[0]) "varsayılan kimlik" else "alternatif kimlik"}")
            val item = mi(q, p === cast)
            if (start > 0) p.setMediaItem(item, start) else p.setMediaItem(item)
            p.prepare(); p.play()
        }
    }
    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            extSub = uri
            val at = exo.currentPosition
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
            exo.setMediaItem(mi(cur, false), at); exo.prepare(); exo.play()
            hud = "💬 Altyazı yüklendi"
        }
    }
    fun seekBy(ms: Long) {
        if (live) return
        active.seekTo((active.currentPosition + ms).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE))
    }
    fun enterFull() { fs = true; act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
    fun exitFull() { fs = false; act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; resetTick++ }
    fun rotate() { if (landscape) exitFull() else enterFull() }
    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26) try {
            act?.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        } catch (e: Throwable) { }
    }
    fun external() {
        try {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(cur.url), "video/*").putExtra("title", cur.title)
            ctx.startActivity(Intent.createChooser(i, "Oynatıcı seç"))
        } catch (e: Exception) { Toast.makeText(ctx, "Harici oynatıcı bulunamadı", Toast.LENGTH_SHORT).show() }
    }
    fun setText(enabled: Boolean) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled).build()
    }

    val listener = remember {
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) { err = null; retry = 0 }
                if (state == Player.STATE_ENDED) ended++
            }
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onPlayerError(error: PlaybackException) {
                Diag.log("oynatıcı", "hata ${error.errorCodeName} · deneme $attempt · ${Diag.safe(cur.url)} · ${error.cause?.javaClass?.simpleName ?: "-"}: ${error.cause?.message ?: error.message}")
                val decoder = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
                if (error.errorCode != PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && !decoder && attempt < uaList.lastIndex && active !== cast) {
                    // Kaynak türü ön kontrolden gelir; burada yalnızca sıradaki yedek istek kimliği denenir.
                    attempt++
                    activeUa = uaList[attempt.coerceIn(0, uaList.lastIndex)]
                    fmtTick++; return
                }
                err = errText(error); behind = error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW; errTick++ }
        }
    }
    DisposableEffect(active) {
        active.addListener(listener); playing = active.isPlaying
        onDispose { active.removeListener(listener) }
    }

    DisposableEffect(Unit) {
        cast?.let { cp ->
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val p = exo.currentPosition; exo.pause()
                    cp.setMediaItem(mi(cur, true), if (live) 0 else p)
                    cp.prepare(); cp.play(); active = cp
                }
                override fun onCastSessionUnavailable() {
                    if (!live) exo.seekTo(cp.currentPosition)
                    exo.play(); active = exo
                }
            })
        }
        view.keepScreenOn = pf.bool("keepOn", true)
        PipState.active = true; PipState.auto = pf.bool("pip", true)
        onDispose {
            if (!live) st.setProgress(pid, cur.key, active.currentPosition)
            cast?.setSessionAvailabilityListener(null)
            try { enhancer?.release() } catch (e: Exception) { }
            cast?.release(); exo.release()
            view.keepScreenOn = false
            PipState.active = false; PipState.inPip = false
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            act?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = -1f; w.attributes = lp }
        }
    }

    // Tam ekran: sistem çubuklarını gizle
    DisposableEffect(full) {
        val w = act?.window
        if (w != null) {
            val c = WindowCompat.getInsetsController(w, view)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (full) c.hide(WindowInsetsCompat.Type.systemBars()) else c.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { w?.let { WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars()) } }
    }

    LaunchedEffect(Unit) {
        if (pf.bool("external", false)) { external(); onClose(); return@LaunchedEffect }
        if (pf.bool("autoFs", false)) act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (pf.bool("subOnMute", false) && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) setText(true)
        loadItem(cur)
    }
    LaunchedEffect(resetTick) { if (resetTick > 0) { delay(1200); act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
    LaunchedEffect(active) {
        while (true) { pos = active.currentPosition; dur = active.duration.coerceAtLeast(0L); delay(500) }
    }
    LaunchedEffect(cur.key) { while (!live) { delay(10_000); st.setProgress(pid, cur.key, active.currentPosition) } }
    LaunchedEffect(controls, touch, playing, dialog, panel) {
        if (controls && playing && dialog.isEmpty() && !panel) { delay(pf.int("hideSec", 4) * 1000L); controls = false }
    }
    LaunchedEffect(sleepMin) { if (sleepMin > 0) { delay(sleepMin * 60_000L); onClose() } }
    LaunchedEffect(hud) { if (hud.isNotEmpty()) { delay(900); hud = "" } }
    LaunchedEffect(controls, locked, panel, dialog) {
        delay(60)
        try {
            if (panel) panelFr.requestFocus()
            else if (dialog.isEmpty()) { if (controls && !locked && !PipState.inPip) playFr.requestFocus() else rootFr.requestFocus() }
        } catch (e: Throwable) { }
    }
    LaunchedEffect(numBuf) {
        if (numBuf.isNotEmpty()) {
            hud = "Kanal: $numBuf"
            delay(1400)
            val n = numBuf.toIntOrNull(); numBuf = ""
            if (n != null && n >= 1) queue.getOrNull(n - 1)?.let { loadItem(it) }
        }
    }
    LaunchedEffect(speed) { if (!live) exo.setPlaybackSpeed(speed) }
    LaunchedEffect(fmtTick) {
        if (fmtTick > 0) { val p = active; p.setMediaItem(mi(cur, p === cast)); p.prepare(); p.play() }
    }
    LaunchedEffect(errTick) {
        if (errTick > 0 && pf.bool("autoRetry", true) && retry < 5) {
            retry++
            delay(pf.int("retrySec", 2) * 1000L)
            if (behind) active.seekToDefaultPosition()
            active.prepare(); active.play()
        }
    }
    LaunchedEffect(ended) {
        if (ended > 0 && !live && pf.bool("autoNext", true)) queue.getOrNull(idx + 1)?.let { loadItem(it) }
    }
    LaunchedEffect(cur.epgId) {
        val id = cur.epgId
        epg = emptyList()
        if (live && id != null && api != null) {
            while (true) {
                epg = try { withContext(Dispatchers.IO) { api.shortEpg(id) } } catch (e: Exception) { emptyList() }
                delay(120_000)
            }
        }
    }

    BackHandler {
        when {
            dialog.isNotEmpty() -> dialog = ""
            panel -> panel = false
            err != null -> onClose()
            locked -> { if (isTvMode(pf, ctx)) { locked = false; controls = true } } // TV'de Geri tuşu kilidi açar, kumanda takılı kalmaz
            controls && full -> controls = false
            else -> onClose()
        }
    }

    // ---------- Kumanda tuşları ----------
    fun togglePlay() { if (active.isPlaying) active.pause() else active.play() }
    fun onKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        when (e.key) {
            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { togglePlay(); touch++; return true }
            Key.MediaFastForward -> { seekBy(seekSec * 3000L); hud = "⏩ +${seekSec * 3} sn"; return true }
            Key.MediaRewind -> { seekBy(-seekSec * 3000L); hud = "⏪ -${seekSec * 3} sn"; return true }
            Key.MediaNext, Key.ChannelUp -> { queue.getOrNull(idx + 1)?.let { loadItem(it) }; return true }
            Key.MediaPrevious, Key.ChannelDown -> { queue.getOrNull(idx - 1)?.let { loadItem(it) }; return true }
            Key.Menu -> { panel = !panel; return true }
            else -> {}
        }
        if (dialog.isNotEmpty() || panel || locked) return false
        val code = e.nativeKeyEvent.keyCode
        if (live && code in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 && queue.size > 1) {
            numBuf = (numBuf + (code - android.view.KeyEvent.KEYCODE_0)).takeLast(4); return true
        }
        if (controls) { touch++; return false }
        // kontroller gizliyken tuşlar doğrudan oynatıcıyı yönetir
        when (e.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { controls = true; return true }
            Key.DirectionLeft -> { if (live) { if (queue.size > 1) panel = true else controls = true } else { seekBy(-seekSec * 1000L); hud = "⏪ -$seekSec sn" }; return true }
            Key.DirectionRight -> { if (live) controls = true else { seekBy(seekSec * 1000L); hud = "⏩ +$seekSec sn" }; return true }
            Key.DirectionUp -> { if (live) queue.getOrNull(idx - 1)?.let { loadItem(it) } else controls = true; return true }
            Key.DirectionDown -> { if (live) queue.getOrNull(idx + 1)?.let { loadItem(it) } else controls = true; return true }
            else -> return false
        }
    }

    // ---------- Yardımcı arayüz parçaları ----------
    val ctlStyle = pf.int("ctlStyle", 5)
    val audioMgr = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun volume(dir: Int) {
        audioMgr.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
        val mx = audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        hud = "🔊 ${audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / mx}%"
        touch++
    }
    val autoPanel = controls && !locked && live && full && queue.size > 1 && err == null && !inPip && pf.int("panelStyle", 1) == 1
    val panelOn = panel || autoPanel
    var openGroup by remember { mutableIntStateOf(-1) }
    LaunchedEffect(controls) { if (!controls) openGroup = -1 }
    val opts: @Composable () -> Unit = {
        val items = buildList<Pair<String, () -> Unit>> {
            if (!live) add("⏩ ${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x" to { dialog = "speed" })
            add("▭ ${AspectNames[aspect]}" to { aspect = (aspect + 1) % AspectNames.size })
            add("🎧 Ses dili" to { dialog = "audio" })
            add("💬 Altyazı" to { dialog = "sub" })
            add("⚙ Kalite" to { dialog = "quality" })
            add("🌙 Uyku${if (sleepMin > 0) " $sleepMin dk" else ""}" to { dialog = "sleep" })
            if (Build.VERSION.SDK_INT >= 26) add("▣ PiP" to { enterPip() })
            if (live && queue.size > 1) add("☰ Kanallar" to { panel = true })
            add("⟳ Döndür" to { rotate() })
            add((if (full) "⤢ Küçült" else "⛶ Tam ekran") to { if (full) exitFull() else enterFull() })
            add("↗ Harici" to { external() })
        }
        @Composable
        fun rowOf(list: List<Pair<String, () -> Unit>>) {
            if (ctlStyle == 5) {
                Row(
                    Modifier.padding(horizontal = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xAA0E0F1A), Color(0xAA1A1030)))).border(1.dp, AkaiGradient, RoundedCornerShape(18.dp))
                        .horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    list.forEachIndexed { i, (label, act) ->
                        if (i > 0) Text("/", Modifier.padding(horizontal = 2.dp), color = if (i % 2 == 0) Violet else Pink, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        CtlSeg(label) { touch++; act() }
                    }
                }
            } else {
                Row(
                    Modifier.then(if (ctlStyle == 2) Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x66000000)) else Modifier).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (ctlStyle == 1) 10.dp else 8.dp), verticalAlignment = Alignment.CenterVertically
                ) { list.forEach { (label, act) -> CtlChip(ctlStyle, label) { touch++; act() } } }
            }

        }
        if (!pf.bool("ctlSimple", true)) rowOf(items) else {
            // Sade görünüm: üstte birkaç ana düğme, gruplar dokununca açılıp kapanır
            val sound = buildList<Pair<String, () -> Unit>> { add("🎧 Ses dili" to { dialog = "audio" }); add("💬 Altyazı" to { dialog = "sub" }) }
            val picture = buildList<Pair<String, () -> Unit>> {
                add("▭ ${AspectNames[aspect]}" to { aspect = (aspect + 1) % AspectNames.size })
                if (!live) add("⏩ ${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x" to { dialog = "speed" })
                add("⚙ Kalite" to { dialog = "quality" }); add("⟳ Döndür" to { rotate() })
            }
            val tools = buildList<Pair<String, () -> Unit>> {
                add("🌙 Uyku${if (sleepMin > 0) " $sleepMin dk" else ""}" to { dialog = "sleep" })
                if (Build.VERSION.SDK_INT >= 26) add("▣ PiP" to { enterPip() })
                add("↗ Harici" to { external() })
            }
            val groups = listOf("🎧 Dil" to sound, "🖼 Görüntü" to picture, "🧰 Araçlar" to tools)
            val main = buildList<Pair<String, () -> Unit>> {
                groups.forEachIndexed { i, (n, _) -> add((if (openGroup == i) "$n ▴" else "$n ▾") to { openGroup = if (openGroup == i) -1 else i }) }
                if (live && queue.size > 1) add("☰ Kanallar" to { panel = true })
                add((if (full) "⤢ Küçült" else "⛶ Tam ekran") to { if (full) exitFull() else enterFull() })
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rowOf(main)
                if (openGroup in groups.indices) rowOf(groups[openGroup].second)
            }
        }
    }

    val videoBox: @Composable (Modifier, Boolean) -> Unit = { mod, compact ->
        Box(mod.background(Color.Black)) {
            val audioOnly = tracks.groups.isNotEmpty() && !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
            val ratio = when (aspect) { 3 -> 16f / 9f; 4 -> 4f / 3f; else -> 0f }
            val rm = when (aspect) {
                1, 3, 4 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            val subSize = pf.int("subSize", 100)
            val subColor = if (pf.int("subColor", 0) == 1) android.graphics.Color.YELLOW else android.graphics.Color.WHITE
            val subBg = if (pf.bool("subBg", true)) android.graphics.Color.argb(170, 0, 0, 0) else android.graphics.Color.TRANSPARENT
            AndroidView(
                modifier = if (ratio > 0f) Modifier.align(Alignment.Center).aspectRatio(ratio) else Modifier.fillMaxSize(),
                factory = { c -> PlayerView(c).apply { useController = false; setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER) } },
                update = {
                    it.player = active
                    it.resizeMode = rm
                    it.subtitleView?.apply {
                        setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subSize / 100f)
                        setStyle(CaptionStyleCompat(subColor, subBg, android.graphics.Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, android.graphics.Color.BLACK, null))
                    }
                }
            )

            // Radyo: video yerine hareketli sahne
            if (audioOnly && !inPip) RadioScene(cur.title, radioScene, ambient, Modifier.fillMaxSize())

            // Dokunma ve hareket katmanı
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(locked, live, seekSec) {
                        var holdFast = false
                        detectTapGestures(
                            onPress = {
                                if (!locked && !live && pf.bool("holdSpeed", true)) {
                                    val job = resolveScope.launch { delay(550); holdFast = true; exo.setPlaybackSpeed(2f); hud = "⏩ 2x" }
                                    tryAwaitRelease()
                                    job.cancel()
                                    if (holdFast) { holdFast = false; exo.setPlaybackSpeed(speed); hud = "" }
                                }
                            },
                            onTap = { controls = !controls; touch++ },
                            onDoubleTap = { o ->
                                if (!locked) {
                                    if (live) { if (active.isPlaying) active.pause() else active.play() }
                                    else if (pf.bool("dblTap", true)) {
                                        if (o.x < size.width / 2) { seekBy(-seekSec * 1000L); hud = "⏪ -$seekSec sn" }
                                        else { seekBy(seekSec * 1000L); hud = "⏩ +$seekSec sn" }
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(locked, live) {
                        if (!locked && pf.bool("gestures", true)) {
                            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            var left = false
                            var volF = 0f
                            var mode = 0 // 0 belirsiz, 1 dikey (ses/parlaklık), 2 yatay (sarma)
                            var accX = 0f; var accY = 0f
                            var startPos = 0L; var target = 0L
                            detectDragGestures(
                                onDragStart = { o ->
                                    left = o.x < size.width / 2; volF = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                                    mode = 0; accX = 0f; accY = 0f; startPos = active.currentPosition; target = startPos
                                },
                                onDragEnd = { if (mode == 2 && !live) { active.seekTo(target); hud = "" }; mode = 0 },
                                onDragCancel = { mode = 0 },
                                onDrag = { change, d ->
                                    change.consume()
                                    accX += d.x; accY += d.y
                                    if (mode == 0 && (kotlin.math.abs(accX) > 28f || kotlin.math.abs(accY) > 28f)) {
                                        mode = if (!live && kotlin.math.abs(accX) > kotlin.math.abs(accY)) 2 else 1
                                    }
                                    if (mode == 2) {
                                        val span = if (dur > 0) minOf(dur, 120_000L) else 120_000L
                                        target = (startPos + accX / size.width * span).toLong().coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
                                        val diff = (target - startPos) / 1000
                                        hud = "${if (diff >= 0) "⏩ +" else "⏪ "}${diff} sn · ${fmtTime(target)}"
                                    } else if (mode == 1) {
                                        val delta = -d.y / size.height * 1.4f
                                        if (left) {
                                            val w = act?.window
                                            if (w != null) {
                                                val lp = w.attributes
                                                val base = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                                val nv = (base + delta).coerceIn(0.02f, 1f)
                                                lp.screenBrightness = nv; w.attributes = lp
                                                hud = "🔆 ${(nv * 100).toInt()}%"
                                            }
                                        } else {
                                            volF = (volF + delta * maxV).coerceIn(0f, maxV.toFloat())
                                            am.setStreamVolume(AudioManager.STREAM_MUSIC, volF.toInt(), 0)
                                            hud = "🔊 ${(volF / maxV * 100).toInt()}%"
                                        }
                                    }
                                }
                            )
                        }
                    }
            )

            // Kontroller
            if (controls && !locked && !inPip && err == null && !compact) {
                var infoOpen by remember { mutableStateOf(false) }
                LaunchedEffect(controls) { if (!controls) infoOpen = false }
                val nowS = System.currentTimeMillis() / 1000
                val epgNow = epg.firstOrNull { nowS in it.start until it.stop }
                val epgNext = epg.firstOrNull { it.start > nowS }
                val mirror = {
                    try { ctx.startActivity(Intent(android.provider.Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (e: Exception) {
                        try { ctx.startActivity(Intent("android.settings.WIFI_DISPLAY_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e2: Exception) { android.widget.Toast.makeText(ctx, "Bu cihazda ekran yansıtma ayarı açılamadı", android.widget.Toast.LENGTH_LONG).show() }
                    }
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xAA000000), Color(0x22000000), Color(0xAA000000))))) {
                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (cur.image.isNotBlank()) { coil.compose.AsyncImage(cur.image, null, Modifier.size(46.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit); Spacer(Modifier.width(10.dp)) }
                                Text(cur.title, color = Color.White, fontSize = if (tvMode()) 15.sp else 22.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (live && pf.bool("showEpg", true)) {
                                epgNow?.let { Text("Şimdi: ${it.title}", Modifier.padding(top = 4.dp), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                epgNext?.let { Text("Sonra: ${it.title}", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1.6f, fill = false)) {
                            val fmTop = androidx.compose.ui.platform.LocalFocusManager.current
                            Row(Modifier.onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                                    // Sağa kayacak yer yoksa alttaki kategorilere geç
                                    if (!fmTop.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)) fmTop.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
                                    true
                                } else false
                            }.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                NeonBtn("🖼 Görüntü" + if (openGroup == 0) " ▴" else " ▾", openGroup == 0, null, Modifier.focusRequester(topFr)) { touch++; infoOpen = false; openGroup = if (openGroup == 0) -1 else 0 }
                                NeonBtn("ℹ Bilgi", infoOpen) { touch++; openGroup = -1; infoOpen = !infoOpen }
                                NeonBtn("⚙ Ayarlar" + if (openGroup == 1) " ▴" else " ▾", openGroup == 1) { touch++; infoOpen = false; openGroup = if (openGroup == 1) -1 else 1 }
                                NeonBtn("🔒") { locked = true; controls = false }
                                NeonBtn("↩ Çıkış") { onClose() }
                            }
                            if (openGroup == 0 || openGroup == 1) {
                                val sub = if (openGroup == 0) buildList<Pair<String, () -> Unit>> {
                                    add("▭ ${AspectNames[aspect]}" to { aspect = (aspect + 1) % AspectNames.size })
                                    if (!live) add("⏩ ${"%.2f".format(speed).trimEnd('0').trimEnd('.')}x" to { dialog = "speed" })
                                    add("⚙ Kalite" to { dialog = "quality" }); add("⟳ Döndür" to { rotate() })
                                    add("🖥 Yansıt" to { mirror() })
                                    add("⤢ Küçült" to { exitFull() })
                                } else buildList<Pair<String, () -> Unit>> {
                                    add("🎧 Ses dili" to { dialog = "audio" }); add("💬 Altyazı" to { dialog = "sub" })
                                    add("🌙 Uyku${if (sleepMin > 0) " $sleepMin dk" else ""}" to { dialog = "sleep" })
                                    if (Build.VERSION.SDK_INT >= 26) add("▣ PiP" to { enterPip() })
                                    add("↗ Harici" to { external() })
                                }
                                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    sub.forEach { (l, a) -> NeonBtn(l) { touch++; a() } }
                                    if (openGroup == 0) AndroidView(factory = { c -> MediaRouteButton(c).also { b -> try { CastButtonFactory.setUpMediaRouteButton(c, b) } catch (e: Throwable) { } } }, modifier = Modifier.size(42.dp))
                                }
                            }
                            if (infoOpen) {
                                val vs = active.videoSize
                                Column(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xCC0E0F1A)).border(1.dp, AkaiGradient, RoundedCornerShape(14.dp)).padding(12.dp)) {
                                    Text(cur.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    if (vs.width > 0) Text("Çözünürlük: ${vs.width}×${vs.height}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                                    Text("Kaynak: ${if (live) "Canlı yayın" else "Video"}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                                    epgNow?.let { Text("Şimdi: ${it.title}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp) }
                                    epgNext?.let { Text("Sonra: ${it.title}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (autoPanel) 184.dp else 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (live) Spacer(Modifier.weight(1f)) else {
                            var drag by remember { mutableStateOf<Float?>(null) }
                            Text(fmtTime(pos), color = Color.White, fontSize = 13.sp)
                            Slider(
                                value = drag ?: (if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f),
                                onValueChange = { drag = it; touch++ },
                                onValueChangeFinished = { drag?.let { f -> active.seekTo((f * dur).toLong()) }; drag = null },
                                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                            )
                            Text(fmtTime(dur), color = Color.White, fontSize = 13.sp)
                        }
                        if (live) NeonBtn("● Canlı", tint = Color(0xFFFF4D4D)) { touch++ }
                        if (queue.size > 1) NeonBtn("⏮") { queue.getOrNull(idx - 1)?.let { loadItem(it) } }
                        if (!live) NeonBtn("⏪") { seekBy(-seekSec * 1000L); touch++ }
                        Box(Modifier.focusRequester(playFr)) { NeonBtn(if (playing) "⏸ Duraklat" else "▶ Oynat") { if (active.isPlaying) active.pause() else active.play(); touch++ } }
                        if (!live) NeonBtn("⏩") { seekBy(seekSec * 1000L); touch++ }
                        if (queue.size > 1) NeonBtn("⏭") { queue.getOrNull(idx + 1)?.let { loadItem(it) } }
                    }
                }
            }
            if (controls && !locked && !inPip && err == null && compact) {
                Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("←", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { onClose() }.padding(horizontal = 14.dp, vertical = 6.dp), color = Color.White, fontSize = 22.sp)
                        Text(cur.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, fontWeight = FontWeight.Bold)
                        AndroidView(factory = { c ->
                            MediaRouteButton(c).also { b -> try { CastButtonFactory.setUpMediaRouteButton(c, b) } catch (e: Throwable) { } }
                        }, modifier = Modifier.size(44.dp))
                        // Telefon ekranını yansıtma (Miracast / sistem "Ekranı yansıt" ayarı)
                        Text("🖥", Modifier.clip(CircleShape).tvFocus(28.dp).clickable {
                            try { ctx.startActivity(Intent(android.provider.Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (e: Exception) {
                                try { ctx.startActivity(Intent("android.settings.WIFI_DISPLAY_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                catch (e2: Exception) { android.widget.Toast.makeText(ctx, "Bu cihazda ekran yansıtma ayarı açılamadı", android.widget.Toast.LENGTH_LONG).show() }
                            }
                        }.padding(10.dp), fontSize = 18.sp)
                        Text("🔒", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { locked = true; controls = false }.padding(10.dp), fontSize = 18.sp)
                    }
                    Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (queue.size > 1) Text("⏮", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { queue.getOrNull(idx - 1)?.let { loadItem(it) } }.padding(10.dp), fontSize = 26.sp, color = if (idx > 0) Color.White else Color.Gray)
                        if (!live) Text("⏪", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { seekBy(-seekSec * 1000L); touch++ }.padding(10.dp), fontSize = 26.sp)
                        Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0x55000000)).focusRequester(playFr).tvFocus(34.dp).clickable { if (active.isPlaying) active.pause() else active.play(); touch++ }, contentAlignment = Alignment.Center) {
                            if (buffering) CircularProgressIndicator(color = Violet, modifier = Modifier.size(36.dp))
                            else Text(if (playing) "⏸" else "▶", fontSize = 30.sp, color = Color.White)
                        }
                        if (!live) Text("⏩", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { seekBy(seekSec * 1000L); touch++ }.padding(10.dp), fontSize = 26.sp)
                        if (queue.size > 1) Text("⏭", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { queue.getOrNull(idx + 1)?.let { loadItem(it) } }.padding(10.dp), fontSize = 26.sp, color = if (idx < queue.lastIndex) Color.White else Color.Gray)
                    }
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(bottom = 4.dp)) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (live) {
                                Text("● CANLI", color = Color(0xFFFF4D4D), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            } else {
                                var drag by remember { mutableStateOf<Float?>(null) }
                                Text(fmtTime(pos), color = Color.White, fontSize = 12.sp)
                                Slider(
                                    value = drag ?: (if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f),
                                    onValueChange = { drag = it; touch++ },
                                    onValueChangeFinished = { drag?.let { f -> active.seekTo((f * dur).toLong()) }; drag = null },
                                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                                )
                                Text(fmtTime(dur), color = Color.White, fontSize = 12.sp)
                            }
                            if (compact) {
                                Text(if (full) "⤢" else "⛶", Modifier.clip(CircleShape).tvFocus(28.dp).clickable { enterFull() }.padding(8.dp), fontSize = 20.sp, color = Color.White)
                            }
                        }
                        if (!compact) opts()
                    }
                }
            }

            // Kanal paneli (Hızlı Menü): kumandada ◀ ile açılır
            if (panel && !inPip && pf.int("panelStyle", 1) == 0) {
                val pls = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 2).coerceAtLeast(0))
                Column(Modifier.align(Alignment.CenterStart).fillMaxHeight().widthIn(max = 320.dp).fillMaxWidth(0.45f).background(Color(0xEE07070F)).padding(8.dp)) {
                    Text("Kanallar", Modifier.padding(8.dp), fontWeight = FontWeight.Bold, color = Color.White)
                    LazyColumn(state = pls, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(queue, key = { _, q -> q.key }) { i, q ->
                            val sel = q.key == cur.key
                            Row(
                                Modifier.fillMaxWidth().then(if (sel) Modifier.focusRequester(panelFr) else Modifier).clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) Violet.copy(alpha = 0.3f) else Color(0x22FFFFFF)).tvFocus(10.dp)
                                    .clickable { loadItem(q); panel = false }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${i + 1}", Modifier.width(34.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                                Text(q.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            // Kanal paneli: renkli kategori sekmeleri + logolu kanal şeridi (kumandada ◀ veya Menü ile açılır)
            if (panelOn && !inPip && pf.int("panelStyle", 1) == 1) {
                val tabColors = listOf(0xFF22D3EE, 0xFFA78BFA, 0xFFF472B6, 0xFF34D399, 0xFFFBBF24, 0xFF60A5FA, 0xFFFB923C, 0xFF2DD4BF, 0xFFF87171)
                val tabs = listOf("all" to "Tümü") + req.cats
                val pls = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 2).coerceAtLeast(0))
                var searchDlg by remember { mutableStateOf(false) }
                val tvm = tvMode()
                val fm = androidx.compose.ui.platform.LocalFocusManager.current
                val panelShape = RoundedCornerShape(if (tvm) 14.dp else 22.dp)
                LaunchedEffect(pls.isScrollInProgress) { if (pls.isScrollInProgress) touch++ }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = if (tvm) 4.dp else 8.dp).clip(panelShape).background(Color(0xEE07070F)).border(1.2.dp, AkaiGradient, panelShape)) {
                    Spacer(Modifier.height(if (tvm) 4.dp else 10.dp))
                    Row(Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                            // Yukarıda odaklanacak bir yer yoksa üst düğmelere geç
                            if (!fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)) { try { topFr.requestFocus() } catch (x: Exception) { } }
                            true
                        } else false
                    }.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PanelTab("🔍", "ARA", Color(tabColors[0]), qry.isNotEmpty(), neon = true) { searchDlg = true }
                        tabs.forEachIndexed { i, (id, name) -> PanelTab(catIcon(name), name.uppercase(), Color(tabColors[(i + 1) % tabColors.size]), catSel == id, neon = true) { catSel = id } }
                    }
                    LazyRow(state = pls, contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (tvm) 5.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(if (tvm) 6.dp else 10.dp)) {
                        itemsIndexed(queue, key = { _, q -> q.key }) { _, q ->
                            val sel = q.key == cur.key
                            val cs = RoundedCornerShape(14.dp)
                            Column(
                                Modifier.width(if (tvm) 78.dp else 112.dp).then(if (sel) Modifier.focusRequester(panelFr) else Modifier).clip(cs)
                                    .background(if (sel) Color(0x33FFFFFF) else Color(0x1AFFFFFF))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) AkaiGradient else Brush.linearGradient(listOf(Color(0x44FFFFFF), Color(0x22FFFFFF))), cs)
                                    .tvFocus(14.dp).clickable { touch++; loadItem(q); panel = false }.padding(if (tvm) 4.dp else 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(Modifier.fillMaxWidth().height(if (tvm) 32.dp else 56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF)), contentAlignment = Alignment.Center) {
                                    if (q.image.isBlank()) Text(q.title.take(2).uppercase(), fontSize = if (tvm) 12.sp else 20.sp, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.7f))
                                    else coil.compose.AsyncImage(q.image, null, Modifier.fillMaxSize().padding(4.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(q.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = if (tvm) 9.sp else 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
                if (searchDlg) AlertDialog(
                    onDismissRequest = { searchDlg = false }, title = { Text("Kanal ara") },
                    text = { OutlinedTextField(qry, { qry = it }, singleLine = true, label = { Text("Kanal adı") }) },
                    confirmButton = { TextButton(onClick = { searchDlg = false }) { Text("Tamam") } },
                    dismissButton = { TextButton(onClick = { qry = ""; searchDlg = false }) { Text("Temizle") } }
                )
            }

            // Kilit düğmesi
            if (locked && !inPip) {
                Text("🔓", Modifier.align(Alignment.TopStart).padding(12.dp).clip(CircleShape).background(Color(0x66000000)).tvFocus(28.dp).clickable { locked = false; controls = true; touch++ }.padding(12.dp), fontSize = 20.sp)
            }

            // Tamponlama göstergesi (kontroller gizliyken)
            if (buffering && (!controls || locked) && err == null) CircularProgressIndicator(color = Violet, modifier = Modifier.align(Alignment.Center).size(40.dp))

            if (audioOnly && !inPip && err == null && !locked) RadioSceneChip(radioScene, { radioScene = it; pf.set("radioScene", it) }, ambient, { ambient = it; pf.set("ambient", it) }, (if (compact) Modifier.align(Alignment.TopCenter).padding(top = 8.dp) else Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp)))
            // Parlaklık / ses / atlama göstergesi
            if (hud.isNotEmpty()) Text(hud, Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0xCC000000)).padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, fontSize = 18.sp)

            // Hata: geri dönüş düğmesi her zaman görünür
            if (err != null && !inPip) Text("←", Modifier.align(Alignment.TopStart).padding(10.dp).clip(CircleShape).background(Color(0xBB000000)).tvFocus(26.dp).clickable { onClose() }.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 22.sp, color = Color.White)
            // Hata
            if (err != null && !inPip) {
                Column(Modifier.align(Alignment.Center).padding(8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xDD000000)).verticalScroll(rememberScrollState()).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Yayın açılamadı", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtlChip(0, "↻ Tekrar dene") { loadItem(cur) }
                        if (live && pf.bool("altChannel", true) && queue.size > 1) CtlChip(0, "⏭ Başka kanal") { (queue.getOrNull(idx + 1) ?: queue.getOrNull(idx - 1))?.let { loadItem(it) } }
                        CtlChip(0, "↗ Harici") { external() }
                    }
                    Spacer(Modifier.height(4.dp))
                    val si = streamInfo
                    val why = when {
                        si == null -> ""
                        si.code == 401 || si.code == 403 -> "Sunucu bu isteği reddediyor (HTTP ${si.code}). Adresin süresi dolmuş olabilir; kaynak bu cihaza/IP'ye kapalı ya da özel giriş/başlık istiyor olabilir."
                        si.code == 404 || si.code == 410 -> "Adres bulunamadı ya da süresi dolmuş."
                        si.error.isNotEmpty() -> "Sunucuya bağlanılamadı. İnternet bağlantını ve adresi kontrol et."
                        si.ok && si.isHtml -> "Bu adres doğrudan video değil, bir web sayfası döndürüyor. Sağlayıcıdan doğrudan akış adresi ya da Xtream bilgilerini iste."
                        si.ok && si.mime != null -> "Sunucu kaynağa erişim verdi (HTTP ${si.code} · ${si.kind}), ancak yayın başlatılamadı. Sunucu bir parçayı reddetmiş ya da yayın biçimi çözülememiş olabilir; ayrıntılar günlük kaydında."
                        else -> ""
                    }
                    if (why.isNotEmpty()) Text(why, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    Text(err ?: "", color = Color.LightGray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    if (probeInfo.isNotBlank()) Text(probeInfo, color = Color(0xFFFFC857), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    if (pf.bool("autoRetry", true) && retry < 5) Text("Yeniden bağlanılıyor ($retry/5)…", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        }
    }

    // ---------- Düzen ----------
    Box(Modifier.fillMaxSize().focusRequester(rootFr).focusable().onPreviewKeyEvent { e -> onKey(e) }) {
    if (full || inPip) {
        videoBox(Modifier.fillMaxSize(), false)
    } else {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            videoBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f), true)
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(cur.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (req.channel.isNotBlank() && !live) Text(req.channel, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                if (live && pf.bool("showEpg", true)) {
                    val now = System.currentTimeMillis() / 1000
                    val c = epg.firstOrNull { now in it.start until it.stop }
                    val n = epg.firstOrNull { it.start > now }
                    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                    if (c != null) {
                        Text("Şimdi: ${c.title}", fontSize = 14.sp)
                        val total = (c.stop - c.start).coerceAtLeast(1)
                        LinearProgressIndicator(progress = { ((now - c.start).toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(3.dp), color = Violet)
                    }
                    if (n != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sonra ${fmt.format(Date(n.start * 1000))}: ${n.title}", Modifier.weight(1f), fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f))
                        TextButton(onClick = { scheduleReminder(ctx, n.title, req.channel, n.start * 1000) }) { Text("⏰ Hatırlat") }
                    }
                }
            }
            opts()
            if (queue.size > 1) {
                Text(if (live) "Kanallar" else "Bölümler", Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp), fontWeight = FontWeight.Bold)
                val ls = rememberLazyListState(initialFirstVisibleItemIndex = (idx - 1).coerceAtLeast(0))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = ls, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(queue, key = { _, q -> q.key }) { i, q ->
                        val sel = q.key == cur.key
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) Violet.copy(alpha = 0.25f) else CardBg).tvFocus(28.dp).clickable { loadItem(q) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (sel) "▶" else "${i + 1}", Modifier.width(30.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                            Text(q.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
    }

    // ---------- Seçim pencereleri ----------
    if (dialog.isNotEmpty()) {
        val items: List<Opt>
        val title: String
        when (dialog) {
            "speed" -> {
                title = "Oynatma hızı"
                items = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map { v -> Opt("${v}x", speed == v) { speed = v } }
            }
            "sleep" -> {
                title = "Uyku zamanlayıcı"
                items = listOf(0, 15, 30, 45, 60, 90).map { m -> Opt(if (m == 0) "Kapalı" else "$m dakika", sleepMin == m) { sleepMin = m } }
            }
            "subdelay" -> {
                title = "Altyazı gecikmesi"
                items = listOf(-5000L, -2000L, -1000L, -500L, 0L, 500L, 1000L, 2000L, 5000L).map { v ->
                    Opt(if (v == 0L) "Gecikme yok" else (if (v > 0) "+" else "") + (v / 1000.0) + " sn" + (if (v > 0) " (altyazı geç çıkıyor)" else " (altyazı erken çıkıyor)"), subShift == v) {
                        subShift = v
                        val at = exo.currentPosition
                        exo.setMediaItem(mi(cur, false), at); exo.prepare(); exo.play()
                    }
                }
            }
            "boost" -> {
                title = "Ses artırma"
                items = listOf(0 to "Kapalı", 300 to "+3 dB (yaklaşık %140)", 600 to "+6 dB (yaklaşık %200)", 900 to "+9 dB (çok yüksek)").map { (mb, l) ->
                    Opt(l, boostMb == mb) { boostMb = mb; applyBoost() }
                }
            }
            "audio" -> {
                title = "Ses parçası"
                items = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.map { g ->
                    Opt(trackLabel(g.getTrackFormat(0), 0), g.isSelected) {
                        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                    }
                }.mapIndexed { i, o -> if (o.label.startsWith("Parça")) Opt("Parça ${i + 1}", o.sel, o.act) else o } +
                    Opt("🔊 Ses artırma${if (boostMb > 0) " (+${boostMb / 100} dB)" else ""}…", false) { resolveScope.launch { delay(60); dialog = "boost" } }
            }
            "sub" -> {
                title = "Altyazı"
                val off = exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                items = listOf(Opt("Kapalı", off) { setText(false) }) +
                    tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.map { g ->
                        Opt(trackLabel(g.getTrackFormat(0), 0), g.isSelected && !off) {
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                        }
                    } +
                    (if (live) emptyList() else listOf(
                        Opt("📁 Altyazı dosyası yükle…", false) { subPicker.launch(arrayOf("*/*")) },
                        Opt("⏱ Altyazı gecikmesi${if (subShift != 0L) " (${if (subShift > 0) "+" else ""}${subShift / 1000.0} sn)" else ""}…", false) {
                            if (extSub == null) Toast.makeText(ctx, "Gecikme, dosyadan yüklenen altyazıda ayarlanır. Önce “Altyazı dosyası yükle”.", Toast.LENGTH_LONG).show()
                            else resolveScope.launch { delay(60); dialog = "subdelay" }
                        }))
            }
            else -> {
                title = "Görüntü kalitesi"
                val auto = exo.trackSelectionParameters.overrides.none { it.value.type == C.TRACK_TYPE_VIDEO }
                val list = mutableListOf(Opt("Otomatik", auto) {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
                })
                tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { g ->
                    for (i in 0 until g.length) {
                        if (!g.isTrackSupported(i)) continue
                        val f = g.getTrackFormat(i)
                        val lbl = (if (f.height > 0) "${f.height}p" else "Parça ${i + 1}") + (if (f.bitrate > 0) " • ${f.bitrate / 1000} kbps" else "")
                        list.add(Opt(lbl, g.isTrackSelected(i) && !auto) {
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, listOf(i))).build()
                        })
                    }
                }
                items = list
            }
        }
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (items.isEmpty()) Text("Bu yayında seçenek yok.")
                    items.forEach { o ->
                        Row(Modifier.fillMaxWidth().tvFocus(28.dp).clickable { o.act(); dialog = "" }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(o.sel, { o.act(); dialog = "" })
                            Text(o.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Kapat") } }
        )
    }
}

fun catIcon(n: String): String {
    val l = n.lowercase()
    return when {
        "haber" in l || "news" in l -> "📰"; "spor" in l || "sport" in l -> "⚽"; "çocuk" in l || "cocuk" in l || "kid" in l || "cartoon" in l -> "🪁"
        "belgesel" in l || "docu" in l -> "🌐"; "müzik" in l || "muzik" in l || "music" in l -> "🎵"; "dini" in l || "relig" in l -> "🕌"
        "yerel" in l || "local" in l -> "📍"; "film" in l || "movie" in l || "sinema" in l -> "🎬"; "ulusal" in l || "national" in l -> "🇹🇷"
        "tümü" in l -> "▦"
        "aksiyon" in l -> "💥"; "bilim" in l -> "🚀"; "korku" in l -> "👻"; "komedi" in l -> "😂"; "dram" in l -> "🎭"; "romantik" in l -> "💕"
        "animasyon" in l -> "🧸"; "gerilim" in l -> "🔪"; "macera" in l -> "🧭"; "fantastik" in l -> "🧙"; "savaş" in l -> "🎖"; "suç" in l -> "🕵"
        l.firstOrNull()?.isDigit() == true -> "📅"; else -> "📺"
    }
}

@Composable
fun PanelTab(icon: String, label: String, color: Color, selected: Boolean, neon: Boolean = false, onClick: () -> Unit) {
    val tvm = tvMode()
    if (neon) {
        // Neon stil: koyu zemin, kategoriye özel renkli ince çizgi; seçili olan degrade dolgulu
        val bg: Modifier = if (selected) Modifier.background(AkaiGradient, SlantShape)
            else Modifier.background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.22f))), SlantShape)
        Row(
            Modifier.widthIn(max = 260.dp).clip(SlantShape).then(bg).border(1.2.dp, if (selected) Color.White else color.copy(alpha = 0.85f), SlantShape)
                .tvFocus(0.dp).clickable(onClick = onClick).padding(horizontal = if (tvm) 10.dp else 18.dp, vertical = if (tvm) 4.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(icon, fontSize = if (tvm) 10.sp else 15.sp)
            Spacer(Modifier.width(if (tvm) 4.dp else 8.dp))
            Text(label, fontSize = if (tvm) 9.sp else 14.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Row(
        Modifier.widthIn(max = 260.dp).clip(SlantShape).background(if (selected) Color.White else color).tvFocus(0.dp).clickable(onClick = onClick).padding(horizontal = if (tvm) 10.dp else 16.dp, vertical = if (tvm) 5.dp else 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = if (tvm) 10.sp else 15.sp)
        Spacer(Modifier.width(if (tvm) 4.dp else 8.dp))
        Text(label, fontSize = if (tvm) 9.sp else 15.sp, fontWeight = FontWeight.Black, color = if (selected) Color(0xFF12121F) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tam ekran oynatıcının düğmeleri: koyu yarı saydam zemin, hafif yuvarlak köşe, ince açık çerçeve. */
@Composable
fun NeonBtn(label: String, on: Boolean = false, tint: Color? = null, mod: Modifier = Modifier, onClick: () -> Unit) {
    val sh = RoundedCornerShape(9.dp)
    val tvm = tvMode()
    Text(
        label,
        mod.clip(sh).background(if (on) Color(0xCC4A423B) else Color(0x99262220)).border(1.dp, if (on) Color(0x88FFFFFF) else Color(0x44FFFFFF), sh).tvFocus(9.dp).clickable(onClick = onClick).padding(horizontal = if (tvm) 9.dp else 16.dp, vertical = if (tvm) 4.dp else 10.dp),
        color = tint ?: Color.White, fontSize = if (tvm) 10.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
    )
}

val SlantShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val d = size.height * 0.3f
    moveTo(d, 0f); lineTo(size.width, 0f); lineTo(size.width - d, size.height); lineTo(0f, size.height); close()
}


/** Açılmayan adresin sunucudan ne yanıt verdiğini kısaca özetler (hata ekranında gösterilir). */
fun probeUrl(raw: String, ua: String): String = inspectStream(raw, ua).summary

/** SRT/VTT altyazının zaman damgalarını shiftMs kadar kaydırıp geçici dosyaya yazar. Diğer biçimlerde özgün dosya döner. */
fun shiftedSubtitle(ctx: Context, src: Uri, shiftMs: Long): Uri {
    if (shiftMs == 0L) return src
    val name = (src.lastPathSegment ?: "").substringBefore('?').lowercase()
    val ext = when { name.endsWith(".vtt") -> "vtt"; name.endsWith(".srt") -> "srt"; else -> return src }
    return try {
        val text = ctx.contentResolver.openInputStream(src)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return src
        val rx = Regex("(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})([.,])(\\d{3})")
        val out = text.lineSequence().joinToString("\n") { l ->
            if (!l.contains("-->")) l else rx.replace(l) { m ->
                val h = m.groupValues[1].toLongOrNull() ?: 0L
                val t = (h * 3600000 + m.groupValues[2].toLong() * 60000 + m.groupValues[3].toLong() * 1000 + m.groupValues[5].toLong() + shiftMs).coerceAtLeast(0)
                "%02d:%02d:%02d%s%03d".format(t / 3600000, t / 60000 % 60, t / 1000 % 60, m.groupValues[4], t % 1000)
            }
        }
        val f = java.io.File(ctx.cacheDir, "sub_shift.$ext"); f.writeText(out)
        Uri.fromFile(f)
    } catch (e: Exception) { src }
}
