package com.akay.tv

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

val RadioSceneNames = listOf("🔥 Şömine", "🌧 Yağmurlu pencere", "🏔 Pencereden vadi", "❄ Karlı kale vadisi", "💧 Şelale", "🌌 Yıldızlı gece", "🌊 Dalgalar", "✨ Aurora", "🎚 Ekolayzer", "🔄 Sırayla")
val AmbientNames = listOf("Kapalı", "Düşük", "Orta", "Yüksek")
private val AmbientKinds = listOf(Ambient.CRACKLE, Ambient.RAIN, Ambient.WIND, Ambient.WIND, Ambient.WATER, Ambient.NONE, Ambient.SEA, Ambient.NONE, Ambient.NONE)
private val AmbientVol = listOf(0f, 0.18f, 0.35f, 0.6f)

/** Sahne sırası -> assets/radio içindeki dosya adı. Dosya yoksa çizim sahnesi ve üretilen ses kullanılır. */
private val SceneFiles = mapOf(0 to "somine", 1 to "yagmur", 4 to "selale", 6 to "dalga")

private fun loopPlayer(ctx: android.content.Context, file: String, volume: Float): ExoPlayer =
    ExoPlayer.Builder(ctx).build().apply {
        setMediaItem(MediaItem.fromUri("asset:///radio/$file"))
        repeatMode = Player.REPEAT_MODE_ONE
        this.volume = volume
        prepare(); play()
    }

/** Sessiz, sonsuz döngülü gerçek çekim video; ekranı kırparak doldurur. */
@OptIn(UnstableApi::class)
@Composable
private fun LoopVideo(file: String, modifier: Modifier) {
    val ctx = LocalContext.current
    key(file) {
        val player = remember { loopPlayer(ctx, file, 0f) }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(Unit) {
            val obs = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_STOP) player.pause() else if (e == Lifecycle.Event.ON_START) player.play()
            }
            owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs); player.release() }
        }
        AndroidView(modifier = modifier.clipToBounds(), factory = { c ->
            AspectRatioFrameLayout(c).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                val tex = TextureView(c)
                addView(tex)
                player.setVideoTextureView(tex)
                player.addListener(object : Player.Listener {
                    override fun onVideoSizeChanged(v: VideoSize) { if (v.height > 0) setAspectRatio(v.width * v.pixelWidthHeightRatio / v.height) }
                })
            }
        })
    }
}

private fun hs(i: Int, k: Int): Float { val x = sin(i * 12.9898f + k * 78.233f) * 43758.547f; return x - floor(x) }
private fun lerpC(a: Color, b: Color, f: Float) = lerp(a, b, f.coerceIn(0f, 1f))

/** Radyo (yalnızca ses) çalarken video yerine gösterilen hareketli, sakinleştirici sahneler. */
@Composable
fun RadioScene(title: String, scene: Int, ambient: Int, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { t = it / 1_000_000_000f }
            if (Power.low) kotlinx.coroutines.delay(90)
        }
    }
    val sc = if (scene >= RadioSceneNames.lastIndex) ((t / 50f).toInt() % (RadioSceneNames.size - 1)) else scene
    val kind = AmbientKinds.getOrElse(sc) { Ambient.NONE }
    val ctx = LocalContext.current
    val files = remember { try { ctx.assets.list("radio")?.toSet().orEmpty() } catch (e: Exception) { emptySet<String>() } }
    val key = SceneFiles[sc]
    val video = key?.let { k -> "$k.mp4".takeIf { it in files } }
    val sound = key?.let { k -> listOf("$k.ogg", "$k.mp3", "$k.m4a").firstOrNull { it in files } }
    val vol = AmbientVol.getOrElse(ambient) { 0f }
    DisposableEffect(kind, sound, vol) {
        var loop: ExoPlayer? = null
        if (sound == null) Ambient.start(kind, vol)
        else if (vol > 0f) loop = loopPlayer(ctx, sound, vol)
        onDispose { Ambient.stop(); loop?.release() }
    }
    Box(modifier.background(Color.Black)) {
        if (video != null) LoopVideo(video, Modifier.fillMaxSize())
        else Canvas(Modifier.fillMaxSize()) {
            when (sc) {
                0 -> fire(t)
                1 -> rainWindow(t)
                2 -> valleyWindow(t)
                3 -> castleSnow(t)
                4 -> waterfall(t)
                5 -> stars(t)
                6 -> waves(t)
                7 -> aurora(t)
                else -> equalizer(t)
            }
        }
        Text(title, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
    }
}

