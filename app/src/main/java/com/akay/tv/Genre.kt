package com.akay.tv

import java.util.IdentityHashMap

private val IC = RegexOption.IGNORE_CASE
private val genreRules: List<Pair<String, Regex>> = listOf(
    "Bilim Kurgu" to Regex("bilim\\s*-?\\s*kurgu|sci\\s*-?\\s*fi|science\\s*fiction|scifi", IC),
    "Aksiyon" to Regex("aksiyon|action|dövüş|dovus|martial", IC),
    "Macera" to Regex("macera|adventure", IC),
    "Fantastik" to Regex("fantastik|fantasy", IC),
    "Korku" to Regex("korku|horror", IC),
    "Gerilim" to Regex("gerilim|thriller|gizem|mystery|suspense", IC),
    "Suç" to Regex("\\bsuç\\b|\\bsuc\\b|crime|polisiye|mafya", IC),
    "Komedi" to Regex("komedi|comedy", IC),
    "Romantik" to Regex("romantik|romance|\\başk\\b|\\bask\\b", IC),
    "Dram" to Regex("\\bdram|drama", IC),
    "Animasyon" to Regex("animasyon|animation|anime|çizgi|cizgi|cartoon|çocuk|cocuk|kids", IC),
    "Belgesel" to Regex("belgesel|document", IC),
    "Savaş" to Regex("savaş|savas|\\bwar\\b", IC),
    "Tarih ve Biyografi" to Regex("tarih|history|biyografi|biograph", IC),
    "Aile" to Regex("\\baile|family", IC),
    "Müzikal" to Regex("müzik|muzik|music", IC),
    "Western" to Regex("western|vahşi batı", IC),
    "Spor" to Regex("\\bspor|sport", IC),
)
val GenreOrder = genreRules.map { it.first } + "Diğer"

fun genreOfName(name: String): String = genreRules.firstOrNull { it.second.containsMatchIn(name) }?.first ?: "Diğer"

private val yearParen = Regex("[\\(\\[]\\s*((?:19|20)\\d{2})\\s*[\\)\\]]")
private val yearTail = Regex("[\\s\\-–:|]((?:19[3-9]\\d|20[0-3]\\d))\\s*$")
private val yearAny = Regex("\\b((?:19[3-9]\\d|20[0-3]\\d))\\b")

/** Başlıktan (öncelikle parantez içi ya da sondaki) ya da kategori adından yayın yılı. */
fun yearOf(title: String, catName: String): Int? =
    yearParen.find(title)?.groupValues?.get(1)?.toInt()
        ?: yearTail.find(title)?.groupValues?.get(1)?.toInt()
        ?: yearAny.find(catName)?.groupValues?.get(1)?.toInt()

private fun yearBucket(y: Int?): Pair<String, Int> = when {
    y == null -> "Yılı bilinmeyen" to -1
    y >= 2000 -> "$y" to y
    y >= 1990 -> "1990'lar" to 1995
    y >= 1980 -> "1980'ler" to 1985
    y >= 1970 -> "1970'ler" to 1975
    else -> "Daha eski" to 1900
}

/** dim: 1 = tür, 2 = yıl. Kaynak kategorilerinden bağımsız yeni kategori listesi ve öğe → kategori eşlemesi üretir. */
fun deriveCats(cat: Catalog, kind: Kind, dim: Int): Pair<List<Cat>, IdentityHashMap<Item, String>> {
    val names = cat.cats[kind].orEmpty().associate { it.id to it.name }
    val map = IdentityHashMap<Item, String>()
    val count = LinkedHashMap<String, Int>()
    val labelOf = HashMap<String, String>()
    val orderOf = HashMap<String, Int>()
    for (it in cat.items[kind].orEmpty()) {
        val cn = names[it.catId].orEmpty()
        val id: String; val label: String; val order: Int
        if (dim == 1) {
            val g = genreOfName(cn)
            id = "g:$g"; label = g; order = GenreOrder.indexOf(g)
        } else {
            val (lb, ord) = yearBucket(yearOf(it.title, cn))
            id = "y:$lb"; label = lb; order = if (ord < 0) Int.MAX_VALUE else -ord
        }
        map[it] = id; count[id] = (count[id] ?: 0) + 1; labelOf[id] = label; orderOf[id] = order
    }
    val cats = count.keys.sortedBy { orderOf[it] ?: 0 }.map { Cat(it, "${labelOf[it]} (${count[it]})") }
    return cats to map
}
