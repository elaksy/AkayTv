package com.akay.tv

import android.net.Uri
import com.google.gson.JsonParser
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Internet Archive (archive.org) kamu malı / telifsiz film ve dizi arşivi.
 * Liste her açılışta arşivin herkese açık arama API'sinden çekilir; afişler arşivin kapak görsellerinden gelir.
 */
object Archive {
    private val movieCols = listOf(
        "feature_films" to "Uzun Metrajlı Filmler",
        "SciFi_Horror" to "Bilim Kurgu ve Korku",
        "comedy_films" to "Komedi Filmleri",
        "silent_films" to "Sessiz Sinema",
        "film_noir" to "Kara Film (Noir)"
    )
    private val seriesCols = listOf("classic_tv" to "Klasik TV Dizileri")
    private const val ROWS = 200

    @Volatile private var cached: Catalog? = null

    private class Doc(val id: String, val title: String, val year: String)

    private fun search(col: String): List<Doc> {
        val q = Uri.encode("collection:$col AND mediatype:movies")
        val url = "https://archive.org/advancedsearch.php?q=$q&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&sort%5B%5D=downloads+desc&rows=$ROWS&page=1&output=json"
        val docs = JsonParser.parseString(Http.get(url)).asJsonObject.getAsJsonObject("response").get("docs").objs()
        return docs.mapNotNull { d ->
            val id = d.str("identifier"); val t = d.str("title")
            if (id.isBlank() || t.isBlank()) null else Doc(id, t.trim(), d.str("year"))
        }
    }

    fun poster(id: String) = "https://archive.org/services/img/$id"

    fun catalog(): Catalog {
        cached?.let { return it }
        val pool = Executors.newFixedThreadPool(6)
        try {
            val jobs: List<Triple<Kind, Pair<String, String>, Future<List<Doc>>>> =
                movieCols.map { Triple(Kind.MOVIE, it, pool.submit<List<Doc>> { try { search(it.first) } catch (e: Exception) { emptyList() } }) } +
                seriesCols.map { Triple(Kind.SERIES, it, pool.submit<List<Doc>> { try { search(it.first) } catch (e: Exception) { emptyList() } }) }
            val cats = mutableMapOf<Kind, MutableList<Cat>>(Kind.LIVE to mutableListOf(), Kind.MOVIE to mutableListOf(), Kind.SERIES to mutableListOf())
            val items = mutableMapOf<Kind, MutableList<Item>>(Kind.LIVE to mutableListOf(), Kind.MOVIE to mutableListOf(), Kind.SERIES to mutableListOf())
            val seen = HashSet<String>()
            for ((kind, col, f) in jobs) {
                val docs = f.get()
                if (docs.isEmpty()) continue
                cats[kind]!!.add(Cat("ia-${col.first}", col.second))
                for (d in docs) {
                    if (!seen.add(d.id)) continue
                    val title = if (d.year.length == 4 && kind == Kind.MOVIE) "${d.title} (${d.year})" else d.title
                    items[kind]!!.add(Item(kind, "ia-${d.id}", title, poster(d.id), "ia-${col.first}", "ia:${d.id}", "mp4"))
                }
            }
            val c = Catalog(cats, items)
            if (items.values.any { it.isNotEmpty() }) cached = c
            return c
        } finally { pool.shutdown() }
    }

    private class F(val name: String, val format: String, val size: Long)

    private fun files(id: String): List<F> {
        val o = JsonParser.parseString(Http.get("https://archive.org/metadata/$id")).asJsonObject
        return o.get("files").objs().map { F(it.str("name"), it.str("format"), it.str("size").toLongOrNull() ?: 0L) }
            .filter { f -> val n = f.name.lowercase(); (n.endsWith(".mp4") || n.endsWith(".m4v") || n.endsWith(".mkv") || n.endsWith(".webm")) && !n.contains("_thumb") }
    }

    private fun link(id: String, name: String) = "https://archive.org/download/$id/" + Uri.encode(name, "/")

    /** Filmin oynatılabilir adresi: ExoPlayer'ın açabildiği biçimlerden makul boyuttakini seçer. */
    fun resolveMovie(ref: String): String {
        val id = ref.removePrefix("ia:")
        val fs = files(id)
        if (fs.isEmpty()) throw RuntimeException("Bu içerik için oynatılabilir video dosyası bulunamadı")
        val good = fs.filter { it.format.contains("h.264", true) || it.name.lowercase().endsWith(".mp4") }.ifEmpty { fs }
        val ok = good.filter { it.size in 1..1_500_000_000L }
        val pick = if (ok.isNotEmpty()) ok.maxByOrNull { it.size }!! else good.minByOrNull { it.size }!!
        return link(id, pick.name)
    }

    /** Dizi bölümleri: öğedeki video dosyaları ada göre sıralı bölüm olur. */
    fun episodes(ref: String): List<Episode> {
        val id = ref.removePrefix("ia:")
        val fs = files(id)
        val mp4 = fs.filter { it.name.lowercase().let { n -> n.endsWith(".mp4") || n.endsWith(".m4v") } && !it.name.lowercase().endsWith("_512kb.mp4") }
        val use = mp4.ifEmpty { fs }.sortedBy { it.name.lowercase() }
        return use.mapIndexed { i, f ->
            Episode("ia-$id-$i", f.name.substringBeforeLast('.').replace('_', ' '), 1, i + 1, link(id, f.name), poster(id), "")
        }
    }
}