@Composable
fun RadioSceneChip(scene: Int, onScene: (Int) -> Unit, ambient: Int, onAmbient: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("🎨 " + RadioSceneNames[scene.coerceIn(0, RadioSceneNames.lastIndex)] + "  ›",
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x99000000)).tvFocus(20.dp)
                .clickable { onScene((scene + 1) % RadioSceneNames.size) }.padding(horizontal = 12.dp, vertical = 7.dp),
            color = Color.White, fontSize = 12.sp)
        Text("🔊 " + AmbientNames[ambient.coerceIn(0, 3)] + "  ›",
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x99000000)).tvFocus(20.dp)
                .clickable { onAmbient((ambient + 1) % AmbientNames.size) }.padding(horizontal = 12.dp, vertical = 7.dp),
            color = Color.White, fontSize = 12.sp)
    }
}

// ---------- ortak çizim yardımcıları ----------
private fun DrawScope.tongue(bx: Float, by: Float, wk: Float, hk: Float, tipDx: Float, c0: Color, c1: Color, alpha: Float) {
    val p = Path().apply {
        moveTo(bx - wk / 2, by)
        cubicTo(bx - wk * 0.75f, by - hk * 0.35f, bx - wk * 0.15f + tipDx * 0.4f, by - hk * 0.7f, bx + tipDx, by - hk)
        cubicTo(bx + wk * 0.15f + tipDx * 0.4f, by - hk * 0.7f, bx + wk * 0.75f, by - hk * 0.35f, bx + wk / 2, by)
        close()
    }
    drawPath(p, Brush.verticalGradient(listOf(c1.copy(alpha = 0f), c1.copy(alpha = alpha * 0.7f), c0.copy(alpha = alpha)), by - hk, by), blendMode = BlendMode.Plus)
}

private fun DrawScope.windowFrame(t: Float, cols: Int, rows: Int, warm: Boolean) {
    val w = size.width; val h = size.height
    val bt = w * 0.035f
    val wood = Brush.verticalGradient(listOf(Color(0xFF2B1B12), Color(0xFF140C08)))
    drawRect(wood, Offset(0f, 0f), Size(w, bt)); drawRect(wood, Offset(0f, h - bt * 1.6f), Size(w, bt * 1.6f))
    drawRect(wood, Offset(0f, 0f), Size(bt, h)); drawRect(wood, Offset(w - bt, 0f), Size(bt, h))
    for (c in 1 until cols) drawRect(wood, Offset(w * c / cols - bt / 3, 0f), Size(bt * 0.66f, h))
    for (r in 1 until rows) drawRect(wood, Offset(0f, h * r / rows - bt / 3), Size(w, bt * 0.66f))
    drawRect(Color(0x22FFFFFF), Offset(bt, bt), Size(w - 2 * bt, 2f))
    if (warm) {
        val fl = 0.8f + 0.2f * sin(t * 7f) * sin(t * 3.1f)
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFB45A).copy(alpha = 0.4f * fl), Color.Transparent), Offset(w * 0.1f, h), w * 0.5f), w * 0.5f, Offset(w * 0.1f, h), blendMode = BlendMode.Plus)
    }
}

