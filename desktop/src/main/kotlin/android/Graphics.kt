package android.graphics

object Color {
    const val BLACK = -0x1000000
    const val WHITE = -1
    const val YELLOW = -0x100
    const val TRANSPARENT = 0
    fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b
}
