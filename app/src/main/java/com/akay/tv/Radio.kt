package com.akay.tv

import com.google.gson.JsonParser

/** Radyo sekmesi için Türkiye radyoları: herkese açık radio-browser.info dizininden (anahtarsız) okunur. */
object NatRadio {
    private var cache: List<Item>? = null
    val cat = Cat("nat_radio", "📻 Ulusal Radyolar")
    private val hosts = listOf("de1", "nl1", "at1")

    fun load(): List<Item> {
        cache?.let { return it }
        var last: Exception? = null
        for (h in hosts) try {
            val txt = Http.get("https://$h.api.radio-browser.info/json/stations/search?countrycode=TR&order=votes&reverse=true&limit=120&hidebroken=true")
            val seen = HashSet<String>()
            val out = JsonParser.parseString(txt).asJsonArray.mapNotNull { e ->
                val o = e.asJsonObject
                val name = o.str("name").trim(); val url = o.str("url_resolved").ifBlank { o.str("url") }.trim()
                if (name.isEmpty() || !url.startsWith("http") || !seen.add(name.lowercase())) null
                else Item(Kind.LIVE, "nr_" + url.hashCode(), name, o.str("favicon"), cat.id, url = url, acc = "nr")
            }
            if (out.isNotEmpty()) { cache = out; return out }
        } catch (e: Exception) { last = e }
        throw last ?: RuntimeException("Radyo listesi boş")
    }

    fun addTo(c: Catalog, extra: List<Item>): Catalog = Catalog(
        c.cats + (Kind.LIVE to (c.cats[Kind.LIVE].orEmpty() + cat)),
        c.items + (Kind.LIVE to (c.items[Kind.LIVE].orEmpty() + extra))
    )
}