// ---------- 1) Şömine: ocağın içinden, harıl harıl yanan odun ateşi ----------
private fun DrawScope.fire(t: Float) {
    val w = size.width; val h = size.height
    val fl = (0.84f + 0.12f * sin(t * 9.7f) * sin(t * 5.3f + 1f) + 0.05f * sin(t * 21f)).coerceIn(0.5f, 1f)
    val cx = w / 2f; val baseY = h * 0.80f
    drawRect(Color(0xFF0C0503))
    // arka duvar tuğlaları ateşin ışığıyla aydınlanır
    val bh = h * 0.095f; val bw = w * 0.15f
    var row = 0; var y = -bh * 0.3f
    while (y < h) {
        var x = if (row % 2 == 0) 0f else -bw / 2
        while (x < w) {
            val dx = (x + bw / 2 - cx) / w; val dy = (y + bh / 2 - baseY) / h
            val d = sqrt(dx * dx + dy * dy * 1.4f)
            val light = ((1f - d * 1.5f).coerceIn(0f, 1f) * fl)
            drawRect(lerpC(Color(0xFF1B0C07), Color(0xFFB4501E), light), Offset(x + 2f, y + 2f), Size(bw - 4f, bh - 4f))
            x += bw
        }
        y += bh; row++
    }
    // ocak çerçevesi
    val pw = w * 0.07f
    drawRect(Brush.horizontalGradient(listOf(Color(0xFF2A2523), Color(0xFF0D0A09))), Offset(0f, 0f), Size(pw, h))
    drawRect(Brush.horizontalGradient(listOf(Color(0xFF0D0A09), Color(0xFF2A2523))), Offset(w - pw, 0f), Size(pw, h))
    drawRect(Color(0xFF211C1A), Offset(0f, 0f), Size(w, h * 0.05f))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2A1D16), Color(0xFF0E0A08)), baseY + h * 0.05f, h), Offset(0f, baseY + h * 0.05f), Size(w, h - (baseY + h * 0.05f)))
    // sıcak ışık
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF7A1A).copy(alpha = 0.5f * fl), Color.Transparent), Offset(cx, baseY - h * 0.12f), w * 0.55f), w * 0.55f, Offset(cx, baseY - h * 0.12f), blendMode = BlendMode.Plus)
    // kütükler
    fun log(lx: Float, ly: Float, len: Float, th: Float, ang: Float) {
        rotate(ang, Offset(lx, ly)) {
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF4A2D1A), Color(0xFF1C0F08)), ly - th / 2, ly + th / 2), Offset(lx - len / 2, ly - th / 2), Size(len, th), CornerRadius(th / 2))
            drawRoundRect(Color(0xFFFF5A10).copy(alpha = 0.45f * fl), Offset(lx - len / 2, ly), Size(len, th / 2), CornerRadius(th / 2), blendMode = BlendMode.Plus)
            drawOval(Color(0xFF6B4527), Offset(lx - len / 2 - th * 0.15f, ly - th / 2), Size(th * 0.5f, th))
        }
    }
    log(cx - w * 0.09f, baseY + h * 0.012f, w * 0.34f, h * 0.075f, 5f)
    log(cx + w * 0.10f, baseY + h * 0.012f, w * 0.34f, h * 0.075f, -6f)
    log(cx, baseY - h * 0.045f, w * 0.30f, h * 0.07f, 1.5f)
    // alev yatağı
    drawOval(Brush.radialGradient(listOf(Color(0xFFFFB347).copy(alpha = 0.7f * fl), Color.Transparent), Offset(cx, baseY - h * 0.02f), w * 0.3f), Offset(cx - w * 0.3f, baseY - h * 0.07f), Size(w * 0.6f, h * 0.12f), blendMode = BlendMode.Plus)
    // alev dilleri (3 katman)
    val n = 12
    for (k in 0 until n) {
        val u = k / (n - 1f)
        val cf = 1f - abs(u - 0.5f) * 1.25f
        val bx = cx + (u - 0.5f) * w * 0.44f
        val by = baseY - h * 0.03f
        val hk = h * (0.20f + 0.32f * cf) * (0.78f + 0.22f * sin(t * (2.6f + hs(k, 1) * 3f) + k * 2f))
        val wk = w * (0.07f + 0.05f * cf)
        val tip = sin(t * (2f + hs(k, 2) * 2f) + k) * w * 0.04f
        tongue(bx, by, wk, hk, tip, Color(0xFFFF3A00), Color(0xFFFF7A00), 0.55f * fl)
        tongue(bx, by, wk * 0.72f, hk * 0.74f, tip * 0.8f, Color(0xFFFFA000), Color(0xFFFFC400), 0.6f * fl)
        tongue(bx, by, wk * 0.42f, hk * 0.46f, tip * 0.6f, Color(0xFFFFF2B0), Color(0xFFFFE680), 0.7f * fl)
    }
    // kıvılcımlar
    for (p in 0 until 46) {
        val ph = (t * (0.25f + 0.3f * hs(p, 3)) + hs(p, 1)) % 1f
        val x = cx + (hs(p, 2) - 0.5f) * w * 0.36f + sin(t * 1.5f + p) * w * 0.04f * ph
        val yy = baseY - h * 0.08f - ph * h * 0.68f
        drawCircle(Color(0xFFFFB347).copy(alpha = (1f - ph) * (0.5f + 0.5f * sin(t * 20f + p))), 1.5f + 2.2f * hs(p, 4), Offset(x, yy), blendMode = BlendMode.Plus)
    }
}

