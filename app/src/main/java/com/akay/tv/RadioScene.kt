package com.akay.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

val RadioSceneNames = listOf("🔥 Şömine", "🌌 Yıldızlı gece", "🌧 Yağmur", "🌊 Dalgalar", "🎚 Ekolayzer", "✨ Aurora", "🔄 Sırayla")

private fun hs(i: Int, k: Int): Float { val x = sin(i * 12.9898f + k * 78.233f) * 43758.547f; return x - floor(x) }

/** Radyo (yalnızca ses) çalarken video yerine gösterilen hareketli sahneler. */
@Composable
fun RadioScene(title: String, scene: Int, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { t = it / 1_000_000_000f }
            if (Power.low) kotlinx.coroutines.delay(90)
        }
    }
    val sc = if (scene >= RadioSceneNames.lastIndex) ((t / 45f).toInt() % (RadioSceneNames.size - 1)) else scene
    Box(modifier.background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) {
            when (sc) {
                0 -> fire(t)
                1 -> stars(t)
                2 -> rain(t)
                3 -> waves(t)
                4 -> equalizer(t)
                else -> aurora(t)
            }
        }
        Text(title, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
    }
}

@Composable
fun RadioSceneChip(scene: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Text("🎨 " + RadioSceneNames[scene.coerceIn(0, RadioSceneNames.lastIndex)] + "  ›",
        modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x99000000)).tvFocus(20.dp)
            .clickable { onChange((scene + 1) % RadioSceneNames.size) }.padding(horizontal = 14.dp, vertical = 7.dp),
        color = Color.White, fontSize = 13.sp)
}

private fun DrawScope.fire(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0503), Color(0xFF1E0B04), Color(0xFF3A1406)), 0f, h))
    val cx = w / 2f; val base = h * 0.86f
    // Sıcak ışık
    drawCircle(Brush.radialGradient(listOf(Color(0x66FF7A1A), Color.Transparent), Offset(cx, base - h * 0.15f), w * 0.55f), w * 0.55f, Offset(cx, base - h * 0.15f))
    // Odunlar
    val lw = w * 0.34f; val lh = h * 0.05f
    rotate(8f, Offset(cx, base)) { drawRoundRect(Color(0xFF3B2314), Offset(cx - lw / 2, base - lh / 2), Size(lw, lh), androidx.compose.ui.geometry.CornerRadius(lh / 2)) }
    rotate(-8f, Offset(cx, base)) { drawRoundRect(Color(0xFF4A2C18), Offset(cx - lw / 2, base - lh / 2), Size(lw, lh), androidx.compose.ui.geometry.CornerRadius(lh / 2)) }
    drawOval(Brush.radialGradient(listOf(Color(0xFFFF9A1F), Color.Transparent), Offset(cx, base), lw * 0.6f), Offset(cx - lw * 0.6f, base - lh), Size(lw * 1.2f, lh * 2f))
    // Alevler: ince, yukarı doğru daralan dil şeklinde parçacıklar
    for (p in 0 until 160) {
        val ph = (t * 0.7f + hs(p, 1)) % 1f
        val spread = (hs(p, 2) - 0.5f) * w * 0.16f * (1f - ph)
        val x = cx + spread + sin(t * 3.1f + p * 1.9f) * w * 0.018f * ph
        val y = base - lh * 0.5f - ph * h * 0.36f
        val r = (1f - ph) * w * 0.030f + w * 0.003f
        val col = when {
            ph < 0.2f -> Color(0xFFFFF1A8)
            ph < 0.5f -> Color(0xFFFFA21F)
            else -> Color(0xFFD9360C)
        }
        drawCircle(col.copy(alpha = (1f - ph) * 0.22f), r, Offset(x, y))
    }
    // Kıvılcımlar
    for (p in 0 until 28) {
        val ph = (t * 0.28f + hs(p, 5)) % 1f
        val x = cx + (hs(p, 6) - 0.5f) * w * 0.3f + sin(t * 1.3f + p) * w * 0.05f * ph
        val y = base - ph * h * 0.8f
        drawCircle(Color(0xFFFFC04D).copy(alpha = (1f - ph) * 0.9f), w * 0.004f + 1.5f, Offset(x, y))
    }
}

private fun DrawScope.stars(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF020615), Color(0xFF0B1636), Color(0xFF1A2A55)), 0f, h))
    for (i in 0 until 140) {
        val tw = 0.35f + 0.65f * abs(sin(t * (0.5f + hs(i, 3)) + i))
        drawCircle(Color.White.copy(alpha = tw), 0.8f + hs(i, 4) * 2.2f, Offset(hs(i, 1) * w, hs(i, 2) * h * 0.85f))
    }
    // Ay
    val mc = Offset(w * 0.8f, h * 0.2f)
    drawCircle(Brush.radialGradient(listOf(Color(0x55FFF3C0), Color.Transparent), mc, w * 0.14f), w * 0.14f, mc)
    drawCircle(Color(0xFFFFF4D0), w * 0.045f, mc)
    // Kayan yıldız
    val ph = (t / 7f) % 1f
    if (ph < 0.18f) {
        val k = ph / 0.18f
        val s = Offset(w * (0.1f + 0.5f * k), h * (0.05f + 0.3f * k))
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), Offset(s.x - w * 0.12f, s.y - h * 0.07f), s), Offset(s.x - w * 0.12f, s.y - h * 0.07f), s, 3f)
    }
    // Tepeler
    val p = Path().apply {
        moveTo(0f, h); lineTo(0f, h * 0.86f)
        var x = 0f
        while (x <= w) { lineTo(x, h * (0.86f - 0.05f * sin(x / w * 5f) - 0.03f * sin(x / w * 11f))); x += 12f }
        lineTo(w, h); close()
    }
    drawPath(p, Color(0xFF050912))
}

private fun DrawScope.rain(t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0A0F18), Color(0xFF1B2A3A)), 0f, h))
    val flash = (t / 11f) % 1f
    if (flash < 0.02f) drawRect(Color(0x33CFE3FF))
    for (i in 0 until 160) {
        val sp = 0.6f + hs(i, 3) * 0.9f
        val y = ((t * sp * 0.9f + hs(i, 2)) % 1f) * (h + 40f) - 20f
        val x = hs(i, 1) * w + y * 0.12f
        drawLine(Color(0xFFBFD8F5).copy(alpha = 0.25f + 0.35f * hs(i, 4)), Offset(x, y), Offset(x - 5f, y + 16f + 14f * sp), 1.6f)
    }
    for (i in 0 until 18) {
        val ph = (t * 0.8f + hs(i, 9)) % 1f
        val rx = hs(i, 7) * w; val ry = h * (0.82f + 0.15f * hs(i, 8))
        drawOval(Color(0xFFBFD8F5).copy(alpha = (1f - ph) * 0.35f), Offset(rx - ph * 26f, ry - ph * 6f), Size(ph * 52f, ph * 12f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
    }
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
        drawRoundRect(br, Offset(x, base - bh), Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(bw / 3))
        drawRoundRect(Color(0x22FFFFFF), Offset(x, base + 4f), Size(bw, bh * 0.35f), androidx.compose.ui.geometry.CornerRadius(bw / 3))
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
