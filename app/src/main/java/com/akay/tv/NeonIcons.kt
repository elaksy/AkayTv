package com.akay.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** İkon kimlikleri */
object Ic { const val HOME = 0; const val LIVE = 1; const val MOVIE = 2; const val SERIES = 3; const val RADIO = 4; const val SETTINGS = 5; const val ADDON = 6 }

val IconSetNames = listOf("Neon çizgi", "Neon dolu", "Duotone", "Cam karo", "Emoji")
private val Emojis = listOf("🏠", "📺", "🎬", "🎞", "📻", "⚙", "🧩")

private fun rr(x: Float, y: Float, w: Float, h: Float, r: Float) = Path().apply { addRoundRect(RoundRect(Rect(x, y, x + w, y + h), CornerRadius(r, r))) }
private fun circ(cx: Float, cy: Float, r: Float) = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
private fun poly(vararg p: Float, close: Boolean = false) = Path().apply {
    moveTo(p[0], p[1]); var i = 2; while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }; if (close) close()
}

/** 24x24 ızgarada çizilmiş yollar: (çizgiler, doldurulabilir gövde) */
private fun shapes(kind: Int): Pair<List<Path>, List<Path>> = when (kind) {
    Ic.HOME -> listOf(poly(3f, 11f, 12f, 3.5f, 21f, 11f), poly(5.5f, 9.5f, 5.5f, 20f, 18.5f, 20f, 18.5f, 9.5f), poly(10f, 20f, 10f, 14f, 14f, 14f, 14f, 20f)) to
        listOf(poly(5.5f, 9.5f, 12f, 4.5f, 18.5f, 9.5f, 18.5f, 20f, 5.5f, 20f, close = true))
    Ic.LIVE -> listOf(rr(3f, 7f, 18f, 12f, 3f), poly(8f, 3f, 12f, 7f, 16f, 3f), poly(9f, 21.5f, 15f, 21.5f), circ(12f, 13f, 2f)) to listOf(rr(3f, 7f, 18f, 12f, 3f))
    Ic.MOVIE -> listOf(rr(3f, 8.5f, 18f, 11.5f, 2.5f), poly(3f, 8.5f, 5f, 4f, 21f, 4f, 19f, 8.5f), poly(8.5f, 4f, 6.5f, 8.5f), poly(14f, 4f, 12f, 8.5f), poly(10.5f, 12f, 15.5f, 14.3f, 10.5f, 16.6f, close = true)) to listOf(rr(3f, 8.5f, 18f, 11.5f, 2.5f))
    Ic.SERIES -> listOf(rr(3f, 6f, 18f, 11f, 2.5f), poly(6.5f, 20f, 17.5f, 20f), poly(9f, 3f, 15f, 3f), poly(10.5f, 9f, 14.5f, 11.5f, 10.5f, 14f, close = true)) to listOf(rr(3f, 6f, 18f, 11f, 2.5f))
    Ic.RADIO -> listOf(rr(3f, 9f, 18f, 11f, 3f), poly(7f, 9f, 17f, 3.5f), circ(9f, 14.5f, 2.6f), poly(14.5f, 12.5f, 18f, 12.5f), poly(14.5f, 16.5f, 18f, 16.5f)) to listOf(rr(3f, 9f, 18f, 11f, 3f))
    Ic.ADDON -> listOf(rr(4f, 4f, 7f, 7f, 2f), rr(13f, 4f, 7f, 7f, 2f), rr(4f, 13f, 7f, 7f, 2f), poly(16.5f, 13f, 16.5f, 20f), poly(13f, 16.5f, 20f, 16.5f)) to listOf(rr(4f, 4f, 7f, 7f, 2f), rr(13f, 4f, 7f, 7f, 2f), rr(4f, 13f, 7f, 7f, 2f))
    else -> listOf(poly(4f, 6f, 20f, 6f), circ(9f, 6f, 2.2f), poly(4f, 12f, 20f, 12f), circ(15f, 12f, 2.2f), poly(4f, 18f, 20f, 18f), circ(8f, 18f, 2.2f)) to listOf(circ(9f, 6f, 2.2f), circ(15f, 12f, 2.2f), circ(8f, 18f, 2.2f))
}

/**
 * Neon ikon. style: 0 çizgi, 1 dolu, 2 duotone, 3 cam karo, 4 emoji.
 * selected=true iken (gradyan zeminde) koyu, düz çizgi kullanılır.
 */
@Composable
fun NeonIcon(kind: Int, style: Int, size: Dp = 24.dp, selected: Boolean = false) {
    if (style >= 4) { Text(Emojis[kind], fontSize = (size.value * 0.78f).sp); return }
    val a = Violet; val b = Pink
    val tile = style == 3 && !selected
    Box(
        Modifier.size(size).then(if (tile) Modifier.clip(RoundedCornerShape(size * 0.3f)).background(Brush.linearGradient(listOf(a.copy(alpha = 0.28f), b.copy(alpha = 0.12f)))) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(if (tile) size * 0.72f else size)) {
            val (lines, fills) = shapes(kind)
            val s = this.size.minDimension / 24f
            val core = if (selected) Ink else Color.White
            val brush = Brush.linearGradient(listOf(a, b), Offset.Zero, Offset(24f, 24f))
            scale(s, pivot = Offset.Zero) {
                fun stroke(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
                if (!selected) {
                    if (style == 1) fills.forEach { drawPath(it, a.copy(alpha = 0.30f)) }
                    if (style == 2) fills.forEach { drawPath(it, brush, alpha = 0.40f) }
                    // neon parlama: geniş ve saydam çizgiler
                    lines.forEach { drawPath(it, a.copy(alpha = 0.10f), style = stroke(6.5f)) }
                    lines.forEach { drawPath(it, a.copy(alpha = 0.22f), style = stroke(4.2f)) }
                    lines.forEach { if (style == 2) drawPath(it, brush, style = stroke(2.3f)) else drawPath(it, a, style = stroke(2.6f)) }
                }
                lines.forEach { drawPath(it, if (selected) Ink else core.copy(alpha = 0.92f), style = stroke(if (selected) 2.1f else 1.2f)) }
            }
        }
    }
}
