package com.akay.tv

import java.util.IdentityHashMap
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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
    val src = cat.items[kind].orEmpty()
    val map = IdentityHashMap<Item, String>(src.size * 2)
    val count = LinkedHashMap<String, Int>()
    val labelOf = HashMap<String, String>()
    val orderOf = HashMap<String, Int>()
    // Kategori adından tür bir kez hesaplanır (binlerce içerik aynı kategoriyi paylaşır)
    val genreOfCat = HashMap<String, String>()
    for (it in src) {
        val cn = names[it.catId].orEmpty()
        val id: String; val label: String; val order: Int
        if (dim == 1) {
            var g = genreOfCat.getOrPut(it.catId) { genreOfName(cn) }
            if (g == "Diğer") g = GenreCache.get(it.title) ?: genreOfName(it.title)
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

/** Son hesaplanan kategori ayrımları saklanır: kaynak ya da kategori değiştirip geri dönünce anında açılır. */
object DerivedCache {
    private val lru = object : LinkedHashMap<String, Pair<List<Cat>, IdentityHashMap<Item, String>>>(8, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<List<Cat>, IdentityHashMap<Item, String>>>?) = size > 6
    }
    private fun k(cat: Catalog, kind: Kind, dim: Int, ver: Int) = "${System.identityHashCode(cat.items[kind])}|$kind|$dim|$ver"
    @Synchronized fun peek(cat: Catalog, kind: Kind, dim: Int, ver: Int) = lru[k(cat, kind, dim, ver)]
    @Synchronized fun put(cat: Catalog, kind: Kind, dim: Int, ver: Int, v: Pair<List<Cat>, IdentityHashMap<Item, String>>) { lru[k(cat, kind, dim, ver)] = v }
}

/**
 * Kaynak kategorisinden türü anlaşılmayan filmleri/dizileri TMDB'den öğrenir (TMDB anahtarı gerekir).
 * Öğrenilen türler cihazda saklanır; aynı başlık bir daha sorulmaz.
 */
object GenreCache {
    var version by mutableIntStateOf(0)
        private set
    var running by mutableStateOf(false)
        private set
    private val map = ConcurrentHashMap<String, String>()
    private val tried = ConcurrentHashMap.newKeySet<String>()
    private var loaded = false

    private val nonAlnum = Regex("[^\\p{L}\\p{N}]+")
    private val trLocale = java.util.Locale("tr")
    private fun key(title: String) = title.substringBefore('(').substringBefore('[').lowercase(trLocale).replace(nonAlnum, "")
    private fun file(): File? = ListCache.dir?.parentFile?.let { File(it, "genres.tsv") }

    @Synchronized private fun ensureLoaded() {
        if (loaded) return; loaded = true
        try { file()?.takeIf { it.exists() }?.forEachLine { l -> val p = l.split('\t'); if (p.size == 2) map[p[0]] = p[1] } } catch (_: Exception) { }
    }
    fun get(title: String): String? { ensureLoaded(); return map[key(title)] }

    private val tvMap = mapOf(10759 to "Aksiyon", 10765 to "Bilim Kurgu", 10768 to "Savaş", 10762 to "Aile", 10766 to "Dram")
    private val ids = mapOf(28 to "Aksiyon", 12 to "Macera", 16 to "Animasyon", 35 to "Komedi", 80 to "Suç", 99 to "Belgesel", 18 to "Dram", 10751 to "Aile",
        14 to "Fantastik", 36 to "Tarih ve Biyografi", 27 to "Korku", 10402 to "Müzikal", 9648 to "Gerilim", 53 to "Gerilim", 10749 to "Romantik",
        878 to "Bilim Kurgu", 10752 to "Savaş", 37 to "Western")

    /** Başlıkların türünü arka planda öğrenir. Bitince version artar, ekran yeniden gruplar. */
    suspend fun enrich(tmdbKey: String, items: List<Item>, tv: Boolean) {
        if (tmdbKey.isBlank() || running) return
        ensureLoaded()
        val todo = items.map { it.title }.distinctBy { key(it) }.filter { key(it).length >= 2 && !map.containsKey(key(it)) && !tried.contains(key(it)) }.take(800)
        if (todo.isEmpty()) return
        running = true
        try {
            var done = 0
            coroutineScope {
                todo.chunked(4).forEach { chunk ->
                    chunk.map { t -> this@coroutineScope.async(kotlinx.coroutines.Dispatchers.IO) {
                        tried += key(t)
                        try {
                            val r = Tmdb.genreIds(tmdbKey, t, tv)
                            val name = r.firstNotNullOfOrNull { (if (tv) tvMap[it] else null) ?: ids[it] }
                            if (name != null) map[key(t)] = name
                        } catch (_: Exception) { }
                    } }.forEach { it.await() }
                    done += chunk.size
                    if (done % 400 == 0) { save(); version++ }
                    kotlinx.coroutines.delay(150)
                }
            }
        } finally { save(); version++; running = false }
    }
    private fun save() { try { file()?.writeText(map.entries.joinToString("\n") { "${it.key}\t${it.value}" }) } catch (_: Exception) { } }
}


val genericGroups = setOf("diğer", "diger", "genel", "general", "other", "undefined", "tv", "live", "canlı", "canli", "canlı tv", "canli tv", "uncategorized", "tümü", "all")
private val L = "(?<![\\p{L}\\p{N}])"
/** Bozuk bir desen uygulamayı çökertmesin: derlenemezse hiçbir şeyle eşleşmeyen desen döner. */
fun safeRx(p: String, ignoreCase: Boolean = false): Regex = try {
    if (ignoreCase) Regex(p, RegexOption.IGNORE_CASE) else Regex(p)
} catch (e: Throwable) { Regex("(?!x)x") }

private val liveRules: List<Pair<String, Regex>> = listOf(
    "Spor" to safeRx("spor|sport|bein|eurosport|nba|lig\\s?tv|maç|mac tv|fb\\s?tv|gs\\s?tv|bjk\\s?tv|tjk|at yarışı", true),
    "Haber" to safeRx("haber|news|ntv|cnn|tv\\s?100|halk\\s?tv|sözcü|sozcu|bloomberg|ülke\\s?tv|ulke\\s?tv|tele\\s?1|24\\s?tv|flash\\s?haber|euronews|al\\s?jazeera|france\\s?24|dw\\b", true),
    "Çocuk" to safeRx("çocuk|cocuk|kids|cartoon|minika|disney|nick|baby|çizgi|cizgi|duck", true),
    "Müzik" to safeRx("müzik|muzik|music|mtv|kral|number\\s?1|nr\\s?1|power\\s?(türk|turk|tv)|dream\\s?(türk|turk)|radyo\\s?tv", true),
    "Belgesel" to safeRx("belgesel|discovery|nat(ional)?\\s?geo|history|dmax|animal\\s?planet|documentary|\\bviasat", true),
    "Sinema" to safeRx("sinema|cinema|movie|film|hbo|yeşilçam|yesilcam|dizi", true),
    "Dini" to safeRx("diyanet|dini|kuran|semerkand|lalegül|lalegul|hilal|mekke|medine|ilahi", true),
    "Ulusal" to safeRx("${L}trt\\s?(1|2|3|4|türk|turk|world|belgesel)|^\\s*atv|^\\s*a2|show\\s?(tv|turk|max)?\\s*(hd|fhd)?\\s*$|^\\s*star|kanal\\s?d|^\\s*now|^\\s*fox|tv\\s?8|beyaz\\s?tv|kanal\\s?7|tgrt\\s?eu|teve\\s?2|tv\\s?4|kanal\\s?(3|5)|\\bcnn\\s?türk", true),
)

/** Kanal adından Canlı TV kategorisi; eşleşme yoksa null. */
fun liveGroupOf(name: String): String? = liveRules.firstOrNull { it.second.containsMatchIn(name) }?.first
