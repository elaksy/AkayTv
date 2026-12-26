package com.akay.tv

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Anahtarsız, ücretsiz kaynaklarla film/dizi bilgisi: diziler için TVMaze, filmler için iTunes Search. */
private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

object FreeMeta {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, TmdbInfo>()

    private fun JsonObject.s(k: String): String = get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString.orEmpty()
    private fun html(t: String) = t.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").trim()

    fun fetch(title: String, tv: Boolean, year: String = ""): TmdbInfo? {
        if (title.isBlank()) return null
        val k = (if (tv) "t:" else "m:") + title.lowercase()
        cache[k]?.let { return it }
        val r = (if (tv) runCatching { tvmaze(title) }.getOrNull() else runCatching { itunes(title) }.getOrNull())
            ?: (if (tv) runCatching { itunes(title) }.getOrNull() else runCatching { tvmaze(title) }.getOrNull())
            ?: runCatching { wiki(title, tv, year) }.getOrNull()
        if (r != null) cache[k] = r
        return r
    }

    /** Türkçe Vikipedi: özet ve afiş (tür/oyuncu bilgisi yok). */
    private fun wiki(title: String, tv: Boolean, year: String): TmdbInfo? {
        val q = "$title " + (if (tv) "dizi" else "film") + (if (year.isNotEmpty()) " $year" else "")
        val s = JsonParser.parseString(Http.get("https://tr.wikipedia.org/w/api.php?action=query&list=search&srlimit=1&format=json&srsearch=${enc(q)}")).asJsonObject
        val hit = s.getAsJsonObject("query")?.getAsJsonArray("search")?.firstOrNull()?.asJsonObject ?: return null
        val page = hit.s("title")
        val d = JsonParser.parseString(Http.get("https://tr.wikipedia.org/api/rest_v1/page/summary/${enc(page).replace("+", "%20")}")).asJsonObject
        val ex = d.s("extract")
        if (ex.isBlank()) return null
        val img = d.getAsJsonObject("thumbnail")?.s("source").orEmpty()
        return TmdbInfo(ex, img, emptyList(), 0.0, year = year)
    }

    private fun tvmaze(title: String): TmdbInfo? {
        val d = JsonParser.parseString(Http.get("https://api.tvmaze.com/singlesearch/shows?q=${enc(title)}&embed=cast")).asJsonObject
        val img = d.getAsJsonObject("image")
        val cast = d.getAsJsonObject("_embedded")?.getAsJsonArray("cast")?.mapNotNull { it.asJsonObject }.orEmpty().take(14).map {
            val p = it.getAsJsonObject("person"); val c = it.getAsJsonObject("character")
            Person(p?.s("name").orEmpty(), c?.s("name").orEmpty(), p?.getAsJsonObject("image")?.s("medium").orEmpty())
        }
        val rate = d.getAsJsonObject("rating")?.s("average")?.toDoubleOrNull() ?: 0.0
        return TmdbInfo(
            html(d.s("summary")), img?.s("original").orEmpty().ifEmpty { img?.s("medium").orEmpty() }.replace("http://", "https://"), cast.map { it.name }, rate,
            genres = d.getAsJsonArray("genres")?.map { it.asString }.orEmpty(), year = d.s("premiered").take(4),
            minutes = d.s("averageRuntime").toIntOrNull() ?: d.s("runtime").toIntOrNull() ?: 0, people = cast,
            country = d.getAsJsonObject("network")?.getAsJsonObject("country")?.s("name").orEmpty(), language = d.s("language")
        )
    }

    private fun itunes(title: String): TmdbInfo? {
        val s = JsonParser.parseString(Http.get("https://itunes.apple.com/search?term=${enc(title)}&media=movie&entity=movie&country=TR&limit=1")).asJsonObject
        val r = s.getAsJsonArray("results")?.firstOrNull()?.asJsonObject ?: return null
        val art = r.s("artworkUrl100").replace("100x100bb", "600x600bb").replace("http://", "https://")
        return TmdbInfo(
            r.s("longDescription").ifEmpty { r.s("shortDescription") }, art, emptyList(), 0.0,
            genres = listOfNotNull(r.s("primaryGenreName").ifEmpty { null }), year = r.s("releaseDate").take(4),
            minutes = ((r.s("trackTimeMillis").toLongOrNull() ?: 0L) / 60000).toInt(), creator = r.s("artistName"), country = r.s("country")
        )
    }
}
