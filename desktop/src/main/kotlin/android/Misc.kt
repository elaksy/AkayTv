@file:Suppress("UNUSED_PARAMETER")

package android.widget

class Toast private constructor(private val text: String, private val length: Int) {
    fun show() = com.akay.tv.desktop.Desk.toast(text, length == LENGTH_LONG)
    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1
        fun makeText(ctx: android.content.Context, text: CharSequence, length: Int) = Toast(text.toString(), length)
    }
}
