package com.akay.tv

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Tüm kullanıcı ayarları. Değerler Compose'da okunduğunda arayüz otomatik güncellenir. */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("akay_prefs", Context.MODE_PRIVATE)
    private val m = mutableStateMapOf<String, String>().also { mm -> sp.all.forEach { (k, v) -> mm[k] = v.toString() } }

    fun str(k: String, d: String = ""): String = m[k] ?: d
    fun bool(k: String, d: Boolean): Boolean = m[k]?.toBooleanStrictOrNull() ?: d
    fun int(k: String, d: Int): Int = m[k]?.toIntOrNull() ?: d
    fun set(k: String, v: Any) { m[k] = v.toString(); sp.edit().putString(k, v.toString()).apply() }
    fun resetAll() { m.clear(); sp.edit().clear().apply() }

    fun csv(k: String): Set<String> = str(k).split(',').filter { it.isNotEmpty() }.toSet()
    fun toggleCsv(k: String, id: String) {
        val cur = csv(k)
        set(k, (if (id in cur) cur - id else cur + id).joinToString(","))
    }
}

val LocalPrefs = compositionLocalOf<Prefs> { error("Prefs yok") }

class Accent(val name: String, val a: Color, val b: Color)

val Accents = listOf(
    Accent("Mor-pembe", Color(0xFF8B7CFF), Color(0xFFFF7AC6)),
    Accent("Kızıl neon", Color(0xFFFF3B5C), Color(0xFFFF8A3D)),
    Accent("Okyanus", Color(0xFF3DA9FF), Color(0xFF38E1C6)),
    Accent("Zümrüt", Color(0xFF2ECC71), Color(0xFFA8E063)),
    Accent("Altın", Color(0xFFFFC857), Color(0xFFFF9F43)),
    Accent("Gül", Color(0xFFFF5FA2), Color(0xFFC77DFF)),
    Accent("Turkuaz", Color(0xFF22D3EE), Color(0xFF6EE7B7))
)

object Theme { var idx by mutableIntStateOf(0) }

/** Düşük güç durumu: kullanıcı ayarı, pil seviyesi veya sistemin pil tasarrufu moduna göre animasyonlar kısılır. */
object Power {
    var low by androidx.compose.runtime.mutableStateOf(false)
    fun refresh(ctx: Context, pf: Prefs) {
        try {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
            val pct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val st = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL
            val saver = (ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode
            low = pf.bool("lowPower", false) || (pf.bool("autoLow", true) && ((pct in 1..20 && !charging) || saver))
        } catch (e: Throwable) { low = pf.bool("lowPower", false) }
    }
    fun animOn(pf: Prefs) = !low && pf.bool("neonAnim", true)
}
