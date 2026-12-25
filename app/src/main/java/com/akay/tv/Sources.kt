package com.akay.tv

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.UUID

/** JSON kaynağı: dizi ya da {channels|live, movies|vod, items|streams} biçiminde nesne. */
object JsonSource {
    private fun JsonObject.s(vararg k: String): String {
        for (n in k) { val e = get(n); if (e != null && e.isJsonPrimitive) { val v = e.asString; if (v.isNotBlank()) return v } }
        return ""
    }

    fun parse(text: String): Catalog {
        val root = JsonParser.parseString(text.trim().removePrefix("\uFEFF"))
        val liveL = mutableListOf<Item>(); val movL = mutableListOf<Item>(); val serL = mutableListOf<Item>()
        val cats = mapOf(Kind.LIVE to linkedMapOf<String, String>(), Kind.MOVIE to linkedMapOf<String, String>(), Kind.SERIES to linkedMapOf<String, String>())
        var n = 0
        fun addAll(arr: JsonArray, forced: Kind?) {
            for (e in arr) {
                if (!e.isJsonObject) continue
                val o = e.asJsonObject
                val url = o.s("url", "stream", "link", "src", "source", "stream_url")
                if (url.isBlank()) continue
                val title = o.s("name", "title", "channel", "label").ifBlank { url.substringAfterLast('/') }
                val t = o.s("type", "kind", "category_type").lowercase()
                val grp0 = o.s("group", "category", "cat", "genre", "group-title")
                val kind = forced ?: when {
                    t.startsWith("series") || t.startsWith("dizi") || t == "tv_series" || t == "show" -> Kind.SERIES
                    t.startsWith("live") || t == "tv" || t == "channel" -> Kind.LIVE
                    t.startsWith("movie") || t.startsWith("film") || t == "vod" -> Kind.MOVIE
                    else -> M3u.kindOf(title, grp0, url)
                }
                val group = o.s("group", "category", "cat", "genre", "group-title").ifBlank { when (kind) { Kind.LIVE -> "Kanallar"; Kind.MOVIE -> "Filmler"; Kind.SERIES -> "Diziler" } }
                val cmap = cats.getValue(kind)
                val cid = cmap.getOrPut(group) { "g${cmap.size}" }
                val clean = url.substringBefore('?')
                val ext = if (clean.substringAfterLast('/').contains('.')) clean.substringAfterLast('.').take(4) else ""
                val item = Item(kind, "j${n++}", title, o.s("logo", "image", "poster", "icon", "thumbnail", "tvg_logo"), cid, url, ext, o.s("epg_id", "tvg_id", "epgId"), o.s("rating", "imdb"))
                when (kind) { Kind.LIVE -> liveL += item; Kind.MOVIE -> movL += item; Kind.SERIES -> serL += item }
            }
        }
        if (root.isJsonArray) addAll(root.asJsonArray, null)
        else if (root.isJsonObject) {
            for ((k, v) in root.asJsonObject.entrySet()) {
                if (!v.isJsonArray) continue
                when (k.lowercase()) {
                    "channels", "live", "tv", "kanallar" -> addAll(v.asJsonArray, Kind.LIVE)
                    "movies", "films", "vod", "filmler" -> addAll(v.asJsonArray, Kind.MOVIE)
                    "series", "shows", "diziler", "tv_series" -> addAll(v.asJsonArray, Kind.SERIES)
                    "items", "streams", "list", "playlist", "entries" -> addAll(v.asJsonArray, null)
                }
            }
        }
        if (liveL.isEmpty() && movL.isEmpty() && serL.isEmpty()) throw RuntimeException("JSON içinde oynatılabilir kayıt (url) bulunamadı")
        return Catalog(
            cats.mapValues { (_, m) -> m.map { (name, id) -> Cat(id, name) } },
            mapOf(Kind.LIVE to liveL, Kind.MOVIE to movL, Kind.SERIES to serL)
        )
    }
}

data class RepoFile(val name: String, val url: String, val type: String)

/** Repo kaynağı: GitHub deposu (m3u/m3u8/json dosyalarını bulur) ya da liste dizini JSON'u. */
object RepoSource {
    private val skip = setOf("package.json", "package-lock.json", "tsconfig.json", "composer.json", "manifest.json", "renovate.json", "app.json")
    fun typeOf(n: String) = if (n.lowercase().substringBefore('?').endsWith(".json")) "json" else "m3u"

    fun list(input: String): List<RepoFile> {
        val u = input.trim()
        val m = Regex("""github\.com/([^/\s]+)/([^/\s#?]+)(?:/tree/([^/\s#?]+))?""").find(u)
        if (m != null) {
            val o = m.groupValues[1]; val r = m.groupValues[2].removeSuffix(".git")
            val br = m.groupValues[3].ifBlank { "HEAD" }
            val tree = JsonParser.parseString(Http.get("https://api.github.com/repos/$o/$r/git/trees/$br?recursive=1")).asJsonObject.getAsJsonArray("tree")
                ?: return emptyList()
            val out = mutableListOf<RepoFile>()
            for (e in tree) {
                val eo = e.asJsonObject
                if (eo.get("type")?.asString != "blob") continue
                val p = eo.get("path")?.asString ?: continue
                val low = p.lowercase()
                if (!(low.endsWith(".m3u") || low.endsWith(".m3u8") || low.endsWith(".json"))) continue
                if (p.substringAfterLast('/') in skip || p.startsWith(".github")) continue
                val enc = p.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                out += RepoFile(p, "https://raw.githubusercontent.com/$o/$r/$br/$enc", typeOf(p))
                if (out.size >= 300) break
            }
            return out
        }
        val text = Http.get(u).trim().removePrefix("\uFEFF")
        if (text.startsWith("#EXTM3U")) return listOf(RepoFile(u.substringAfterLast('/').ifBlank { "Liste" }, u, "m3u"))
        val root = JsonParser.parseString(text)
        val arr: JsonArray? = when {
            root.isJsonArray -> root.asJsonArray
            root.isJsonObject -> listOf("lists", "playlists", "sources", "repos", "files", "addons").firstNotNullOfOrNull { k ->
                root.asJsonObject.get(k)?.takeIf { it.isJsonArray }?.asJsonArray
            }
            else -> null
        }
        val idx = mutableListOf<RepoFile>()
        arr?.forEach { e ->
            if (!e.isJsonObject) return@forEach
            val o = e.asJsonObject
            val url = listOf("url", "link", "src").firstNotNullOfOrNull { k -> o.get(k)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } } ?: return@forEach
            val low = url.substringBefore('?').lowercase()
            if (low.endsWith(".m3u") || low.endsWith(".m3u8") || low.endsWith(".json")) {
                val name = listOf("name", "title").firstNotNullOfOrNull { k -> o.get(k)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } } ?: url.substringAfterLast('/')
                idx += RepoFile(name, url, typeOf(url))
            }
        }
        if (idx.isNotEmpty()) return idx
        JsonSource.parse(text) // geçerli bir katalog mu?
        return listOf(RepoFile(u.substringAfterLast('/').ifBlank { "JSON listesi" }, u, "json"))
    }
}

/** "Bu liste nereye eklensin?" seçici: Otomatik / Canlı TV / Film / Dizi. */
@Composable
fun TargetChips(value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Bu liste nereye eklensin?", fontSize = 12.sp, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Otomatik", "live" to "📺 Canlı TV", "movie" to "🎬 Film", "series" to "🎞 Dizi").forEach { (k, l) ->
                FilterChip(value == k, { onChange(k) }, { Text(l) })
            }
        }
    }
}