// ---------- 2) Yağmurlu pencere: camda süzülen damlalar, bulanık şehir ışıkları ----------
private fun DrawScope.rainWindow(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0A1520), Color(0xFF14283A), Color(0xFF0B1118)), 0f, h))
    val ft = (t / 13f) % 1f
    val flash = if (ft < 0.012f) 1f else if (ft < 0.045f) 0.3f else 0f
    for (i in 0 until 38) {
        val x = hs(i, 1) * w + sin(t * 0.12f + i) * w * 0.01f
        val y = h * (0.35f + 0.55f * hs(i, 2)); val r = w * (0.02f + 0.045f * hs(i, 3))
        val c = when (i % 5) { 0 -> Color(0xFFFFC46B); 1 -> Color(0xFFFF8A5B); 2 -> Color(0xFF7FB8FF); 3 -> Color(0xFFFFE9A8); else -> Color(0xFFFF5F7A) }
        val tw = 0.6f + 0.4f * sin(t * (0.5f + hs(i, 4)) + i)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = (0.42f * tw + 0.25f * flash).coerceIn(0f, 1f)), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
    }
    if (flash > 0f) drawRect(Color(0xFFBFD8FF).copy(alpha = 0.12f * flash))
    for (i in 0 until 90) {
        val sp = 0.5f + hs(i, 3)
        val yy = ((t * sp * 0.8f + hs(i, 2)) % 1f) * (h + 30f) - 15f
        val x = hs(i, 1) * w + yy * 0.08f
        drawLine(Color(0xFFBFD8F5).copy(alpha = 0.10f + 0.12f * hs(i, 4)), Offset(x, yy), Offset(x - 3f, yy + 14f), 1.2f)
    }
    for (i in 0 until 46) {
        val x = hs(i, 11) * w; val yy = hs(i, 12) * h; val r = w * (0.003f + 0.005f * hs(i, 13))
        drawCircle(Color(0x33DFF0FF), r, Offset(x, yy)); drawCircle(Color(0x88FFFFFF), r * 0.3f, Offset(x - r * 0.3f, yy - r * 0.3f))
    }
    for (i in 0 until 24) {
        val sp = 0.03f + 0.045f * hs(i, 2)
        val ph = (t * sp + hs(i, 1)) % 1f
        val x = hs(i, 3) * w + sin(ph * 30f + i) * 2f; val yy = ph * h * 1.05f
        val r = w * (0.006f + 0.008f * hs(i, 4))
        drawLine(Color(0x22DFF0FF), Offset(x, yy - r * 8f), Offset(x, yy), r * 0.6f)
        drawOval(Brush.radialGradient(listOf(Color(0x77DFF0FF), Color(0x1ADFF0FF)), Offset(x, yy), r * 1.4f), Offset(x - r, yy - r * 1.3f), Size(r * 2f, r * 2.6f))
        drawCircle(Color(0xCCFFFFFF), r * 0.25f, Offset(x - r * 0.3f, yy - r * 0.5f))
    }
    windowFrame(t, 2, 2, true)
}

