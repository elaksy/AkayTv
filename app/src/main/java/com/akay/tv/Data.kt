package com.akay.tv

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class Kind { LIVE, MOVIE, SERIES }

data class Account(
    val id: String, val name: String, val type: String, // "xtream" | "m3u"
    val server: String = "", val user: String = "", val pass: String = "", val url: String = "",
    val target: String? = "auto", // auto | live | movie | series: listenin hangi bölümde görüneceği
    val pack: String? = null // kodla açılan özel bölümün adı; doluysa tüm içerik tek kategoride toplanır
)

data class Profile(val id: String, val name: String, val pin: String = "", val kids: Boolean = false, val avatar: Int = 0)
data class Cat(val id: String, val name: String)
data class Item(
    val kind: Kind, val id: String, val title: String, val image: String, val catId: String,
    val url: String = "", val ext: String = "", val epgId: String = "", val rating: String = "", val acc: String = "",
    val from: String = "" // bölüm değiştirilmişse özgün tür (kimlik çakışmasını önler)
) {
    // Eski kayıtlı (Gson ile yüklenen) öğelerde sonradan eklenen alanlar null gelebilir; çökmemesi için güvenli okunur
    val key: String get() {
        val a = (acc as String?).orEmpty(); val f = (from as String?).orEmpty()
        return (if (a.isEmpty()) "${kind.name}:$id" else "${kind.name}:$a:$id") + (if (f.isEmpty()) "" else "@$f")
    }
}

data class Episode(val id: String, val title: String, val season: Int, val num: Int, val url: String, val image: String, val plot: String)
data class Catalog(val cats: Map<Kind, List<Cat>>, val items: Map<Kind, List<Item>>)

/** Birden çok listeyi tek katalogda birleştirir. İlk listenin kimlikleri aynen kalır, diğerleri etiketle ayrılır. */
fun mergeCatalogs(parts: List<Triple<String, Account, Catalog>>, multi: Boolean): Catalog {
    val cats = Kind.values().associateWith { mutableListOf<Cat>() }
    val items = Kind.values().associateWith { mutableListOf<Item>() }
    for ((tag, acc, c) in parts) for (k in Kind.values()) {
        fun cid(id: String) = if (tag.isEmpty()) id else "$tag-$id"
        c.cats[k].orEmpty().forEach { cats.getValue(k).add(Cat(cid(it.id), if (multi) "${it.name} · ${acc.name}" else it.name)) }
        c.items[k].orEmpty().forEach { items.getValue(k).add(it.copy(acc = tag, catId = cid(it.catId))) }
    }
    return Catalog(cats, items)
}
data class Epg(val title: String, val start: Long, val stop: Long)
data class Person(val name: String, val role: String, val photo: String)
data class TmdbHit(val id: String, val title: String, val year: String, val poster: String)
data class TmdbInfo(
    val overview: String, val poster: String, val cast: List<String>, val rating: Double,
    val backdrop: String = "", val genres: List<String> = emptyList(), val year: String = "", val minutes: Int = 0,
    val people: List<Person> = emptyList(), val creator: String = "", val country: String = "", val language: String = "", val tmdbId: String = ""
)

val radioRx = Regex("radio|radyo", RegexOption.IGNORE_CASE)
val adultRx = Regex("xxx|adult|18\\+|\\+18|erotik|yeti[şs]kin|porn", RegexOption.IGNORE_CASE)

fun Catalog.kidsSafe(): Catalog {
    val cs = cats.mapValues { (_, l) -> l.filterNot { adultRx.containsMatchIn(it.name) } }
    val its = items.mapValues { (k, l) ->
        val ok = cs[k].orEmpty().map { it.id }.toSet()
        l.filter { it.catId in ok && !adultRx.containsMatchIn(it.title) }
    }
    return Catalog(cs, its)
}

// ---------- JSON yardımcıları ----------
fun JsonObject.str(k: String): String = try {
    val e = get(k); if (e == null || e.isJsonNull) "" else e.asString
} catch (e: Exception) { "" }

fun JsonElement.objs(): List<JsonObject> =
    if (isJsonArray) asJsonArray.mapNotNull { if (it.isJsonObject) it.asJsonObject else null } else emptyList()

fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject

