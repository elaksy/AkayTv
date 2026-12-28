package android.os

object Build {
    object VERSION {
        const val SDK_INT = 34
        val RELEASE: String = System.getProperty("os.version") ?: ""
    }
    val MANUFACTURER: String = System.getProperty("os.name") ?: "Windows"
    val MODEL: String = "PC"
    val SUPPORTED_ABIS: Array<String> = arrayOf(System.getProperty("os.arch") ?: "amd64")
}

class BatteryManager {
    fun getIntProperty(id: Int): Int = 100
    companion object {
        const val BATTERY_PROPERTY_CAPACITY = 4
        const val EXTRA_STATUS = "status"
        const val BATTERY_STATUS_CHARGING = 2
        const val BATTERY_STATUS_FULL = 5
    }
}

class PowerManager { val isPowerSaveMode: Boolean get() = false }

class Bundle
