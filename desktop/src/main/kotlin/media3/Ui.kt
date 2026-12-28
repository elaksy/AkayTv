@file:Suppress("UNUSED_PARAMETER")

package androidx.media3.ui

import android.content.Context
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.media3.common.Player
import com.akay.tv.desktop.Desk
import com.akay.tv.desktop.VlcPlayer
import org.jetbrains.skia.Rect

object AspectRatioFrameLayout {
    const val RESIZE_MODE_FIT = 0
    const val RESIZE_MODE_FILL = 3
    const val RESIZE_MODE_ZOOM = 4
}

class CaptionStyleCompat(val fg: Int, val bg: Int, val window: Int, val edge: Int, val edgeColor: Int, val typeface: Any?) {
    companion object { const val EDGE_TYPE_OUTLINE = 1 }
}

/** Altyazıyı VLC çizer; boyut ve renk, oynatıcı oluşturulurken ayarlardan verilir. */
class SubtitleView {
    fun setFractionalTextSize(f: Float) {}
    fun setStyle(s: CaptionStyleCompat) {}
    companion object { const val DEFAULT_TEXT_SIZE_FRACTION = 0.0533f }
}

class PlayerView(context: Context) : View(context) {
    var useController = false
    var player by mutableStateOf<Player?>(null)
    var resizeMode by mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    val subtitleView: SubtitleView? = SubtitleView()
    fun setShowBuffering(mode: Int) {}

    @Composable
    override fun Draw(modifier: Modifier, tick: Int) {
        Box(modifier) {
            Canvas(Modifier.fillMaxSize().clipToBounds()) {
                val img = (player as? VlcPlayer)?.frame ?: return@Canvas
                val iw = img.width.toFloat(); val ih = img.height.toFloat()
                if (iw <= 0f || ih <= 0f) return@Canvas
                var w = size.width; var h = size.height
                if (resizeMode != AspectRatioFrameLayout.RESIZE_MODE_FILL) {
                    val fit = minOf(size.width / iw, size.height / ih)
                    val zoom = maxOf(size.width / iw, size.height / ih)
                    val k = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) zoom else fit
                    w = iw * k; h = ih * k
                }
                val x = (size.width - w) / 2f; val y = (size.height - h) / 2f
                drawIntoCanvas { it.nativeCanvas.drawImageRect(img, Rect.makeXYWH(x, y, w, h)) }
            }
            // Sol tarafta dikey sürükleme: parlaklık
            val dim = ((1f - Desk.brightness) * 0.85f).coerceIn(0f, 0.85f)
            if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        }
    }

    companion object { const val SHOW_BUFFERING_NEVER = 0 }
}