// ---------- HTTP ----------
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun get(url: String): String {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    /**
     * Önbellekli okuma. ttlMs = 0: her seferinde sunucuya "değişti mi?" diye sorar (ETag / Last-Modified),
     * değişmediyse indirmeden eski kopyayı kullanır. ttlMs > 0: süre dolana kadar sunucuya hiç gitmez.
     * Sunucuya ulaşılamazsa eldeki kopya kullanılır (çevrimdışı açılış).
     */
    /**
     * Önbellekteki ham liste hâlâ güncel mi? Gövdeyi okumadan karar verir: süre dolmadıysa evet; dolduysa sunucuya "değişti mi?" diye sorar
     * (304 = güncel). Değişmişse yeni gövdeyi kaydeder ve false döner. Ağ yoksa eldeki kopya güncel sayılır.
     */
    fun isFresh(url: String, ttlMs: Long): Boolean {
        val dir = ListCache.dir ?: return false
        val key = ListCache.key(url)
        val body = File(dir, "$key.txt"); val meta = File(dir, "$key.meta")
        if (!(body.exists() && body.length() > 0) || System.currentTimeMillis() < ListCache.forceUntil) return false
        val m = ListCache.readMeta(meta)
        if (ttlMs > 0 && System.currentTimeMillis() - (m["time"]?.toLongOrNull() ?: 0L) < ttlMs) return true
        if (m["etag"].isNullOrEmpty() && m["lm"].isNullOrEmpty()) return false
        return try {
            val rb = Request.Builder().url(url)
            m["etag"]?.let { rb.header("If-None-Match", it) }; m["lm"]?.let { rb.header("If-Modified-Since", it) }
            client.newCall(rb.build()).execute().use { r ->
                if (r.code == 304) { ListCache.writeMeta(meta, m + ("time" to System.currentTimeMillis().toString())); true }
                else {
                    if (r.isSuccessful) {
                        val text = r.body?.string() ?: ""
                        if (text.isNotEmpty()) try {
                            body.writeText(text)
                            ListCache.writeMeta(meta, mapOf("etag" to r.header("ETag").orEmpty(), "lm" to r.header("Last-Modified").orEmpty(), "time" to System.currentTimeMillis().toString()).filterValues { it.isNotEmpty() })
                        } catch (_: Exception) { }
                    }
                    false
                }
            }
        } catch (e: Exception) { true }   // çevrimdışı: eldeki işlenmiş kopya kullanılır
    }

    fun getCached(url: String, ttlMs: Long = 0L): String {
        val dir = ListCache.dir ?: return get(url)
        val key = ListCache.key(url)
        val body = File(dir, "$key.txt"); val meta = File(dir, "$key.meta")
        val m = ListCache.readMeta(meta)
        val have = body.exists() && body.length() > 0
        val forced = System.currentTimeMillis() < ListCache.forceUntil
        if (have && !forced && ttlMs > 0 && System.currentTimeMillis() - (m["time"]?.toLongOrNull() ?: 0L) < ttlMs) {
            try { return body.readText() } catch (_: Exception) { }
        }
        val rb = Request.Builder().url(url)
        if (have && !forced) { m["etag"]?.let { rb.header("If-None-Match", it) }; m["lm"]?.let { rb.header("If-Modified-Since", it) } }
        try {
            client.newCall(rb.build()).execute().use { r ->
                if (r.code == 304 && have) { ListCache.writeMeta(meta, m + ("time" to System.currentTimeMillis().toString())); return body.readText() }
                if (!r.isSuccessful) throw RuntimeException("HTTP ${r.code}")
                val text = r.body?.string() ?: ""
                if (text.isNotEmpty()) try {
                    body.writeText(text)
                    ListCache.writeMeta(meta, mapOf("etag" to r.header("ETag").orEmpty(), "lm" to r.header("Last-Modified").orEmpty(), "time" to System.currentTimeMillis().toString()).filterValues { it.isNotEmpty() })
                } catch (_: Exception) { }
                return text
            }
        } catch (e: Exception) {
            if (have) try { return body.readText() } catch (_: Exception) { }
            throw e
        }
    }
}

