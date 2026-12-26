package com.akay.tv

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Başlıktan çıkarılan dizi/film bilgisi: ana ad, sezon ve sıra numarası. */
class Parsed(val base: String, val season: Int, val num: Int)

private val IC = RegexOption.IGNORE_CASE // Kotlin'de UNICODE_CASE de açılır: BÖLÜM / Bölüm aynı sayılır
private val sxe = Regex("\\bS(\\d{1,2})\\s?[EB](\\d{1,3})\\b", IC)
private val seasonA = Regex("\\b(\\d{1,2})\\s*\\.?\\s*(sezon|season|s)\\b", IC)
private val seasonB = Regex("\\b(sezon|season)\\s*(\\d{1,2})\\b", IC)
private val epA = Regex("\\b(\\d{1,3})\\s*\\.?\\s*(b[öo]l[üu]m|episode|ep)\\b", IC)
private val epB = Regex("\\b(b[öo]l[üu]m|episode|ep)\\s*\\.?\\s*(\\d{1,3})\\b", IC)
private val tail = Regex("[\\s:\\-–—|·_.]+$")
private val year = Regex("\\s*[\\(\\[]\\s*(19|20)\\d{2}\\s*[\\)\\]]")
private val lang = Regex("\\b(dublaj|altyaz[ıi]l[ıi]|altyaz[ıi]|t[üu]rk[çc]e|turkce|hd|1080p|720p|4k)\\b", IC)
private val movEnd = Regex("^(.*?)[\\s:\\-–]*\\b(\\d{1,2}|[IVX]{2,4})\\s*$")
private val movMid = Regex("^(.*\\S)\\s+(\\d{1,2})\\s*[:–\\-]\\s*\\S.*$")
private val movKw = Regex("^(.*\\S)[\\s:\\-–]+(?:chapter|part|volume|vol|b[öo]l[üu]m|k[ıi]s[ıi]m)\\.?\\s*(\\d{1,2}|[IVX]{1,4})\\b.*$", IC)
private val ratingPre = Regex("^\\s*[\\(\\[][^\\d\\)\\]]{0,6}\\d{1,2}[.,]\\d\\s*[\\)\\]]\\s*")
private val stop = setOf("the","a","an","of","and","in","on","to","for","bir","ve","ile","bu","de","da","le","la","el","los","las","der","die","das","un","une")
private val nonWord = Regex("[^\\p{L}\\p{N}]+")
private val cache = java.util.concurrent.ConcurrentHashMap<String, Parsed>()

private fun roman(s: String): Int? = when (s.uppercase()) { "I" -> 1; "II" -> 2; "III" -> 3; "IV" -> 4; "V" -> 5; "VI" -> 6; "VII" -> 7; "VIII" -> 8; "IX" -> 9; "X" -> 10; else -> null }

fun parseTitle(title: String, series: Boolean): Parsed = cache.getOrPut((if (series) "s|" else "m|") + title) { parse0(title, series) }

private fun parse0(title: String, series: Boolean): Parsed {
    var t = year.replace(ratingPre.replace(title, ""), "")
    if (series) {
        var season = 1; var ep = 0; var cut = t.length
        fun mark(m: MatchResult?) { if (m != null && m.range.first < cut) cut = m.range.first }
        sxe.find(t)?.let { season = it.groupValues[1].toInt(); ep = it.groupValues[2].toInt(); mark(it) }
        seasonB.find(t)?.let { season = it.groupValues[2].toInt(); mark(it) }
        seasonA.find(t)?.let { season = it.groupValues[1].toInt(); mark(it) }
        epB.find(t)?.let { ep = it.groupValues[2].toInt(); mark(it) }
        epA.find(t)?.let { ep = it.groupValues[1].toInt(); mark(it) }
        val base = lang.replace(t.substring(0, cut), "").replace(tail, "").trim().ifEmpty { title }
        return Parsed(base, season, ep)
    }
    // Film: "Recep İvedik 5", "Rocky IV", "Recep İvedik 8: Veresiye" gibi devam numaraları
    t = lang.replace(t, "").trim()
    movKw.find(t)?.let { m ->
        val n = m.groupValues[2].toIntOrNull() ?: roman(m.groupValues[2]) ?: (if (m.groupValues[2].equals("I", true)) 1 else null)
        val b = m.groupValues[1].replace(tail, "").trim()
        if (n != null && b.length >= 3) return Parsed(b, 1, n)
    }
    movMid.find(t)?.let { m ->
        val b = m.groupValues[1].replace(tail, "").trim()
        if (b.length >= 3) return Parsed(b, 1, m.groupValues[2].toInt())
    }
    movEnd.find(t)?.let { m ->
        val n = m.groupValues[2].toIntOrNull() ?: roman(m.groupValues[2])
        val b = m.groupValues[1].replace(tail, "").trim()
        if (n != null && b.length >= 3) return Parsed(b, 1, n)
    }
    return Parsed(t.replace(tail, "").trim().ifEmpty { title }, 1, 1)
}

// Türkçe harfler (İ/ı/I) aynı sayılır: "Recep İvedik" = "Recep Ivedik"
private fun String.normKey() = replace('İ', 'i').replace('I', 'i').replace('ı', 'i').lowercase().replace(nonWord, " ").trim()

