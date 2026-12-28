@file:Suppress("UNUSED_PARAMETER")

package android.content.pm

import android.content.ComponentName

object PackageManager {
    const val COMPONENT_ENABLED_STATE_ENABLED = 1
    const val COMPONENT_ENABLED_STATE_DISABLED = 2
    const val DONT_KILL_APP = 1
    fun hasSystemFeature(name: String): Boolean = false
    fun setComponentEnabledSetting(c: ComponentName, state: Int, flags: Int) {
        if (state == COMPONENT_ENABLED_STATE_ENABLED) c.cls.substringAfter(".Icon").toIntOrNull()?.let { com.akay.tv.desktop.Desk.appIcon = it }
    }
}

object ActivityInfo {
    const val SCREEN_ORIENTATION_UNSPECIFIED = -1
    const val SCREEN_ORIENTATION_PORTRAIT = 1
    const val SCREEN_ORIENTATION_SENSOR_LANDSCAPE = 6
}