// ---------- 3) Pencereden derin vadi: gün döngüsü, sis, kuşlar ----------
private fun DrawScope.valleyWindow(t: Float) {
    val w = size.width; val h = size.height
    val ph = (t / 90f) % 1f
    val day = (0.5f + 0.5f * sin(ph * 2f * PI.toFloat() - 1.2f)).coerceIn(0f, 1f)
    val tint = (1f - abs(day - 0.45f) * 4f).coerceIn(0f, 1f)
    val top = lerpC(Color(0xFF0E1740), Color(0xFF3A7BD5), day)
    val bot = lerpC(lerpC(Color(0xFF3B2A5A), Color(0xFFBFE3FF), day), Color(0xFFFFB27A), tint * 0.7f)
    drawRect(Brush.verticalGradient(listOf(top, bot), 0f, h * 0.65f))
    val sx = w * (0.2f + 0.6f * ph); val sy = h * (0.46f - 0.26f * sin(ph * PI.toFloat()))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF1C2).copy(alpha = 0.8f), Color.Transparent), Offset(sx, sy), w * 0.25f), w * 0.25f, Offset(sx, sy), blendMode = BlendMode.Plus)
    drawCircle(Color(0xFFFFF6DD), w * 0.028f, Offset(sx, sy))
    val far = lerpC(Color(0xFF2A3560), Color(0xFF9DB7D9), day); val near = lerpC(Color(0xFF05070D), Color(0xFF16301F), day)
    for (l in 0 until 6) {
        val sh = sin(t * 0.1f) * w * 0.012f * (l + 1)
        val p = Path().apply {
            moveTo(0f, h); lineTo(0f, h * 0.5f)
            var x = 0f
            while (x <= w) {
                val yy = h * (0.40f + 0.085f * l) + sin((x + sh) / w * (2.3f + l * 0.9f) + l * 1.7f) * h * (0.055f - 0.005f * l) + sin((x + sh) / w * (7f + l) + l) * h * 0.012f
                lineTo(x, yy); x += 10f
            }
            lineTo(w, h); close()
        }
        drawPath(p, lerpC(far, near, l / 5f))
        val mx = (((t * 0.012f * (l + 1) + hs(l, 1)) % 1.5f) - 0.3f) * w
        drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f * (0.4f + day)), Color.Transparent), Offset(mx, h * (0.5f + 0.08f * l)), w * 0.45f), Offset(mx - w * 0.45f, h * (0.5f + 0.08f * l) - h * 0.03f), Size(w * 0.9f, h * 0.06f))
    }
    for (i in 0 until 3) {
        val bx = (((t * 0.035f + i * 0.31f) % 1.2f) - 0.1f) * w; val by = h * (0.24f + 0.05f * i) + sin(t + i) * h * 0.01f
        val wing = sin(t * 8f + i) * 6f
        drawLine(Color(0xFF10131C), Offset(bx - 9f, by - wing), Offset(bx, by), 2f); drawLine(Color(0xFF10131C), Offset(bx + 9f, by - wing), Offset(bx, by), 2f)
    }
    windowFrame(t, 3, 2, false)
}

