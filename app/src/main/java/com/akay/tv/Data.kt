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
    val target: String? = "auto" // auto | live | movie | series: listenin hangi bölümde görüneceği
)

data class Profile(val id: String, val name: String, val pin: String = "", val kids: Boolean = false)
data class Cat(val id: String, val name: String)
data class Item(
    val kind: Kind, val id: String, val title: String, val image: String, val catId: String,
    val url: String = "", val ext: String = "", val epgId: String = "", val rating: String = "", val acc: String = ""
) { val key get() = if (acc.isEmpty()) "${kind.name}:$id" else "${kind.name}:$acc:$id" }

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
data class TmdbInfo(val overview: String, val poster: String, val cast: List<String>, val rating: Double)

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
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
private fun b64(s: String) = try { String(Base64.decode(s, Base64.DEFAULT)) } catch (e: Exception) { s }

// ---------- Xtream ----------
class XtreamApi(private val a: Account) {
    private val base = a.server.trim().trimEnd('/')
    private fun call(action: String = "", extra: String = ""): String =
        Http.get("$base/player_api.php?username=${enc(a.user)}&password=${enc(a.pass)}" +
            (if (action.isNotEmpty()) "&action=$action" else "") + extra)

    /** Başarılıysa bitiş tarihini (varsa) döndürür, değilse hata fırlatır. */
    fun login(): String {
        val o = JsonParser.parseString(call()).asJsonObject
        val ui = o.obj("user_info") ?: throw RuntimeException("Sunucu yanıtı geçersiz")
        if (ui.str("auth") != "1") throw RuntimeException("Kullanıcı adı veya şifre hatalı")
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

    fun parse(text: String): Catalog {
        val cats = LinkedHashMap<String, Cat>()
        val live = mutableListOf<Item>(); val movies = mutableListOf<Item>()
        var name = ""; var logo = ""; var group = ""; var tvgId = ""; var n = 0
        for (raw in text.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("#EXTINF")) {
                val at = attr.findAll(l).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                name = l.substringAfterLast(',').trim()
                logo = at["tvg-logo"].orEmpty(); group = at["group-title"].orEmpty().ifEmpty { "Diğer" }; tvgId = at["tvg-id"].orEmpty()
            } else if (l.isNotEmpty() && !l.startsWith("#") && name.isNotEmpty()) {
                val cid = group.lowercase()
                cats.getOrPut(cid) { Cat(cid, group) }
                val isVod = Regex("\\.(mp4|mkv|avi)(\\?.*)?$", RegexOption.IGNORE_CASE).containsMatchIn(l)
                val k = if (isVod) Kind.MOVIE else Kind.LIVE
                val it = Item(k, "m${n++}", name, logo, cid, l, epgId = tvgId)
                if (isVod) movies += it else live += it
                name = ""
            }
        }
        val all = cats.values.toList()
        val liveIds = live.map { it.catId }.toSet(); val vodIds = movies.map { it.catId }.toSet()
        return Catalog(
            mapOf(Kind.LIVE to all.filter { it.id in liveIds }, Kind.MOVIE to all.filter { it.id in vodIds }, Kind.SERIES to emptyList()),
            mapOf(Kind.LIVE to live, Kind.MOVIE to movies, Kind.SERIES to emptyList())
        )
    }
}

/** Listeyi kullanıcının seçtiği bölüme (Canlı TV / Film / Dizi) taşır. */
fun retarget(c: Catalog, target: String?): Catalog {
    val k = when (target) { "live" -> Kind.LIVE; "movie" -> Kind.MOVIE; "series" -> Kind.SERIES; else -> return c }
    val cats = ArrayList<Cat>(); val items = ArrayList<Item>()
    for (src in Kind.values()) {
        c.cats[src].orEmpty().forEach { cats += Cat("${src.name}-${it.id}", it.name) }
        c.items[src].orEmpty().forEach { items += it.copy(kind = k, catId = "${src.name}-${it.catId}") }
    }
    val used = items.map { it.catId }.toSet()
    return Catalog(
        Kind.values().associateWith { if (it == k) cats.filter { c2 -> c2.id in used } else emptyList() },
        Kind.values().associateWith { if (it == k) items else emptyList() }
    )
}

fun loadCatalog(a: Account): Catalog = retarget(loadCatalogRaw(a), a.target)

private fun loadCatalogRaw(a: Account): Catalog {
    if (a.type == "builtin") return openCatalog()
    if (a.type == "m3u") return M3u.parse(readList(a.url))
    if (a.type == "json") return JsonSource.parse(readList(a.url))
    val api = XtreamApi(a)
    api.login()
    val cats = mutableMapOf<Kind, List<Cat>>(); val items = mutableMapOf<Kind, List<Item>>()
    for (k in Kind.values()) {
        cats[k] = try { api.cats(k) } catch (e: Exception) { emptyList() }
        items[k] = try { api.items(k) } catch (e: Exception) { emptyList() }
    }
    return Catalog(cats, items)
}

// ---------- TMDB ----------
object Tmdb {
    private fun clean(t: String) = t.replace(Regex("[\\[(].*?[\\])]"), "").replace(Regex("^[A-Za-z]{2,3}\\s*[-|:]\\s*"), "").trim()

    fun fetch(key: String, title: String, tv: Boolean): TmdbInfo? {
        if (key.isBlank()) return null
        val type = if (tv) "tv" else "movie"
        val s = JsonParser.parseString(Http.get("https://api.themoviedb.org/3/search/$type?api_key=${enc(key)}&language=tr-TR&query=${enc(clean(title))}")).asJsonObject
        val r = s.get("results")?.objs()?.firstOrNull() ?: return null
        val id = r.str("id")
        val cast = try {
            JsonParser.parseString(Http.get("https://api.themoviedb.org/3/$type/$id/credits?api_key=${enc(key)}"))
                .asJsonObject.get("cast")?.objs().orEmpty().take(8).map { it.str("name") }
        } catch (e: Exception) { emptyList() }
        val poster = r.str("poster_path")
        return TmdbInfo(r.str("overview"), if (poster.isEmpty()) "" else "https://image.tmdb.org/t/p/w500$poster", cast, r.str("vote_average").toDoubleOrNull() ?: 0.0)
    }
}

/** "file:" ile başlayan adresler cihazdaki kopyadan, diğerleri internetten okunur. */
fun readList(url: String): String =
    if (url.startsWith("file:")) File(url.removePrefix("file:")).readText() else Http.get(url)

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