/** Liste önbelleği: açılışı hızlandırır, internet yokken son listeyi gösterir. */
object ListCache {
    @Volatile var dir: File? = null
    /** "Yenile"ye basılınca kısa süre önbellek atlanır. */
    @Volatile var forceUntil = 0L
    fun init(ctx: Context) { dir = File(ctx.cacheDir, "lists").apply { mkdirs() } }
    fun forceRefresh() { forceUntil = System.currentTimeMillis() + 60_000L }
    fun key(url: String): String = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    fun readMeta(f: File): Map<String, String> = try {
        if (!f.exists()) emptyMap() else f.readLines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
    } catch (_: Exception) { emptyMap() }
    fun writeMeta(f: File, m: Map<String, String>) { try { f.writeText(m.entries.joinToString("\n") { "${it.key}=${it.value}" }) } catch (_: Exception) { } }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
private fun b64(s: String) = try { String(Base64.decode(s, Base64.DEFAULT)) } catch (e: Exception) { s }

// ---------- Xtream ----------
class XtreamApi(private val a: Account) {
    private val base = a.server.trim().trimEnd('/')
    private fun call(action: String = "", extra: String = ""): String {
        val url = "$base/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}" +
            (if (action.isNotEmpty()) "&action=$action" else "") + extra
        // Büyük kategori/içerik listeleri 3 saat önbellekte tutulur; giriş ve bölüm bilgisi her seferinde canlı alınır.
        return if (action.startsWith("get_live_") || action.startsWith("get_vod_") || action == "get_series" || action == "get_series_categories")
            Http.getCached(url, 3 * 60 * 60 * 1000L) else Http.get(url)
    }

    /** Başarılıysa bitiş tarihini (varsa) döndürür, değilse hata fırlatır. */
    fun login(): String {
        val text = try { call() } catch (e: java.io.IOException) {
            throw RuntimeException("Sunucuya ulaşılamadı. Adresi, port numarasını ve internet bağlantını kontrol et.")
        } catch (e: RuntimeException) {
            val m = e.message.orEmpty()
            throw RuntimeException(when {
                m.contains("403") || m.contains("401") -> "Sunucu girişi reddetti ($m). Hesap engelli olabilir ya da bu adres bu uygulamadan erişime kapalı."
                m.contains("404") -> "Bu adreste Xtream hizmeti bulunamadı ($m). Sunucu adresini kontrol et."
                else -> "Sunucu hatası: $m"
            })
        }
        val root = try { JsonParser.parseString(text) } catch (e: Exception) { null }
        if (root == null || !root.isJsonObject) throw RuntimeException("Bu adres bir Xtream sunucusu gibi yanıt vermiyor. Sağlayıcıdan sunucu adresini ya da doğrudan M3U bağlantısını iste.")
        val ui = root.asJsonObject.obj("user_info") ?: throw RuntimeException("Kullanıcı adı veya şifre hatalı")
        if (ui.str("auth") != "1") throw RuntimeException("Kullanıcı adı veya şifre hatalı")
        when (ui.str("status").lowercase()) {
            "expired" -> throw RuntimeException("Aboneliğin sona ermiş. Sağlayıcınla iletişime geç.")
            "banned", "disabled" -> throw RuntimeException("Bu hesap sağlayıcı tarafından devre dışı bırakılmış.")
        }
        return ui.str("exp_date")
    }

    fun cats(k: Kind): List<Cat> {
        val act = when (k) { Kind.LIVE -> "get_live_categories"; Kind.MOVIE -> "get_vod_categories"; Kind.SERIES -> "get_series_categories" }
        return JsonParser.parseString(call(act)).objs().map { Cat(it.str("category_id"), it.str("category_name")) }
    }

    fun items(k: Kind): List<Item> {
        val act = when (k) { Kind.LIVE -> "get_live_streams"; Kind.MOVIE -> "get_vod_streams"; Kind.SERIES -> "get_series" }
        val u = a.user; val p = a.pass
        return JsonParser.parseString(call(act)).objs().map { o ->
            when (k) {
                Kind.LIVE -> { val id = o.str("stream_id")
                    Item(k, id, o.str("name"), o.str("stream_icon"), o.str("category_id"), "$base/live/$u/$p/$id.m3u8", epgId = o.str("epg_channel_id")) }
                Kind.MOVIE -> { val id = o.str("stream_id"); val ext = o.str("container_extension").ifEmpty { "mp4" }
                    Item(k, id, o.str("name"), o.str("stream_icon"), o.str("category_id"), "$base/movie/$u/$p/$id.$ext", ext, rating = o.str("rating")) }
                Kind.SERIES -> Item(k, o.str("series_id"), o.str("name"), o.str("cover"), o.str("category_id"), rating = o.str("rating"))
            }
        }
    }