// ---------- 4) Kale duvarından karlı vadi ----------
private fun DrawScope.castleSnow(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1230), Color(0xFF2B3F6B), Color(0xFF8FA4C8)), 0f, h * 0.75f))
    val mc = Offset(w * 0.76f, h * 0.17f)
    drawCircle(Brush.radialGradient(listOf(Color(0x66DDE8FF), Color.Transparent), mc, w * 0.16f), w * 0.16f, mc, blendMode = BlendMode.Plus)
    drawCircle(Color(0xFFF2F6FF), w * 0.035f, mc)
    for (i in 0 until 60) drawCircle(Color.White.copy(alpha = 0.25f + 0.4f * abs(sin(t * 0.6f + i))), 1f, Offset(hs(i, 1) * w, hs(i, 2) * h * 0.4f))
    val layers = listOf(Color(0xFF51668F) to 0.44f, Color(0xFF3A4D78) to 0.52f)
    for ((li, lc) in layers.withIndex()) {
        val p = Path().apply {
            moveTo(0f, h); lineTo(0f, h * lc.second)
            var x = 0f
            while (x <= w) { lineTo(x, h * (lc.second - 0.07f * abs(sin(x / w * (3f + li * 2f) + li))) - sin(x / w * 17f) * h * 0.006f); x += 10f }
            lineTo(w, h); close()
        }
        drawPath(p, lc.first)
        drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), h * (lc.second - 0.1f), h * (lc.second + 0.03f)))
    }
    drawRect(Color(0xFF0D1B2A), Offset(0f, h * 0.62f), Size(w, h * 0.2f))
    for (i in 0 until 70) {
        val x = (i + hs(i, 1)) / 70f * w; val th = h * (0.05f + 0.05f * hs(i, 2)); val yb = h * (0.64f + 0.04f * hs(i, 3))
        val tp = Path().apply { moveTo(x - th * 0.28f, yb); lineTo(x, yb - th); lineTo(x + th * 0.28f, yb); close() }
        drawPath(tp, Color(0xFF0A1623)); drawPath(Path().apply { moveTo(x - th * 0.12f, yb - th * 0.7f); lineTo(x, yb - th); lineTo(x + th * 0.12f, yb - th * 0.7f); close() }, Color(0xFFDDE8F5).copy(alpha = 0.85f))
    }
    for (i in 0 until 12) drawCircle(Color(0xFFFFC46B).copy(alpha = 0.5f + 0.4f * sin(t * (0.8f + hs(i, 5)) + i)), 2.2f, Offset(w * (0.1f + 0.8f * hs(i, 6)), h * (0.66f + 0.05f * hs(i, 7))))
    drawOval(Brush.radialGradient(listOf(Color(0x44FFFFFF), Color.Transparent), Offset(w * ((t * 0.01f) % 1f), h * 0.6f), w * 0.5f), Offset(w * ((t * 0.01f) % 1f) - w * 0.5f, h * 0.57f), Size(w, h * 0.07f))
    // kale duvarı ve mazgallar
    val y0 = h * 0.80f; val mh = h * 0.10f; val mw = w * 0.13f; val gap = w * 0.075f
    drawRect(Brush.verticalGradient(listOf(Color(0xFF454C5E), Color(0xFF1E222D)), y0, h), Offset(0f, y0), Size(w, h - y0))
    var xx = w * 0.02f
    while (xx < w) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF4B5367), Color(0xFF2A2F3C)), y0 - mh, y0), Offset(xx, y0 - mh), Size(mw, mh))
        drawRoundRect(Color(0xFFF4F8FF), Offset(xx - 3f, y0 - mh - 7f), Size(mw + 6f, 12f), CornerRadius(6f))
        xx += mw + gap
    }
    drawRoundRect(Color(0xFFF4F8FF), Offset(0f, y0 - 4f), Size(w, 9f), CornerRadius(5f))
    var by = y0 + h * 0.035f; var rr = 0
    while (by < h) { var bx = if (rr % 2 == 0) 0f else -w * 0.05f; while (bx < w) { drawRect(Color(0x22000000), Offset(bx, by), Size(w * 0.1f - 2f, h * 0.035f - 2f), style = Stroke(1.2f)); bx += w * 0.1f }; by += h * 0.035f; rr++ }
    // meşale
    val tx = w * 0.06f + mw / 2; val ty = y0 - mh * 0.2f
    val fl = 0.8f + 0.2f * sin(t * 9f) * sin(t * 4.1f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A3C).copy(alpha = 0.5f * fl), Color.Transparent), Offset(tx, ty - h * 0.05f), w * 0.2f), w * 0.2f, Offset(tx, ty - h * 0.05f), blendMode = BlendMode.Plus)
    drawRect(Color(0xFF3A2414), Offset(tx - 3f, ty - h * 0.02f), Size(6f, h * 0.05f))
    for (k in 0 until 3) tongue(tx, ty - h * 0.02f, w * (0.018f - 0.004f * k), h * (0.06f - 0.015f * k) * fl, sin(t * 5f + k) * 3f, if (k == 0) Color(0xFFFF4A00) else if (k == 1) Color(0xFFFFA000) else Color(0xFFFFF2B0), if (k == 0) Color(0xFFFF8A00) else if (k == 1) Color(0xFFFFC400) else Color(0xFFFFE680), 0.8f)
    // kar yağışı
    val cnt = listOf(46, 30, 18); val sz = listOf(1.3f, 2.4f, 4.2f); val spd = listOf(0.05f, 0.09f, 0.15f)
    for (L in 0 until 3) for (i in 0 until cnt[L]) {
        val yy = ((t * spd[L] + hs(i + L * 100, 2)) % 1f) * h
        val x = ((hs(i + L * 100, 1) * w + sin(t * 0.7f + i) * 18f * (L + 1) + t * 12f * (L + 1)) % w + w) % w
        drawCircle(Color.White.copy(alpha = 0.5f + 0.15f * L), sz[L], Offset(x, yy))
    }
}

