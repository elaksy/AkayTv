@file:Suppress("UNUSED_PARAMETER")

package androidx.core.view

import android.app.Window
import android.view.View

class WindowInsetsControllerCompat {
    var systemBarsBehavior = 0
    fun hide(types: Int) {}
    fun show(types: Int) {}
    companion object { const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2 }
}
object WindowCompat { fun getInsetsController(w: Window, v: View) = WindowInsetsControllerCompat() }
object WindowInsetsCompat { object Type { fun systemBars() = 7 } }
