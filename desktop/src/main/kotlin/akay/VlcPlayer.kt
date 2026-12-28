package com.akay.tv.desktop

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.akay.tv.Diag
import com.akay.tv.Http
import com.sun.jna.NativeLibrary
import okhttp3.Request
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.binding.support.runtime.RuntimeUtil
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

object Vlc {
    /** Kurulumla birlikte gelen VLC'yi, yoksa bilgisayardakini bulur. */
    val ready: Boolean by lazy {
        try {
            val bundled = File(Desk.appDir, "vlc")
            if (File(bundled, "libvlc.dll").isFile) {
                NativeLibrary.addSearchPath(RuntimeUtil.getLibVlcCoreLibraryName(), bundled.absolutePath)
                NativeLibrary.addSearchPath(RuntimeUtil.getLibVlcLibraryName(), bundled.absolutePath)
                NativeLibrary.getInstance(RuntimeUtil.getLibVlcCoreLibraryName())
                NativeLibrary.getInstance(RuntimeUtil.getLibVlcLibraryName())
                true
            } else NativeDiscovery().discover()
        } catch (e: Throwable) { Diag.log("vlc", "bulunamadı: $e"); false }
    }
}

private class Variant(val height: Int, val bandwidth: Int)

/**
 * ExoPlayer'ın yerine geçen VLC oynatıcı. Bütün VLC çağrıları tek bir iş parçacığında yapılır
 * (arayüz donmaz), dinleyiciler arayüz iş parçacığında çağrılır.
 */
class VlcPlayer(ctx: Context, private val http: DefaultHttpDataSource.Factory) : ExoPlayer {
    private val exec = Executors.newSingleThreadScheduledExecutor { Thread(it, "akay-vlc").apply { isDaemon = true } }
    private val listeners = ArrayList<Player.Listener>()
    private var factory: MediaPlayerFactory? = null
    private var mp: EmbeddedMediaPlayer? = null

    var frame by mutableStateOf<Image?>(null)
        private set

    @Volatile override var isPlaying = false
        private set
    @Volatile override var currentPosition = 0L
        private set
    @Volatile override var duration = 0L
        private set
    @Volatile override var videoSize = VideoSize()
        private set
    override val audioSessionId = 1

    private var item: MediaItem? = null
    private var startMs = 0L
    @Volatile private var generation = 0
    @Volatile private var opened = false
    @Volatile private var started = false
    @Volatile private var released = false
    private var wantPlay = true
    private var speed = 1f
    private var openedAt = 0L
    private var variants = emptyList<Variant>()
    private var externalSub = false
    private var lastTracks = ""
    private var appliedVolume = -1
    private val framePending = AtomicBoolean(false)

    override var trackSelectionParameters = TrackSelectionParameters()
        set(value) {
            val old = field; field = value
            run {
                val q = { p: TrackSelectionParameters -> p.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.trackIndices }
                if (q(old) != q(value) && opened) { startMs = if (duration > 0) currentPosition else 0L; open() }
                else applyTracks()
            }
        }

    init {
        val pf = ctx.getSharedPreferences("akay_prefs", Context.MODE_PRIVATE)
        fun p(k: String) = pf.getString(k, null)
        run {
            try {
                if (!Vlc.ready) { fail("VLC bileşeni bulunamadı. Uygulamayı yeniden kur."); return@run }
                val base = listOf("--no-video-title-show", "--quiet", "--no-osd", "--no-snapshot-preview", "--no-metadata-network-access", "--no-sub-autodetect-file")
                val style = listOf(
                    "--sub-text-scale=${p("subSize")?.toIntOrNull() ?: 100}",
                    "--freetype-color=${if (p("subColor") == "1") 0xFFFF00 else 0xFFFFFF}",
                    "--freetype-background-color=0",
                    "--freetype-background-opacity=${if (p("subBg") != "false") 170 else 0}"
                )
                val f = try { MediaPlayerFactory(*(base + style).toTypedArray()) } catch (e: Throwable) { MediaPlayerFactory(*base.toTypedArray()) }
                val m = f.mediaPlayers().newEmbeddedMediaPlayer()
                m.videoSurface().set(f.videoSurfaces().newVideoSurface(Sizing(), Render(), true))
                m.events().addMediaPlayerEventListener(Events())
                factory = f; mp = m
            } catch (e: Throwable) { Diag.log("vlc", "başlatılamadı: $e"); fail("Video bileşeni başlatılamadı: ${e.message}") }
        }
        exec.scheduleWithFixedDelay({ try { poll() } catch (e: Throwable) { Diag.log("vlc", "durum: $e") } }, 250, 250, TimeUnit.MILLISECONDS)
    }