// ---------- 5) Şelale ----------
private fun DrawScope.waterfall(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1F1A), Color(0xFF12372F), Color(0xFF0A1A17)), 0f, h))
    for (r in 0 until 3) {
        val a = 0.05f + 0.03f * sin(t * 0.5f + r)
        val p = Path().apply { moveTo(w * (0.1f + 0.25f * r), 0f); lineTo(w * (0.18f + 0.25f * r), 0f); lineTo(w * (0.5f + 0.25f * r), h * 0.8f); lineTo(w * (0.35f + 0.25f * r), h * 0.8f); close() }
        drawPath(p, Color(0xFFFFF6C8).copy(alpha = a), blendMode = BlendMode.Plus)
    }
    val topY = h * 0.14f; val poolY = h * 0.80f; val fx0 = w * 0.37f; val fx1 = w * 0.63f
    val lc = Path().apply { moveTo(0f, 0f); lineTo(fx0 - w * 0.03f, 0f); lineTo(fx0 - w * 0.01f, h * 0.30f); lineTo(fx0 - w * 0.05f, h * 0.55f); lineTo(fx0 - w * 0.02f, poolY); lineTo(0f, poolY); close() }
    val rc = Path().apply { moveTo(w, 0f); lineTo(fx1 + w * 0.03f, 0f); lineTo(fx1 + w * 0.01f, h * 0.28f); lineTo(fx1 + w * 0.05f, h * 0.52f); lineTo(fx1 + w * 0.02f, poolY); lineTo(w, poolY); close() }
    drawPath(lc, Brush.horizontalGradient(listOf(Color(0xFF0C1411), Color(0xFF26372F)), 0f, fx0)); drawPath(rc, Brush.horizontalGradient(listOf(Color(0xFF26372F), Color(0xFF0C1411)), fx1, w))
    for (i in 0 until 16) { val xl = hs(i, 1) * (fx0 - w * 0.02f); drawCircle(Color(0xFF1E5A3A).copy(alpha = 0.85f), w * (0.03f + 0.04f * hs(i, 2)), Offset(xl, h * (0.02f + 0.5f * hs(i, 3)))); val xr = fx1 + w * 0.02f + hs(i, 4) * (w - fx1); drawCircle(Color(0xFF1E5A3A).copy(alpha = 0.85f), w * (0.03f + 0.04f * hs(i, 5)), Offset(xr, h * (0.02f + 0.5f * hs(i, 6)))) }
    drawRect(Brush.horizontalGradient(listOf(Color(0xFF7FB6C9), Color(0xFFEAF6FA), Color(0xFF9CCADB)), fx0, fx1), Offset(fx0, topY), Size(fx1 - fx0, poolY - topY), alpha = 0.78f)
    for (i in 0 until 90) {
        val x = fx0 + hs(i, 1) * (fx1 - fx0); val sp = 0.5f + hs(i, 2) * 0.8f
        val yy = ((t * sp + hs(i, 3)) % 1f) * (poolY - topY) + topY; val len = h * (0.04f + 0.06f * hs(i, 4))
        drawLine(Color.White.copy(alpha = 0.25f + 0.4f * hs(i, 5)), Offset(x, yy), Offset(x, minOf(yy + len, poolY)), 1.6f)
    }
    drawRect(Color(0xFF8CBAC9).copy(alpha = 0.35f), Offset(fx0, topY), Size(fx1 - fx0, h * 0.02f))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1B5A66), Color(0xFF0A2229)), poolY, h), Offset(0f, poolY), Size(w, h - poolY))
    for (k in 0 until 4) { val ph = (t * 0.4f + k * 0.25f) % 1f; drawOval(Color.White.copy(alpha = (1f - ph) * 0.45f), Offset(w * 0.5f - ph * w * 0.28f, poolY + h * 0.02f * (1f + k * 0.4f) - ph * h * 0.01f), Size(ph * w * 0.56f, ph * h * 0.05f), style = Stroke(1.6f)) }
    for (i in 0 until 16) {
        val ph = (t * 0.12f + hs(i, 1)) % 1f
        val x = w * 0.5f + (hs(i, 2) - 0.5f) * w * 0.5f + sin(t * 0.8f + i) * w * 0.02f; val yy = poolY - ph * h * 0.22f; val r = w * (0.05f + 0.09f * ph)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f * (1f - ph)), Color.Transparent), Offset(x, yy), r), r, Offset(x, yy))
    }
}

