package com.akay.tv

/** Yükleme sürelerini ölçer (yalnızca bellek; kişisel veri tutmaz). Ayarlar > Veri bölümünde gösterilir. */
object Perf {
    private val rows = java.util.Collections.synchronizedList(mutableListOf<String>())
    fun clear() = rows.clear()
    fun add(s: String) { rows.add(s); if (rows.size > 40) rows.removeAt(0) }
    fun lines(): List<String> = synchronized(rows) { rows.toList() }
    inline fun <T> time(label: String, block: () -> T): T {
        val t0 = System.nanoTime()
        try { return block() } finally { add("$label: ${(System.nanoTime() - t0) / 1_000_000} ms") }
    }
}