    fun episodes(seriesId: String): List<Episode> {
        val o = JsonParser.parseString(call("get_series_info", "&series_id=$seriesId")).asJsonObject
        val eps = o.get("episodes")
        val out = mutableListOf<Episode>()
        val add = { e: JsonObject ->
            val id = e.str("id"); val ext = e.str("container_extension").ifEmpty { "mp4" }
            val info = e.obj("info")
            out += Episode(id, e.str("title"), e.str("season").toIntOrNull() ?: 1, e.str("episode_num").toIntOrNull() ?: 0,
                "$base/series/${a.user}/${a.pass}/$id.$ext", info?.str("movie_image") ?: "", info?.str("plot") ?: "")
        }
        if (eps != null && eps.isJsonObject) eps.asJsonObject.entrySet().forEach { it.value.objs().forEach(add) }
        else if (eps != null && eps.isJsonArray) eps.objs().forEach(add)
        return out.sortedWith(compareBy({ it.season }, { it.num }))
    }

    fun shortEpg(streamId: String): List<Epg> {
        val o = JsonParser.parseString(call("get_short_epg", "&stream_id=$streamId&limit=4")).asJsonObject
        return o.get("epg_listings")?.objs().orEmpty().map {
            Epg(b64(it.str("title")), it.str("start_timestamp").toLongOrNull() ?: 0, it.str("stop_timestamp").toLongOrNull() ?: 0)
        }
    }
}

// ---------- M3U ----------
object M3u {
    private val attr = Regex("([A-Za-z0-9_-]+)=\"(.*?)\"")

    private val vodExt = Regex("\\.(mp4|mkv|avi|mov|m4v|webm)(\\?.*)?$", RegexOption.IGNORE_CASE)
    private val serTitle = Regex("(?i)\\bS\\d{1,2}\\s?[EB]\\d{1,3}\\b|\\d+\\s*\\.?\\s*(sezon|bölüm|bolum)|season\\s*\\d+")
    private val serGroup = Regex("(?i)dizi|series|serie|sezon|season")
    private val movGroup = Regex("(?i)film|movie|vod|sinema|cinema")

    /** Başlık, grup ve adresten türü tahmin eder: dizi / film / canlı. */
    fun kindOf(title: String, group: String, url: String): Kind = kindOf(title, group, url, serGroup.containsMatchIn(group), movGroup.containsMatchIn(group))

    /** Grup eşleşmeleri dışarıdan verilir (aynı grup için bir kez hesaplanır: 74 bin satırlık listede ciddi hız farkı). */
    private fun kindOf(title: String, group: String, url: String, serG: Boolean, movG: Boolean): Kind = when {
        serG || serTitle.containsMatchIn(title) -> if (isVodUrl(url) || serG) Kind.SERIES else Kind.LIVE
        isVodUrl(url) || movG && !url.contains(".m3u8", true) -> Kind.MOVIE
        else -> Kind.LIVE
    }

    /** Eski vodExt düzenli ifadesiyle aynı sonucu verir: ".mp4/.mkv/..." ile biter ya da bir "?" öncesinde gelir. */
    private fun isVodUrl(u: String): Boolean {
        if (hasVodExt(u, u.length)) return true
        var i = u.indexOf('?')
        while (i >= 0) { if (hasVodExt(u, i)) return true; i = u.indexOf('?', i + 1) }
        return false
    }
    private val vodExts = arrayOf(".mp4", ".mkv", ".avi", ".mov", ".m4v", ".webm")
    private fun hasVodExt(u: String, end: Int): Boolean {
        for (e in vodExts) { val st = end - e.length; if (st >= 0 && u.regionMatches(st, e, 0, e.length, ignoreCase = true)) return true }
        return false
    }

    /** İlk/son değil, "anahtar=\"değer\"" biçimindeki son geçerli özelliği döndürür (eski düzenli ifadeyle aynı anlam). */
    private fun attrVal(l: String, key: String): String {
        val pat = "$key=\""
        var from = 0; var res = ""
        while (true) {
            val i = l.indexOf(pat, from, ignoreCase = true)
            if (i < 0) return res
            val ok = i == 0 || !(l[i - 1].isLetterOrDigit() && l[i - 1].code < 128 || l[i - 1] == '_' || l[i - 1] == '-')
            val st = i + pat.length
            val en = l.indexOf('"', st)
            if (en < 0) return res
            if (ok) res = l.substring(st, en)
            from = en + 1
        }
    }

