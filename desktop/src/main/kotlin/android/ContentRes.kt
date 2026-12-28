package android.content.res

object Resources { val configuration: Configuration get() = com.akay.tv.desktop.Desk.configuration }

class Configuration(val screenWidthDp: Int = 1280, val screenHeightDp: Int = 720) {
    val orientation: Int get() = if (screenWidthDp >= screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT
    companion object {
        const val ORIENTATION_PORTRAIT = 1
        const val ORIENTATION_LANDSCAPE = 2
        const val UI_MODE_TYPE_TELEVISION = 4
    }
}