/** Aynı ana ada sahip 2 veya daha fazla öğeyi tek bir "grup" öğesinde toplar. Dönüş: gösterilecek liste ve grup üyeleri. */
private var memoKey = ""
private var memoVal: Pair<List<Item>, Map<String, List<Item>>>? = null

private fun sig(list: List<Item>, kind: Kind): String {
    var h = list.size
    val step = maxOf(1, list.size / 64)
    var i = 0
    while (i < list.size) { h = h * 31 + list[i].key.hashCode(); i += step }
    return "$kind|${list.size}|$h"
}

suspend fun groupItems(list: List<Item>, kind: Kind): Pair<List<Item>, Map<String, List<Item>>> {
    val k = sig(list, kind)
    if (k == memoKey) memoVal?.let { return it }
    val r = groupItems0(list, kind)
    memoKey = k; memoVal = r
    return r
}

private suspend fun groupItems0(list: List<Item>, kind: Kind): Pair<List<Item>, Map<String, List<Item>>> = coroutineScope {
    val series = kind == Kind.SERIES
    val n = list.size
    val parsedArr = arrayOfNulls<Parsed>(n)
    val keyArr = arrayOfNulls<String>(n)
    val parts = 4
    val chunk = (n + parts - 1) / parts
    (0 until parts).map { p ->
        this@coroutineScope.async(kotlinx.coroutines.Dispatchers.Default) {
            for (i in p * chunk until minOf(n, (p + 1) * chunk)) {
                val pr = parseTitle(list[i].title, series)
                parsedArr[i] = pr; keyArr[i] = pr.base.normKey()
            }
        }
    }.forEach { it.await() }
    if (!series) {
        // 2. geçiş: "Açlık Oyunları", "Açlık Oyunları 2 Ateşi Yakalamak", "Açlık Oyunları - The Hunger Games" → ortak ilk kelimeler (en az 2 anlamlı kelime)
        val toks = Array(n) { keyArr[it]!!.split(' ') }
        val cnt = HashMap<String, Int>()
        fun content(t: List<String>, k: Int) = t.take(k).count { it !in stop }
        for (i in 0 until n) {
            val t = toks[i]
            for (k in 1..t.size) if (content(t, k) >= 2) cnt.merge(t.take(k).joinToString(" "), 1, Int::plus)
        }
        val shown = HashMap<String, String>()
        for (i in 0 until n) {
            val t = toks[i]
            var pick = -1
            for (k in 1..t.size) if (content(t, k) >= 2 && (cnt[t.take(k).joinToString(" ")] ?: 0) >= 2) { pick = k; break }
            if (pick < 0) continue
            val pk = t.take(pick).joinToString(" ")
            val old = parsedArr[i]!!
            val rest = t.drop(pick)
            val numTok = rest.firstOrNull { it.length <= 2 && it.all { c -> c.isDigit() } }?.toIntOrNull()
                ?: rest.firstNotNullOfOrNull { roman(it) }
            val num = numTok ?: (if (rest.isEmpty() || old.num > 1) old.num else 1)
            val orig = old.base.split(nonWord).filter { it.isNotEmpty() }
            val disp = shown.getOrPut(pk) { if (orig.size >= pick) orig.take(pick).joinToString(" ") else pk }
            keyArr[i] = pk
            parsedArr[i] = Parsed(disp, 1, num)
        }
    }
    val parsed = java.util.IdentityHashMap<Item, Parsed>(n * 2)
    val byBase = LinkedHashMap<String, MutableList<Item>>()
    val keyOf = java.util.IdentityHashMap<Item, String>(n * 2)
    for (i in 0 until n) {
        val it = list[i]; parsed[it] = parsedArr[i]!!; keyOf[it] = keyArr[i]!!
        byBase.getOrPut(keyArr[i]!!) { mutableListOf() } += it
    }
    val members = HashMap<String, List<Item>>()
    val out = ArrayList<Item>(); val done = HashSet<String>()
    for (it in list) {
        val bk = keyOf.getValue(it)
        val g = byBase.getValue(bk)
        if (g.size < 2) { out += it; continue }
        if (!done.add(bk)) continue
        val sorted = g.sortedWith(compareBy({ parsed.getValue(it).season }, { parsed.getValue(it).num }, { it.title }))
        val first = sorted.first()
        val gid = "grp:$bk"
        members[gid] = sorted
        val cnt = sorted.size
        out += first.copy(id = gid, title = parsed.getValue(first).base + (if (series) "  ·  $cnt bölüm" else "  ·  $cnt film"), url = "", from = "grp", rating = "")
    }
    out to members
}

/** Grup içeriği: filmler numara sırasıyla, diziler sezon ve bölüm sırasıyla. */
@Composable
fun GroupDialog(title: String, members: List<Item>, series: Boolean, onOpen: (Item) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title.substringBefore("  ·  ")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(members, key = { it.key }) { m ->
                    val p = parseTitle(m.title, series)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x22FFFFFF)).tvFocus(12.dp).clickable { onOpen(m) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(m.image.ifEmpty { null }, null, Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (series) (if (p.num > 0) "S${p.season} · Bölüm ${p.num}" else "S${p.season}") else "${p.num}. film", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                            Text(m.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text("▶", fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Kapat") } }
    )
}

/** Gruplanmış kartın üyeleri; Ayrıntı ekranı bölüm/film listesini buradan okur. */
object GroupStore { val m = java.util.concurrent.ConcurrentHashMap<String, List<Item>>() }