    fun parse(text: String): Catalog {
        val cats = Kind.values().associateWith { LinkedHashMap<String, Cat>() }
        val lists = Kind.values().associateWith { mutableListOf<Item>() }
        var name = ""; var logo = ""; var group = ""; var tvgId = ""; var hadGrp = false; var n = 0; var optUa = ""; var optRef = ""
        val grpCache = HashMap<String, Pair<Boolean, Boolean>>()
        for (raw in text.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("#EXTINF")) {
                name = l.substringAfterLast(',').trim()
                logo = attrVal(l, "tvg-logo"); val gt = attrVal(l, "group-title"); hadGrp = gt.isNotEmpty(); group = gt.ifEmpty { "Diğer" }; tvgId = attrVal(l, "tvg-id")
            } else if (l.startsWith("#EXTVLCOPT:", true)) {
                val kv = l.substringAfter(':'); val k = kv.substringBefore('=').trim().lowercase(); val v = kv.substringAfter('=', "").trim()
                if (k == "http-user-agent") optUa = v else if (k == "http-referrer" || k == "http-referer") optRef = v
            } else if (l.isNotEmpty() && !l.startsWith("#") && name.isNotEmpty()) {
                val gk = grpCache.getOrPut(group) { (serGroup.containsMatchIn(group) to movGroup.containsMatchIn(group)) }
                val k = kindOf(name, group, l, gk.first, gk.second)
                // Canlı kanalda grup yoksa (ya da "Diğer/Genel" gibi anlamsızsa) kanal adından Ulusal/Haber/Spor… çıkarılır
                val g = if (k == Kind.LIVE && (!hadGrp || group.lowercase() in genericGroups)) liveGroupOf(name) ?: group else group
                val cid = g.lowercase()
                cats.getValue(k).getOrPut(cid) { Cat(cid, g) }
                val hdr = buildList { if (optUa.isNotEmpty()) add("User-Agent=" + java.net.URLEncoder.encode(optUa, "UTF-8")); if (optRef.isNotEmpty()) add("Referer=" + java.net.URLEncoder.encode(optRef, "UTF-8")) }
                val fullUrl = if (hdr.isNotEmpty() && !l.contains('|')) l + "|" + hdr.joinToString("&") else l
                lists.getValue(k) += Item(k, "m${n++}", name, logo, cid, fullUrl, epgId = tvgId)
                name = ""; optUa = ""; optRef = ""
            }
        }
        return Catalog(cats.mapValues { it.value.values.toList() }, lists)
    }
}

/** Listeyi kullanıcının seçtiği bölüme (Canlı TV / Film / Dizi) taşır. */
fun retarget(c: Catalog, target: String?): Catalog {
    val k = when (target) { "live" -> Kind.LIVE; "movie" -> Kind.MOVIE; "series" -> Kind.SERIES; else -> return c }
    val cats = ArrayList<Cat>(); val items = ArrayList<Item>()
    for (src in Kind.values()) {
        c.cats[src].orEmpty().forEach { cats += Cat("${src.name}-${it.id}", it.name) }
        // Xtream dizileri bölümleri API'den alır; film/canlıya taşınırsa oynatılamaz, atlanır
        c.items[src].orEmpty().filter { src == k || it.url.isNotBlank() }.forEach { items += it.copy(kind = k, catId = "${src.name}-${it.catId}", from = if (src == k) (it.from as String?).orEmpty() else src.name) }
    }
    val used = items.map { it.catId }.toSet()
    return Catalog(
        Kind.values().associateWith { if (it == k) cats.filter { c2 -> c2.id in used } else emptyList() },
        Kind.values().associateWith { if (it == k) items else emptyList() }
    )
}

/** Kodla açılan özel bölümde tüm kategoriler tek kategoride (bölüm adıyla) toplanır. */
fun packCollapse(c: Catalog, title: String?): Catalog {
    if (title.isNullOrBlank()) return c
    val cats = mutableMapOf<Kind, List<Cat>>(); val items = mutableMapOf<Kind, List<Item>>()
    for (k in Kind.values()) {
        val l = c.items[k].orEmpty()
        cats[k] = if (l.isEmpty()) emptyList() else listOf(Cat("pk", title))
        items[k] = l.map { it.copy(catId = "pk") }
    }
    return Catalog(cats, items)
}

