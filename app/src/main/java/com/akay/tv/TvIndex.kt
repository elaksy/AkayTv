package com.akay.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * TV ekranlarının ihtiyaç duyduğu listeler. Büyük listelerde tarama pahalıdır:
 * katalog başına bir kez, arka planda hazırlanır ve saklanır.
 */
class TvIndex(cat: Catalog) {
    val radioIds: Set<String> = cat.cats[Kind.LIVE].orEmpty().filter { radioRx.containsMatchIn(it.name) }.map { it.id }.toSet()
    val byKey: Map<String, Item>
    val groups: Map<String, List<Item>>
    val channels: List<Item> = cat.items[Kind.LIVE].orEmpty().asSequence().filter { it.catId !in radioIds }.take(4).toList()
    val news: List<Item>
    val newest: List<Item>   // görseli olan film ve diziler, yeniden eskiye

    init {
        val keys = HashMap<String, Item>()
        val found = TvGroups.associate { it.label to ArrayList<Item>() }
        Kind.values().forEach { k ->
            val wanted = HashMap<String, MutableList<ArrayList<Item>>>()
            cat.cats[k].orEmpty().forEach { c ->
                val name = CmdParser.clean(c.name)
                TvGroups.forEach { g -> if (g.rx.containsMatchIn(name)) wanted.getOrPut(c.id) { mutableListOf() }.add(found.getValue(g.label)) }
            }
            cat.items[k].orEmpty().forEach { item ->
                keys[item.key] = item
                wanted[item.catId]?.forEach { it.add(item) }
            }
        }
        byKey = keys
        groups = found.filterValues { it.isNotEmpty() }
        val movies = cat.items[Kind.MOVIE].orEmpty(); val series = cat.items[Kind.SERIES].orEmpty()
        news = (movies.takeLast(2).reversed() + series.takeLast(2).reversed()).take(3)
        newest = (movies.asReversed().asSequence().filter { it.image.isNotBlank() }.take(60) +
            series.asReversed().asSequence().filter { it.image.isNotBlank() }.take(30)).toList()
    }

    companion object {
        private var lastCat: Catalog? = null
        private var last: TvIndex? = null
        @Synchronized fun cached(cat: Catalog): TvIndex? = if (lastCat === cat) last else null
        @Synchronized fun build(cat: Catalog): TvIndex = cached(cat) ?: TvIndex(cat).also { lastCat = cat; last = it }
    }
}

/** Hazırsa hemen verir (sayfa geçişinde bekleme yok), değilse arka planda hazırlar. */
@Composable
fun rememberTvIndex(cat: Catalog?): State<TvIndex?> = produceState(cat?.let { TvIndex.cached(it) }, cat) {
    value = cat?.let { c -> TvIndex.cached(c) ?: withContext(Dispatchers.Default) { TvIndex.build(c) } }
}
