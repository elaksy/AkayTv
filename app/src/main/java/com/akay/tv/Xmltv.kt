package com.akay.tv

import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

/**
 * XMLTV TV rehberi: M3U listesinin başındaki url-tvg / x-tvg-url adresinden okunur.
 * Yalnızca şimdi ve yakın saatlerdeki programlar bellekte tutulur. Dosya 6 saat önbellekte kalır.
 */
object Xmltv {
    /** Rehber yüklenince artar; ekranlar bunu okuyarak kendini yeniler. */
    var version by mutableIntStateOf(0)
        private set

    private val urls = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var byId: Map<String, List<Epg>> = emptyMap()
    @Volatile private var byName: Map<String, String> = emptyMap()
    @Volatile private var icons: Map<String, String> = emptyMap()
    @Volatile private var extra: List<String> = emptyList()
    private fun all(): List<String> = (urls.toList() + extra).distinct()

    /** Kullanıcının Ayarlar'a yazdığı ek rehber adresleri (satır, boşluk veya virgülle ayrılmış). */
    fun setExtra(text: String) {
        val l = text.split(Regex("[\\s,]+")).filter { it.startsWith("http") }
        if (l == extra) return
        extra = l; lastLoad = 0L; if (l.isNotEmpty()) refreshAsync()
    }

    /** Rehber dosyasındaki kanal simgesi (logosu olmayan kanallar için). */
    fun logoFor(ch: Item): String {
        val m = icons
        if (m.isEmpty()) return ""
        m[(ch.epgId as String?).orEmpty()]?.let { return it }
        val id = Logos.keys(ch.title).firstNotNullOfOrNull { byName[it] } ?: byName[norm(ch.title)] ?: return ""
        return m[id].orEmpty()
    }
    @Volatile private var loading = false
    @Volatile private var lastLoad = 0L

    private fun norm(s: String) = s.lowercase(Locale("tr")).replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /** "#EXTM3U url-tvg=\"a.xml,b.xml\"" başlığından rehber adreslerini kaydeder. */
    fun registerFromHeader(text: String) {
        val head = text.lineSequence().firstOrNull { it.startsWith("#EXTM3U") } ?: return
        Regex("(?:url-tvg|x-tvg-url|tvg-url)=\"(.*?)\"").findAll(head).forEach { m ->
            m.groupValues[1].split(',').map { it.trim() }.filter { it.startsWith("http") }.forEach { urls += it }
        }
        if (urls.isNotEmpty()) refreshAsync()
    }

    fun forChannel(ch: Item): List<Epg> {
        if (all().isEmpty()) return emptyList()
        val map = byId
        val id = (ch.epgId as String?).orEmpty()
        map[id]?.let { return it }
        val viaName = Logos.keys(ch.title).firstNotNullOfOrNull { byName[it] } ?: byName[norm(ch.title)] ?: return emptyList()
        return map[viaName].orEmpty()
    }

    fun refreshAsync() {
        if (loading || System.currentTimeMillis() - lastLoad < 20 * 60_000L && byId.isNotEmpty()) return
        if (all().isEmpty()) return
        loading = true
        Thread {
            try {
                val ids = HashMap<String, MutableList<Epg>>(); val names = HashMap<String, String>(); val ic = HashMap<String, String>()
                for (u in all().take(5)) try { load(u, ids, names, ic) } catch (e: Exception) { Diag.log("rehber", "okunamadı ${Diag.safe(u)}: ${e.message}") }
                ids.values.forEach { l -> l.sortBy { it.start } }
                byId = ids; byName = names; icons = ic; lastLoad = System.currentTimeMillis()
                version++
            } finally { loading = false }
        }.apply { isDaemon = true }.start()
    }

    private fun file(u: String): File? = ListCache.dir?.let { File(it, "tv-" + ListCache.key(u) + ".xml") }

    private fun open(u: String): InputStream {
        val f = file(u)
        if (f != null && f.exists() && System.currentTimeMillis() - f.lastModified() < 6 * 3600_000L) return f.inputStream().buffered()
        try {
            Http.client.newCall(Request.Builder().url(u).build()).execute().use { r ->
                if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
                val src = r.body!!.byteStream().buffered()
                src.mark(2); val b0 = src.read(); val b1 = src.read(); src.reset()
                val raw: InputStream = if (b0 == 0x1f && b1 == 0x8b) GZIPInputStream(src) else src
                if (f != null) f.outputStream().use { o -> raw.copyTo(o) } else throw RuntimeException("önbellek yok")
            }
        } catch (e: Exception) { if (f == null || !f.exists()) throw e }
        return f!!.inputStream().buffered()
    }

    private val fmtZ = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US) }
    private val fmtN = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") } }
    private fun parseTime(s: String): Long = try {
        val t = s.trim()
        (if (t.contains(' ')) fmtZ.get()!!.parse(t) else fmtN.get()!!.parse(t.take(14)))!!.time / 1000
    } catch (e: Exception) { 0L }

    private fun load(u: String, ids: HashMap<String, MutableList<Epg>>, names: HashMap<String, String>, ic: HashMap<String, String>) {
        val now = System.currentTimeMillis() / 1000
        val from = now - 3600; val to = now + 36 * 3600
        open(u).use { ins ->
            val p = Xml.newPullParser(); p.setInput(ins, null)
            var ev = p.eventType
            var chId = ""; var progCh = ""; var start = 0L; var stop = 0L; var title = ""; var tag = ""
            while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> {
                        tag = p.name
                        when (tag) {
                            "icon" -> if (chId.isNotEmpty()) p.getAttributeValue(null, "src")?.takeIf { it.startsWith("http") }?.let { ic.putIfAbsent(chId, it) }
                            "channel" -> chId = p.getAttributeValue(null, "id").orEmpty()
                            "programme" -> { progCh = p.getAttributeValue(null, "channel").orEmpty(); start = parseTime(p.getAttributeValue(null, "start").orEmpty()); stop = parseTime(p.getAttributeValue(null, "stop").orEmpty()); title = "" }
                        }
                    }
                    org.xmlpull.v1.XmlPullParser.TEXT -> {
                        if (tag == "display-name" && chId.isNotEmpty()) names.putIfAbsent(norm(p.text), chId)
                        if (tag == "title" && title.isEmpty()) title = p.text.trim()
                    }
                    org.xmlpull.v1.XmlPullParser.END_TAG -> {
                        if (p.name == "programme" && stop > from && start < to && title.isNotEmpty()) ids.getOrPut(progCh) { mutableListOf() } += Epg(title, start, stop)
                        if (p.name == "channel") chId = ""
                        if (p.name != "icon") tag = ""
                    }
                }
                ev = p.next()
            }
        }
    }
}