// ---------- mevcut sahneler ----------
private fun DrawScope.stars(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF020615), Color(0xFF0B1636), Color(0xFF1A2A55)), 0f, h))
    for (i in 0 until 140) {
        val tw = 0.35f + 0.65f * abs(sin(t * (0.5f + hs(i, 3)) + i))
        drawCircle(Color.White.copy(alpha = tw), 0.8f + hs(i, 4) * 2.2f, Offset(hs(i, 1) * w, hs(i, 2) * h * 0.85f))
    }
    val mc = Offset(w * 0.8f, h * 0.2f)
    drawCircle(Brush.radialGradient(listOf(Color(0x55FFF3C0), Color.Transparent), mc, w * 0.14f), w * 0.14f, mc)
    drawCircle(Color(0xFFFFF4D0), w * 0.045f, mc)
    val ph = (t / 7f) % 1f
    if (ph < 0.18f) {
        val k = ph / 0.18f
        val s = Offset(w * (0.1f + 0.5f * k), h * (0.05f + 0.3f * k))
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), Offset(s.x - w * 0.12f, s.y - h * 0.07f), s), Offset(s.x - w * 0.12f, s.y - h * 0.07f), s, 3f)
    }
    val p = Path().apply {
        moveTo(0f, h); lineTo(0f, h * 0.86f)
        var x = 0f
        while (x <= w) { lineTo(x, h * (0.86f - 0.05f * sin(x / w * 5f) - 0.03f * sin(x / w * 11f))); x += 12f }
        lineTo(w, h); close()
    }
    drawPath(p, Color(0xFF050912))
}

private fun DrawScope.waves(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1D1B4F), Color(0xFFB4457A), Color(0xFFFFA45B)), 0f, h * 0.62f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE6A8), Color.Transparent), Offset(w * 0.5f, h * 0.5f), w * 0.22f), w * 0.22f, Offset(w * 0.5f, h * 0.5f))
    val cols = listOf(Color(0xFF1B4D8F), Color(0xFF163C78), Color(0xFF0F2C5E), Color(0xFF0A1F45))
    for (l in cols.indices) {
        val y0 = h * (0.58f + 0.1f * l)
        val p = Path().apply {
            moveTo(0f, h); lineTo(0f, y0)
            var x = 0f
            while (x <= w) { lineTo(x, y0 + sin(x / w * (6f + l * 2f) + t * (0.8f + l * 0.3f) + l) * h * 0.022f); x += 10f }
            lineTo(w, h); close()
        }
        drawPath(p, cols[l])
    }
}

private fun DrawScope.equalizer(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0620), Color(0xFF150A33)), 0f, h))
    val n = 32; val gap = w * 0.008f; val bw = (w - gap * (n + 1)) / n; val base = h * 0.72f
    for (i in 0 until n) {
        val v = (0.25f + 0.75f * abs(sin(t * (1.3f + hs(i, 1) * 1.6f) + i * 0.7f) * sin(t * 0.7f + i * 0.31f + hs(i, 2) * 6f)))
        val bh = v * h * 0.55f; val x = gap + i * (bw + gap)
        val br = Brush.verticalGradient(listOf(Color(0xFFFF2E93), Color(0xFF7A5CFF), Color(0xFF2BD9FF)), base - bh, base)
        drawRoundRect(br, Offset(x, base - bh), Size(bw, bh), CornerRadius(bw / 3))
        drawRoundRect(Color(0x22FFFFFF), Offset(x, base + 4f), Size(bw, bh * 0.35f), CornerRadius(bw / 3))
    }
}

private fun DrawScope.aurora(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF020712), Color(0xFF07182B)), 0f, h))
    for (i in 0 until 70) drawCircle(Color.White.copy(alpha = 0.3f + 0.5f * abs(sin(t * 0.6f + i))), 1.2f, Offset(hs(i, 1) * w, hs(i, 2) * h * 0.6f))
    val cols = listOf(Color(0xFF38FFB0), Color(0xFF3AA0FF), Color(0xFFB45CFF))
    for (b in cols.indices) {
        val p = Path()
        val y0 = h * (0.28f + 0.07f * b)
        p.moveTo(0f, y0)
        var x = 0f
        while (x <= w) { p.lineTo(x, y0 + sin(x / w * 4f + t * (0.45f + 0.15f * b) + b * 2f) * h * 0.08f); x += 10f }
        p.lineTo(w, y0 + h * 0.35f)
        x = w
        while (x >= 0f) { p.lineTo(x, y0 + h * 0.35f + sin(x / w * 3f + t * 0.4f + b) * h * 0.05f); x -= 10f }
        p.close()
        drawPath(p, Brush.verticalGradient(listOf(cols[b].copy(alpha = 0.55f), Color.Transparent), y0 - h * 0.08f, y0 + h * 0.4f))
    }
}