fun loadCatalog(a: Account): Catalog = Perf.time(a.name.take(18) + " · TOPLAM (liste yükleme)") { packCollapse(retarget(loadCatalogRaw(a), a.target), a.pack) }

private fun loadCatalogRaw(a: Account): Catalog {
    if (a.type == "builtin") return openCatalog()
    val nm = a.name.take(18)
    if (a.type == "m3u") {
        if (a.url.startsWith("http")) {
            val hit = Perf.time("$nm · işlenmiş önbellek denemesi") { if (Http.isFresh(a.url, 10 * 60 * 1000L)) ParsedCache.load(a.url) else null }
            if (hit != null) { Perf.add("$nm · işlenmiş önbellekten yüklendi (ayrıştırma atlandı)"); return hit }
        }
        val t = Perf.time("$nm · indirme/okuma") { readList(a.url) }
        Perf.add("$nm · dosya boyutu: ${t.length / 1024} KB")
        Perf.time("$nm · EPG bilgisi") { Xmltv.registerFromHeader(t) }
        val c = Perf.time("$nm · M3U işleme") { M3u.parse(t) }
        Perf.add("$nm · öğe sayısı: " + c.items.values.sumOf { it.size })
        if (a.url.startsWith("http")) Perf.time("$nm · işlenmiş sonucu kaydetme") { ParsedCache.save(a.url, c) }
        return c
    }
    if (a.type == "json") return Perf.time("$nm · JSON okuma+işleme") { JsonSource.parse(readList(a.url)) }
    val api = XtreamApi(a)
    Perf.time("$nm · giriş") { api.login() }
    val cats = mutableMapOf<Kind, List<Cat>>(); val items = mutableMapOf<Kind, List<Item>>()
    for (k in Kind.values()) {
        cats[k] = Perf.time("$nm · $k kategori") { try { api.cats(k) } catch (e: Exception) { emptyList() } }
        items[k] = Perf.time("$nm · $k içerik (indirme+işleme)") { try { api.items(k) } catch (e: Exception) { emptyList() } }
    }
    return Catalog(cats, items)
}

// ---------- TMDB ----------
object Tmdb {
    /** "Film Adı (2026) (Tür-Oyuncular…" gibi kirli başlıklardan yalnızca adı alır. */
    private fun clean(t: String): String {
        val head = t.substringBefore('(').substringBefore('[').trim()
        val base = if (head.length >= 2) head else t.replace(Regex("[\\[(].*?[\\])]"), "")
        return base.replace(Regex("^[A-Za-z]{2,3}\\s*[-|:]\\s*"), "").trim()
    }

    private const val IMG = "https://image.tmdb.org/t/p/"

