package android.view

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Compose içine gömülen "görünüm": Windows'ta her biri kendini Compose ile çizer. */
abstract class View(val context: android.content.Context?) {
    var keepScreenOn: Boolean = false
        set(v) { field = v; com.akay.tv.desktop.Desk.keepAwake(v) }
    @Composable open fun Draw(modifier: Modifier, tick: Int) {}
}

class RootView : View(null)

object KeyEvent {
    // Masaüstünde tuş kodları AWT kodlarıdır
    const val KEYCODE_0 = java.awt.event.KeyEvent.VK_0
    const val KEYCODE_9 = java.awt.event.KeyEvent.VK_9
}