    private fun run(block: () -> Unit) {
        if (released) return
        try { exec.execute { try { block() } catch (e: Throwable) { Diag.log("vlc", "$e") } } } catch (e: Exception) { }
    }

    private fun emit(block: (Player.Listener) -> Unit) = SwingUtilities.invokeLater { if (!released) listeners.toList().forEach(block) }

    private fun fail(msg: String, code: Int = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) {
        opened = false; isPlaying = false
        generation++
        emit { it.onIsPlayingChanged(false); it.onPlaybackStateChanged(Player.STATE_IDLE); it.onPlayerError(PlaybackException(code, msg)) }
    }

    override fun addListener(l: Player.Listener) { listeners.add(l) }
    override fun removeListener(l: Player.Listener) { listeners.remove(l) }
    override fun setHandleAudioBecomingNoisy(b: Boolean) {}

    override fun setMediaItem(item: MediaItem) = setMediaItem(item, 0L)
    override fun setMediaItem(item: MediaItem, startMs: Long) {
        val changed = this.item?.uri != item.uri
        this.item = item; this.startMs = startMs
        opened = false
        currentPosition = startMs
        trackSelectionParametersClear(changed)
        run { if (changed) { generation++; mp?.controls()?.stop(); clearFrame() } }
    }

    private fun trackSelectionParametersClear(changed: Boolean) {
        if (changed && trackSelectionParameters.overrides.isNotEmpty()) trackSelectionParameters = trackSelectionParameters.copy(overrides = emptyMap())
    }

    override fun prepare() = run { if (!opened) { wantPlay = true; if (started && duration > 0 && currentPosition > 0) startMs = currentPosition; open() } }

    private fun open() {
        val it = item ?: return
        val m = mp
        if (m == null) { fail("VLC bileşeni bulunamadı. Uygulamayı yeniden kur."); return }
        val gen = ++generation
        opened = true; started = false; openedAt = System.currentTimeMillis()
        lastTracks = ""; externalSub = false; duration = 0L
        emit { l -> l.onPlaybackStateChanged(Player.STATE_BUFFERING) }
        val url = it.uri
        val ua = http.userAgent
        val headers = http.headers
        val isHls = it.mimeType == MimeTypes.APPLICATION_M3U8 || url.substringBefore('?').endsWith(".m3u8", true)
        variants = if (isHls) loadVariants(url, ua, headers) else emptyList()
        if (gen != generation) return
        val opts = ArrayList<String>()
        if (ua.isNotBlank()) opts += ":http-user-agent=$ua"
        headers.entries.firstOrNull { h -> h.key.equals("referer", true) || h.key.equals("referrer", true) }?.let { h -> opts += ":http-referrer=${h.value}" }
        opts += ":network-caching=1500"
        if (startMs > 0) opts += ":start-time=${startMs / 1000.0}"
        val pick = trackSelectionParameters.overrides.values.firstOrNull { o -> o.type == C.TRACK_TYPE_VIDEO }?.trackIndices?.firstOrNull()
        pick?.let { i -> variants.getOrNull(i) }?.let { v -> opts += ":adaptive-logic=highest"; opts += ":adaptive-maxheight=${v.height}" }
        appliedVolume = -1
        if (!m.media().play(url, *opts.toTypedArray())) fail("Kaynak açılamadı")
        else if (speed != 1f) m.controls().setRate(speed)
    }

