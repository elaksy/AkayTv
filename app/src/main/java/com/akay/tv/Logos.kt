package com.akay.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import okhttp3.Request
import java.io.File
import java.util.Locale

/**
 * Kanal logoları için açık veritabanı (iptv-org: channels.json + logos.json).
 * Dosyalar cihaza indirilip 7 gün saklanır; yalnızca kanal adı/kimliği → logo adresi eşlemesi bellekte tutulur.
 * Logo dosyalarının kendisi uygulamaya gömülmez, adresten çekilir.
 */
object Logos {
    private const val BASE = "https://iptv-org.github.io/api/"
    private const val TTL = 7L * 24 * 3600 * 1000

    /** Veritabanı yüklenince artar; ekranlar bunu okuyarak kendini yeniler. */
    var version by mutableIntStateOf(0)
        private set

    @Volatile private var byId: Map<String, String> = emptyMap()
    @Volatile private var byName: Map<String, String> = emptyMap()
    @Volatile private var loading = false
    @Volatile private var failedAt = 0L

    private fun norm(s: String) = s.lowercase(Locale("tr")).replace(Regex("[^\\p{L}\\p{N}]+"), "")

    fun ensure() {
        if (loading || byId.isNotEmpty() || System.currentTimeMillis() - failedAt < 30 * 60_000L) return
        loading = true
        Thread {
            try {
                val lg = fetch("logos.json"); val ch = fetch("channels.json")
                val best = HashMap<String, Triple<String, Int, Int>>() // kanal → (adres, puan, genişlik)
                JsonReader(lg.reader().buffered()).use { r ->
                    r.beginArray()
                    while (r.hasNext()) {
                        var c = ""; var url = ""; var fmt = ""; var inUse = false; var w = 0
                        r.beginObject()
                        while (r.hasNext()) when (r.nextName()) {
                            "channel" -> c = r.str(); "url" -> url = r.str(); "format" -> fmt = r.str()
                            "in_use" -> inUse = if (r.peek() == JsonToken.BOOLEAN) r.nextBoolean() else { r.skipValue(); false }
                            "width" -> w = if (r.peek() == JsonToken.NUMBER) r.nextInt() else { r.skipValue(); 0 }
                            else -> r.skipValue()
                        }
                        r.endObject()
                        // SVG gösterilemez; bozuk kayıtlar atlanır
                        if (c.isEmpty() || !url.startsWith("http") || fmt.equals("SVG", true) || url.endsWith(".svg", true)) continue
                        val score = (if (inUse) 2 else 0) + (if (fmt.equals("PNG", true)) 1 else 0)
                        val o = best[c]
                        if (o == null || score > o.second || (score == o.second && w > o.third)) best[c] = Triple(url, score, w)
                    }
                    r.endArray()
                }
                val ids = HashMap<String, String>(); val names = HashMap<String, String>()
                JsonReader(ch.reader().buffered()).use { r ->
                    r.beginArray()
                    while (r.hasNext()) {
                        var id = ""; var name = ""; val alts = ArrayList<String>()
                        r.beginObject()
                        while (r.hasNext()) when (r.nextName()) {
                            "id" -> id = r.str(); "name" -> name = r.str()
                            "alt_names" -> if (r.peek() == JsonToken.BEGIN_ARRAY) { r.beginArray(); while (r.hasNext()) alts += r.str(); r.endArray() } else r.skipValue()
                            else -> r.skipValue()
                        }
                        r.endObject()
                        val u = best[id]?.first ?: continue
                        ids[id] = u
                        (alts + name).forEach { n -> val k = norm(n); if (k.length >= 3) names.putIfAbsent(k, u) }
                    }
                    r.endArray()
                }
                byId = ids; byName = names
                version++
            } catch (e: Exception) {
                failedAt = System.currentTimeMillis(); Diag.log("logo", "veritabanı okunamadı: ${e.message}")
            } finally { loading = false }
        }.apply { isDaemon = true }.start()
    }

    private fun JsonReader.str(): String = if (peek() == JsonToken.STRING) nextString() else { skipValue(); "" }

    private fun fetch(name: String): File {
        val f = File(ListCache.dir ?: throw RuntimeException("önbellek yok"), "logo-$name")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < TTL) return f
        try {
            Http.client.newCall(Request.Builder().url(BASE + name).build()).execute().use { r ->
                if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
                val tmp = File(f.path + ".tmp")
                r.body!!.byteStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                tmp.renameTo(f)
            }
        } catch (e: Exception) { if (!f.exists()) throw e }
        return f
    }

    private const val NL = "(?<![\\p{L}\\p{N}])"; private const val NR = "(?![\\p{L}\\p{N}])"
    private val brackets = safeRx("\\[[^\\]]*\\]|\\([^)]*\\)|\\{[^}]*\\}|<[^>]*>")
    private val noise = safeRx("$NL(\\d{3,4}\\s?[pi]|fhd|uhd|hd|sd|4k|8k|hevc|h\\.?26[45]|hq|lq|\\d{2}\\s?fps|yedek|backup|alternatif|alt|canlı yayın|canli yayin|yayın akışı|yayin akisi|canlı|canli|yayın|yayin|izle|live|multi|ts|stream|server|sunucu)$NR", true)
    private val lead = safeRx("^\\s*(\\|?\\s*(tr|turkey|türkiye|turkiye|ulusal|tur)\\s*\\|?\\s*[:|\\-–]|\\|\\s*[a-z]{2}\\s*\\|)\\s*", true)
    private val tail = safeRx("\\s+(tr|tur|türkiye|turkiye)\\s*$", true)

    /** Kanal adından eşleştirme anahtarları: kalite/ülke/köşeli parantez ekleri atılır; "Show" ↔ "Show TV" ikisi de denenir. */
    fun keys(title: String): List<String> = try { keys0(title) } catch (e: Throwable) { emptyList() }

    private fun keys0(title: String): List<String> {
        var s = title.replace(brackets, " ")
        s = s.replace(lead, "")
        s = s.replace(noise, " ").replace(tail, "")
        val b = norm(s)
        if (b.length < 2) return emptyList()
        val out = LinkedHashSet<String>()
        out += b
        if (b.endsWith("tv") && b.length > 4) out += b.removeSuffix("tv") else if (!b.endsWith("tv")) out += b + "tv"
        if (b.endsWith("turk") || b.endsWith("türk")) out += b.dropLast(4)
        return out.filter { it.length >= 3 }
    }

    /** Kanal için veritabanı logosu; yoksa boş. */
    fun find(ch: Item): String {
        val ids = byId
        if (ids.isEmpty()) return ""
        ids[(ch.epgId as String?).orEmpty()]?.let { return it }
        val names = byName
        for (k in keys(ch.title)) names[k]?.let { return it }
        return ""
    }
}