    /** Arama sonucundaki ilk eşleşmenin tür kimlikleri. */
    fun genreIds(key: String, title: String, tv: Boolean): List<Int> {
        val type = if (tv) "tv" else "movie"
        val s = JsonParser.parseString(Http.get("https://api.themoviedb.org/3/search/$type?api_key=${enc(key)}&language=tr-TR&query=${enc(clean(title))}")).asJsonObject
        val r = s.get("results")?.objs()?.firstOrNull() ?: return emptyList()
        return r.get("genre_ids")?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asInt }.orEmpty()
    }

    /** Başlığa en yakın sonuçlar (yanlış eşleşmeyi elle düzeltmek için). */
    fun search(key: String, title: String, tv: Boolean): List<TmdbHit> {
        if (key.isBlank()) return emptyList()
        val type = if (tv) "tv" else "movie"
        val s = JsonParser.parseString(Http.get("https://api.themoviedb.org/3/search/$type?api_key=${enc(key)}&language=tr-TR&query=${enc(clean(title))}")).asJsonObject
        return s.get("results")?.objs().orEmpty().take(8).map {
            val p = it.str("poster_path")
            TmdbHit(it.str("id"), it.str("title").ifEmpty { it.str("name") }, (it.str("release_date").ifEmpty { it.str("first_air_date") }).take(4), if (p.isEmpty()) "" else IMG + "w185" + p)
        }
    }

    /** Anahtar varsa TMDB; yoksa ya da sonuç bulunamazsa ücretsiz/anahtarsız kaynaklar (TVMaze, iTunes). */
    fun fetch(key: String, title: String, tv: Boolean, forcedId: String = ""): TmdbInfo? {
        val a = if (key.isNotBlank()) try { fetchTmdb(key, title, tv, forcedId) } catch (e: Exception) { null } else null
        val year = Regex("\\((19|20)\\d\\d\\)").find(title)?.value?.trim('(', ')').orEmpty()
        return a ?: try { FreeMeta.fetch(clean(title), tv, year) } catch (e: Exception) { null }
    }

    private fun fetchTmdb(key: String, title: String, tv: Boolean, forcedId: String = ""): TmdbInfo? {
        if (key.isBlank()) return null
        val type = if (tv) "tv" else "movie"
        val id = forcedId.ifEmpty {
            val s = JsonParser.parseString(Http.get("https://api.themoviedb.org/3/search/$type?api_key=${enc(key)}&language=tr-TR&query=${enc(clean(title))}")).asJsonObject
            s.get("results")?.objs()?.firstOrNull()?.str("id") ?: return null
        }
        val d = JsonParser.parseString(Http.get("https://api.themoviedb.org/3/$type/$id?api_key=${enc(key)}&language=tr-TR&append_to_response=credits")).asJsonObject
        val tr = java.util.Locale("tr")
        val credits = d.obj("credits")
        val people = credits?.get("cast")?.objs().orEmpty().take(14).map {
            val p = it.str("profile_path")
            Person(it.str("name"), it.str("character"), if (p.isEmpty()) "" else IMG + "w185" + p)
        }
        val crew = credits?.get("crew")?.objs().orEmpty()
        val creator = if (tv) d.get("created_by")?.objs().orEmpty().joinToString(", ") { it.str("name") }
                      else crew.firstOrNull { it.str("job") == "Director" }?.str("name").orEmpty()
        val country = if (tv) d.get("origin_country")?.let { e -> if (e.isJsonArray) e.asJsonArray.firstOrNull()?.asString else null }.orEmpty()
                      else d.get("production_countries")?.objs().orEmpty().firstOrNull()?.str("iso_3166_1").orEmpty()
        val lang = d.str("original_language")
        val runtime = if (tv) (d.get("episode_run_time")?.let { e -> if (e.isJsonArray) e.asJsonArray.firstOrNull()?.asInt else null } ?: 0) else (d.str("runtime").toIntOrNull() ?: 0)
        val poster = d.str("poster_path"); val back = d.str("backdrop_path")
        return TmdbInfo(
            d.str("overview"), if (poster.isEmpty()) "" else IMG + "w500" + poster, people.map { it.name }, d.str("vote_average").toDoubleOrNull() ?: 0.0,
            backdrop = if (back.isEmpty()) "" else IMG + "w780" + back,
            genres = d.get("genres")?.objs().orEmpty().map { it.str("name") },
            year = (d.str("release_date").ifEmpty { d.str("first_air_date") }).take(4), minutes = runtime, people = people, creator = creator,
            country = if (country.isEmpty()) "" else java.util.Locale("", country).getDisplayCountry(tr),
            language = if (lang.isEmpty()) "" else java.util.Locale(lang).getDisplayLanguage(tr).replaceFirstChar { it.uppercase() }, tmdbId = id
        )
    }
}

/** "file:" ile başlayan adresler cihazdaki kopyadan, diğerleri internetten okunur. */
fun readList(url: String): String =
    if (url.startsWith("file:")) File(url.removePrefix("file:")).readText() else Http.getCached(url, 10 * 60 * 1000L)   // 10 dk içinde tekrar açılırsa sunucuya sormadan önbellekten

/** Seçilen yerel M3U dosyasını uygulamanın kendi alanına kopyalar ve "file:" adresini döndürür. */
fun copyLocalFile(ctx: Context, uri: Uri, id: String, ext: String): String {
    val dir = File(ctx.filesDir, "lists").apply { mkdirs() }
    val f = File(dir, "$id.$ext")
    val input = ctx.contentResolver.openInputStream(uri) ?: throw RuntimeException("Dosya açılamadı")
    input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    if (f.length() == 0L) throw RuntimeException("Dosya boş")
    return "file:" + f.absolutePath
}

fun copyLocalM3u(ctx: Context, uri: Uri, id: String): String {
    val dir = File(ctx.filesDir, "lists").apply { mkdirs() }
    val f = File(dir, "$id.m3u")
    val input = ctx.contentResolver.openInputStream(uri) ?: throw RuntimeException("Dosya açılamadı")
    input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    if (f.length() == 0L) throw RuntimeException("Dosya boş")
    return "file:" + f.absolutePath
}