    private fun loadVariants(url: String, ua: String, headers: Map<String, String>): List<Variant> = try {
        if (!url.startsWith("http")) emptyList() else {
            val rb = Request.Builder().url(url)
            if (ua.isNotBlank()) rb.header("User-Agent", ua)
            headers.forEach { (k, v) -> if (!k.equals("user-agent", true)) rb.header(k, v) }
            val client = Http.client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()
            client.newCall(rb.build()).execute().use { r ->
                val text = if (r.isSuccessful) r.peekBody(512 * 1024).string() else ""
                text.lineSequence().filter { it.startsWith("#EXT-X-STREAM-INF") }.mapNotNull { line ->
                    val h = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                    Variant(h, Regex("[:,]BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0)
                }.distinctBy { it.height }.sortedByDescending { it.height }.toList()
            }
        }
    } catch (e: Exception) { emptyList() }

    override fun play() = run { wantPlay = true; if (opened) mp?.controls()?.setPause(false) }
    override fun pause() = run { wantPlay = false; if (opened) mp?.controls()?.setPause(true) }
    override fun seekTo(ms: Long) { currentPosition = ms; run { if (opened) mp?.controls()?.setTime(ms) else startMs = ms } }
    override fun seekToDefaultPosition() = run { startMs = 0L; currentPosition = 0L; opened = false }
    override fun setPlaybackSpeed(speed: Float) = run { this.speed = speed; mp?.controls()?.setRate(speed) }

    override fun release() {
        if (released) return
        run { generation++; mp?.controls()?.stop(); mp?.release(); factory?.release(); mp = null; factory = null }
        released = true
        exec.shutdown()
        clearFrame()
    }

    private fun clearFrame() = SwingUtilities.invokeLater { val old = frame; frame = null; old?.close() }

    private fun poll() {
        val m = mp ?: return
        if (!opened) return
        if (!started) {
            if (System.currentTimeMillis() - openedAt > 30_000) { m.controls().stop(); fail("Zaman aşımı", PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) }
            return
        }
        val t = m.status().time(); if (t >= 0) currentPosition = t
        duration = m.status().length().coerceAtLeast(0L)
        val vol = (Desk.volume * Math.pow(10.0, Desk.boostMb / 2000.0)).toInt().coerceIn(0, 200)
        if (vol != appliedVolume && m.audio().setVolume(vol)) appliedVolume = vol
        m.video().videoDimension()?.let { videoSize = VideoSize(it.width, it.height) }
        publishTracks()
    }

    private fun lang(code: String?): String? = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let {
        when (it.substringBefore('-')) { "tur", "turkish", "türkçe" -> "tr"; "eng", "english" -> "en"; "ger", "deu" -> "de"; "fre", "fra" -> "fr"; "ara" -> "ar"; "rus" -> "ru"; else -> it.substringBefore('-') }
    }

    private fun publishTracks() {
        val m = mp ?: return
        val audio = m.audio().trackDescriptions().filter { it.id() >= 0 }
        val text = m.subpictures().trackDescriptions().filter { it.id() >= 0 }
        val hasVideo = m.video().trackCount() > 0 || videoSize.width > 0
        val curA = m.audio().track(); val curS = m.subpictures().track()
        val pick = trackSelectionParameters.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.trackIndices?.firstOrNull() ?: 0
        val sig = "${audio.map { it.id() }}|${text.map { it.id() }}|$hasVideo|$curA|$curS|${variants.size}|$pick|${videoSize.height}"
        if (sig == lastTracks) return
        val first = lastTracks.isEmpty() || lastTracks.startsWith("[]|")
        lastTracks = sig
        val info = try { m.media().info().audioTracks().associateBy { it.id() } } catch (e: Exception) { emptyMap() }
        val textInfo = try { m.media().info().textTracks().associateBy { it.id() } } catch (e: Exception) { emptyMap() }
        val groups = ArrayList<Tracks.Group>()
        if (hasVideo) {
            val formats = if (variants.size > 1) variants.map { Format(height = it.height, bitrate = it.bandwidth) } else listOf(Format(height = videoSize.height))
            groups += Tracks.Group(TrackGroup(C.TRACK_TYPE_VIDEO, 0, formats), true, pick)
        }
        audio.forEach { d ->
            val i = info[d.id()]
            groups += Tracks.Group(TrackGroup(C.TRACK_TYPE_AUDIO, d.id(), listOf(Format(label = d.description(), language = lang(i?.language()), channelCount = i?.channels() ?: 0))), d.id() == curA)
        }
        text.forEach { d ->
            groups += Tracks.Group(TrackGroup(C.TRACK_TYPE_TEXT, d.id(), listOf(Format(label = d.description(), language = lang(textInfo[d.id()]?.language())))), d.id() == curS)
        }
        val tracks = Tracks(groups)
        emit { it.onTracksChanged(tracks) }
        if (first && audio.isNotEmpty()) applyTracks()
    }

    /** Dil tercihleri ve kullanıcının seçtiği parça. */
    private fun applyTracks() = run {
        val m = mp ?: return@run
        if (!opened || !started) return@run
        val p = trackSelectionParameters
        val audio = m.audio().trackDescriptions().filter { it.id() >= 0 }
        val info = try { m.media().info().audioTracks().associateBy { it.id() } } catch (e: Exception) { emptyMap() }
        val wantA = p.overrides.keys.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }?.id
            ?: audio.firstOrNull { p.preferredAudioLanguage != null && lang(info[it.id()]?.language()) == lang(p.preferredAudioLanguage) }?.id()
        if (wantA != null && wantA != m.audio().track()) m.audio().setTrack(wantA)
        val text = m.subpictures().trackDescriptions().filter { it.id() >= 0 }
        if (C.TRACK_TYPE_TEXT in p.disabledTrackTypes) { if (m.subpictures().track() != -1) m.subpictures().setTrack(-1) }
        else if (!externalSub && text.isNotEmpty()) {
            val ti = try { m.media().info().textTracks().associateBy { it.id() } } catch (e: Exception) { emptyMap() }
            val wantS = p.overrides.keys.firstOrNull { it.type == C.TRACK_TYPE_TEXT }?.id
                ?: text.firstOrNull { p.preferredTextLanguage != null && lang(ti[it.id()]?.language()) == lang(p.preferredTextLanguage) }?.id()
                ?: m.subpictures().track().takeIf { it >= 0 } ?: text.first().id()
            if (wantS != m.subpictures().track()) m.subpictures().setTrack(wantS)
        }
    }

    private inner class Events : MediaPlayerEventAdapter() {
        override fun playing(mediaPlayer: MediaPlayer) {
            val first = !started
            started = true; isPlaying = true
            emit { it.onPlaybackStateChanged(Player.STATE_READY); it.onIsPlayingChanged(true) }
            if (first) run {
                if (!wantPlay) mp?.controls()?.setPause(true)
                item?.subtitleConfigurations?.firstOrNull()?.uri?.let { u: Uri -> u.toFile()?.let { f -> externalSub = true; mp?.subpictures()?.setSubTitleFile(f) } }
                applyTracks()
            }
        }
        override fun paused(mediaPlayer: MediaPlayer) { isPlaying = false; emit { it.onIsPlayingChanged(false) } }
        override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
            if (!started) return
            val state = if (newCache < 100f) Player.STATE_BUFFERING else Player.STATE_READY
            emit { it.onPlaybackStateChanged(state) }
        }
        override fun finished(mediaPlayer: MediaPlayer) {
            val gen = generation
            run {
                if (gen != generation || !opened) return@run
                // Canlı yayında "bitti" kopma demektir; hiç başlamadıysa da hata sayılır
                if (!started || duration <= 0L) fail("Yayın kesildi") else {
                    opened = false; started = false; isPlaying = false; startMs = 0L; currentPosition = duration
                    emit { it.onIsPlayingChanged(false); it.onPlaybackStateChanged(Player.STATE_ENDED) }
                }
            }
        }
        override fun error(mediaPlayer: MediaPlayer) {
            val gen = generation
            run { if (gen == generation && opened) fail("VLC kaynağı açamadı") }
        }
    }

    private inner class Sizing : BufferFormatCallback {
        override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat = RV32BufferFormat(sourceWidth, sourceHeight)
        override fun allocatedBuffers(buffers: Array<out ByteBuffer>) {}
    }

    private inner class Render : RenderCallback {
        private var bytes = ByteArray(0)
        override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<out ByteBuffer>, bufferFormat: BufferFormat) {
            // Arayüz önceki kareyi henüz almadıysa bu kare atlanır
            if (released || !framePending.compareAndSet(false, true)) return
            val w = bufferFormat.width; val h = bufferFormat.height
            val n = w * h * 4
            if (bytes.size != n) bytes = ByteArray(n)
            val buf = nativeBuffers[0]; buf.rewind(); buf.get(bytes, 0, minOf(n, buf.remaining())); buf.rewind()
            val img = Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, w * 4)
            SwingUtilities.invokeLater {
                framePending.set(false)
                if (released) img.close() else { val old = frame; frame = img; old?.close() }
            }
        }
    }
}
