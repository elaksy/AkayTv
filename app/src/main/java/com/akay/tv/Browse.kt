@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.akay.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.focusRequester
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.itemsIndexed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ScrollMem { val m = HashMap<String, Int>() }
object EpgCache { val m = HashMap<String, Pair<Long, List<Epg>>>(); val gate = kotlinx.coroutines.sync.Semaphore(4) }

@Composable
fun ContentScreen(kind: Kind, cat: Catalog, st: AppState, profile: Profile, radio: Boolean, apiOf: (Item) -> XtreamApi?, onOpen: (Item) -> Unit) {
    val ctx = LocalContext.current
    val pf = st.prefs
    val tag = "$kind$radio"
    // Görünüm, sıralama ve kategori seçimi kalıcı: içeriğe girip çıkınca aynı kalır
    val mode = pf.int("vm_$tag", if (kind == Kind.LIVE) (if (pf.bool("liveGrid", false)) 1 else 0) else (if (pf.bool("gridDefault", true)) 1 else 0))
    val sort = pf.int("so_$tag", pf.int("sortDef", 0))
    val catMode = pf.int("cs_$tag", 3) // 0 çipler, 1 yuvarlak, 2 kartlar, 3 açılır liste, 4 renkli sekme şeridi
    var catDialog by remember { mutableStateOf(false) }
    val cine = kind != Kind.LIVE && pf.int("filmStyle", 1) == 1   // 1 Sinema (yeni), 0 Klasik
    var viewDlg by remember { mutableStateOf(false) }
    val searchFr = remember { androidx.compose.ui.focus.FocusRequester() }
    val selRaw = pf.str("sel_$tag", "all")
    var q by remember(tag) { mutableStateOf("") }

    // Filmler ve diziler: 0 kaynak kategorileri, 1 türe göre (Aksiyon, Bilim Kurgu…), 2 yıla göre
    val dim = if (kind == Kind.LIVE) 0 else pf.int("dm_$tag", 1)
    val genreVer = GenreCache.version
    // Tür/yıl ayrımı arka planda hesaplanır; daha önce hesaplandıysa anında gelir (ekran donmaz)
    val derived by produceState(if (dim == 0) null else DerivedCache.peek(cat, kind, dim, genreVer), cat, kind, dim, genreVer) {
        if (dim == 0) { value = null; return@produceState }
        val hit = DerivedCache.peek(cat, kind, dim, genreVer)
        if (hit != null) { value = hit; return@produceState }
        value = withContext(Dispatchers.Default) { deriveCats(cat, kind, dim) }.also { DerivedCache.put(cat, kind, dim, genreVer, it) }
    }
    val derivedLoading = dim != 0 && derived == null
    // Türü anlaşılmayan içerikler TMDB'den öğrenilir (anahtar girilmişse)
    LaunchedEffect(cat, kind, dim, st.tmdbKey) {
        if (dim == 1 && kind != Kind.LIVE && st.tmdbKey.isNotBlank()) {
            val unknown = withContext(Dispatchers.Default) { deriveCats(cat, kind, 1).second.entries.filter { it.value == "g:Diğer" }.map { it.key } }
            GenreCache.enrich(st.tmdbKey, unknown, kind == Kind.SERIES)
        }
    }
    val cats = remember(cat, kind, radio, derived) {
        derived?.first ?: cat.cats[kind].orEmpty().filter { if (kind != Kind.LIVE) true else radioRx.containsMatchIn(it.name) == radio }
    }
    val idOf: (Item) -> String = remember(derived) { val d = derived; if (d == null) ({ it: Item -> it.catId }) else ({ it: Item -> d.second[it] ?: "" }) }
    val allowed = remember(cats) { cats.map { it.id }.toSet() }
    val sel = if (selRaw == "all" || selRaw == "fav" || selRaw in allowed) selRaw else "all"
    fun setSel(v: String) = pf.set("sel_$tag", v)
    val catName = remember(cats) { cats.associate { it.id to it.name } }
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val favFirst = pf.bool("favFirst", false)
    // Süzme ve sıralama 60 bin içerikte bile ekranı dondurmaması için arka planda yapılır
    var listBusy by remember { mutableStateOf(true) }
    val listAll by produceState(emptyList<Item>(), cat, kind, sel, q, favKeys, allowed, sort, favFirst, idOf, derivedLoading) {
        listBusy = true
        if (derivedLoading) return@produceState
        if (q.isNotBlank()) delay(200)
        value = withContext(Dispatchers.Default) {
            val l = cat.items[kind].orEmpty().filter {
                idOf(it) in allowed && (sel == "all" || (sel == "fav" && it.key in favKeys) || sel == idOf(it)) &&
                    (q.isBlank() || it.title.contains(q, true))
            }
            val sorted = when (sort) { 1 -> l.sortedBy { it.title.lowercase() }; 2 -> l.asReversed(); else -> l }
            if (favFirst) sorted.sortedByDescending { it.key in favKeys } else sorted
        }
        listBusy = false
    }
    // Aynı filmin devamları (Recep İvedik 1-2-3…) ve dizi bölümleri tek kartta toplanır
    val groupOn = kind != Kind.LIVE && pf.bool("grp_$tag", true)
    // Gruplama binlerce başlık üzerinde çalışabildiği için arka planda yapılır (ekran takılmaz)
    var computing by remember { mutableStateOf(false) }
    val grouped by produceState(initialValue = (listAll to emptyMap<String, List<Item>>()), listAll, groupOn) {
        if (!groupOn) { computing = false; value = (listAll to emptyMap()); return@produceState }
        computing = true
        value = try { kotlinx.coroutines.withContext(Dispatchers.Default) { groupItems(listAll, kind) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { (listAll to emptyMap()) }
        computing = false
    }
    val list = grouped.first
    var groupOpen by remember { mutableStateOf<Item?>(null) }
    LaunchedEffect(grouped) { GroupStore.m.putAll(grouped.second) }
    val open: (Item) -> Unit = { onOpen(it) }

    val heroItems = remember(list, sel) {
        if (!cine) emptyList() else list.asSequence().filter { it.image.isNotBlank() }.take(300).toList().shuffled(java.util.Random(sel.hashCode().toLong())).take(8)
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
    }
    fun startVoice() {
        try {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR"))
        } catch (e: Exception) { Toast.makeText(ctx, "Sesli arama bu cihazda desteklenmiyor", Toast.LENGTH_SHORT).show() }
    }
    if (viewDlg) AlertDialog(
        onDismissRequest = { viewDlg = false }, title = { Text("Görünüm") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Liste düzeni", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("☰ Liste", "▦ Izgara", "◉ Yuvarlak").forEachIndexed { i, t -> FilterChip(mode == i, { pf.set("vm_$tag", i) }, { Text(t) }) }
                }
                Text("Sıralama", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Sıra", "A-Z", "Yeni").forEachIndexed { i, t -> FilterChip(sort == i, { pf.set("so_$tag", i) }, { Text(t) }) }
                }
                if (kind != Kind.LIVE) {
                    Text("Kategorilere ayır", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "🎭 Türe göre", 2 to "📅 Yıla göre", 0 to "Kaynak kategorileri").forEach { (v, t) -> FilterChip(dim == v, { pf.set("dm_$tag", v) }, { Text(t) }) }
                    }
                    Text("Düzen", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    FilterChip(groupOn, { pf.set("grp_$tag", !groupOn) }, { Text(if (kind == Kind.SERIES) "Dizileri ve bölümleri grupla" else "Devam filmlerini grupla (1-2-3…)") })
                }
                Text("Kategori gösterimi", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5 to "Dikey panel", 4 to "Renkli şerit", 0 to "Çipler", 1 to "Yuvarlak", 2 to "Kartlar", 3 to "Açılır liste").forEach { (v, t) -> FilterChip(catMode == v, { pf.set("cs_$tag", v) }, { Text(t) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { viewDlg = false }) { Text("Tamam") } }
    )
    if (catDialog) AlertDialog(
        onDismissRequest = { catDialog = false }, title = { Text("Kategori") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                val opts = listOf("all" to "Tümü", "fav" to "★ Favori") + cats.map { it.id to it.name }
                items(opts, key = { it.first }) { o ->
                    Row(Modifier.fillMaxWidth().tvFocus(10.dp).clickable { setSel(o.first); catDialog = false }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(sel == o.first, { setSel(o.first); catDialog = false }); Text(o.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { catDialog = false }) { Text("Kapat") } }
    )

    val ls = rememberLazyListState(ScrollMem.m["$tag-l"] ?: 0)
    val gs = rememberLazyGridState(ScrollMem.m["$tag-g"] ?: 0)
    DisposableEffect(tag) { onDispose { ScrollMem.m["$tag-l"] = ls.firstVisibleItemIndex; ScrollMem.m["$tag-g"] = gs.firstVisibleItemIndex } }
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(sel, q, sort) { if (firstRun) firstRun = false else { ls.scrollToItem(0); gs.scrollToItem(0) } }

    val cmp = compactUi()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tvm = compactUi()
            if (tvm) {
                // Kumandada yazı kutusuna kendiliğinden odaklanıp klavye açılmasın: tamam/OK ile yazma kipine geçilir
                val remote = tvMode()
                var editing by remember { mutableStateOf(false) }
                var seen by remember { mutableStateOf(false) }
                LaunchedEffect(editing) { if (editing) { delay(60); try { searchFr.requestFocus() } catch (e: Exception) { } } }
                Row(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(15.dp)).background(Color(0x33FFFFFF)).tvFocus(15.dp).clickable { editing = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🔍", fontSize = 11.sp); Spacer(Modifier.width(6.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text(if (kind == Kind.LIVE) "Kanal ara" else "Ara…", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                        androidx.compose.foundation.text.BasicTextField(q, { q = it }, Modifier.fillMaxWidth().focusProperties { canFocus = !remote || editing }.focusRequester(searchFr)
                            .onFocusChanged { if (it.isFocused) seen = true else if (seen) { editing = false; seen = false } }, singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White))
                    }
                    Text("🎤", Modifier.clip(RoundedCornerShape(10.dp)).tvFocus(10.dp).clickable { startVoice() }.padding(horizontal = 4.dp), fontSize = 11.sp)
                }
            } else OutlinedTextField(
                q, { q = it }, Modifier.weight(1f).focusRequester(searchFr), singleLine = true, placeholder = { Text(if (kind == Kind.LIVE) "Kanal ara" else "Ara…") },
                shape = RoundedCornerShape(28.dp), leadingIcon = { Text("🔍") },
                trailingIcon = { Text("🎤", Modifier.tvFocus(16.dp).clickable { startVoice() }.padding(10.dp)) }
            )
            Box(Modifier.size(if (tvm) 30.dp else 52.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2F55)).tvFocus(16.dp).clickable { viewDlg = true }, contentAlignment = Alignment.Center) {
                Text("⚙", fontSize = if (tvm) 13.sp else 22.sp)
            }
        }
        if (catMode == 3) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            val curName = when (sel) { "all" -> "Tümü"; "fav" -> "★ Favori"; else -> catName[sel].orEmpty() }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(Color(0xFF2A2F55)).tvFocus(28.dp).clickable { catDialog = true }.padding(horizontal = 18.dp, vertical = if (cmp) 5.dp else 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("☰", fontSize = 18.sp); Spacer(Modifier.width(10.dp))
                Text(curName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = if (cmp) 13.sp else 16.sp)
                Text("▾", fontSize = 16.sp)
            }
        }
        when (if (cine && catMode == 0) 99 else catMode) {
            99 -> SlideChips(listOf("all" to "Tümü", "fav" to "★ Favori") + cats.map { it.id to it.name }, sel, { setSel(it) }, cmp)
            1 -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { CatRound("Tümü", "∞", sel == "all") { setSel("all") } }
                item { CatRound("Favori", "★", sel == "fav") { setSel("fav") } }
                items(cats, key = { it.id }) { c -> CatRound(c.name, c.name.trim().split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase(), sel == c.id) { setSel(c.id) } }
            }
            2 -> Box(Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CatCard("Tümü", sel == "all") { setSel("all") }
                    CatCard("★ Favori", sel == "fav") { setSel("fav") }
                    cats.forEach { c -> CatCard(c.name, sel == c.id) { setSel(c.id) } }
                }
            }
            3, 5 -> {}
            4 -> {
                val tabColors = listOf(0xFF1FA89A, 0xFF2D3A5C, 0xFF2F6FB0, 0xFF1FB36B, 0xFF7B4FD0, 0xFF6B7A86, 0xFFE8663A, 0xFF22B8A6, 0xFF4F7C88)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    PanelTab("🔍", "ARA", Color(tabColors[0]), q.isNotEmpty()) { try { searchFr.requestFocus() } catch (e: Exception) { } }
                    PanelTab("▦", "TÜMÜ", Color(tabColors[1]), sel == "all") { setSel("all") }
                    PanelTab("★", "FAVORİ", Color(tabColors[2]), sel == "fav") { setSel("fav") }
                    cats.forEachIndexed { i, c -> PanelTab(catIcon(c.name), c.name.uppercase(), Color(tabColors[(i + 3) % tabColors.size]), sel == c.id) { setSel(c.id) } }
                }
            }
            else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(sel == "all", { setSel("all") }, { Text("Tümü") }) }
                item { FilterChip(sel == "fav", { setSel("fav") }, { Text("★ Favori") }) }
                items(cats, key = { it.id }) { c -> FilterChip(sel == c.id, { setSel(c.id) }, { Text(c.name, maxLines = 1) }) }
            }
        }
        Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, bottom = 6.dp).panel(20.dp).padding(vertical = 4.dp)) {
        if (catMode == 5) CatRail(cats, sel, cat.items[kind].orEmpty().size, { setSel(it) })
        Column(Modifier.weight(1f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${listAll.size} sonuç" + (if (GenreCache.running) " · türler öğreniliyor…" else "") + (if (computing) " · gruplanıyor…" else if (list.size != listAll.size) " · ${list.size} kart" else ""),
                Modifier.weight(1f), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f)
            )
            if (kind != Kind.LIVE) FilterChip(groupOn, { pf.set("grp_$tag", !groupOn) }, { Text(if (groupOn) "Gruplu ✓" else "Grupla", fontSize = 12.sp) })
        }

        if (derivedLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (list.isEmpty() && (computing || listBusy || listAll.isNotEmpty())) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Sonuç bulunamadı", color = Color.White.copy(alpha = 0.6f)) }
        } else if (mode == 2) {
            LazyVerticalGrid(GridCells.Adaptive(92.dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.key }) { RoundTile(it) { open(it) } }
            }
        } else if (mode == 1) {
            if (kind == Kind.LIVE) LazyVerticalGrid(GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.key }) { ChannelTile(it) { open(it) } }
            } else LazyVerticalGrid(GridCells.Adaptive(((pf.int("posterW", 116) - 4) * (if (cmp) 0.8f else 1f)).dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (cine && q.isBlank() && heroItems.size > 1) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "cinema-hero") { Box(Modifier.layout { m, c -> val p = m.measure(c.copy(maxWidth = c.maxWidth + 32.dp.roundToPx())); layout(c.maxWidth, p.height) { p.place(-16.dp.roundToPx(), 0) } }) { CinemaHero(heroItems, cmp) { open(it) } } }
                items(list, key = { it.key }) { PosterCard(it) { open(it) } }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), ls, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(if (kind == Kind.LIVE) 14.dp else 8.dp)) {
                itemsIndexed(list, key = { _, it -> it.key }) { idx, ch ->
                    if (kind == Kind.LIVE) LiveRow(idx + 1, ch, ch.key in favKeys, apiOf(ch), pf.bool("showEpg", true), pf.bool("showLogos", true), catName[idOf(ch)].orEmpty(),
                        { open(ch) }) { st.toggleFav(profile.id, ch) }
                    else Row(Modifier.fillMaxWidth().frame(16.dp).clickable { open(ch) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(ch.image.ifEmpty { null }, null, Modifier.width(56.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(catName[idOf(ch)].orEmpty(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { st.toggleFav(profile.id, ch) }) { Text(if (ch.key in favKeys) "★" else "☆", fontSize = 20.sp) }
                    }
                }
            }
        }
        }
        }
    }
}

/** Dikey kategori paneli: soldaki liste bağımsız kayar, seçili kategori vurgulanır. */
@Composable
private fun CatRail(cats: List<Cat>, sel: String, total: Int, onSel: (String) -> Unit) {
    val rx = remember { Regex("^(.*) \\((\\d+)\\)$") }
    val st = rememberLazyListState()
    LaunchedEffect(sel) { val i = cats.indexOfFirst { it.id == sel }; if (i >= 0) st.animateScrollToItem((i + 2 - 2).coerceAtLeast(0)) }
    val tvm = compactUi()
    LazyColumn(Modifier.width(if (tvm) 66.dp else 92.dp).fillMaxHeight().padding(start = 8.dp, top = 4.dp), st, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { RailItem("▦", "Tümü", total.toString(), sel == "all", Color(RailColors[0])) { onSel("all") } }
        item { RailItem("★", "Favori", "", sel == "fav", Color(RailColors[1])) { onSel("fav") } }
        itemsIndexed(cats, key = { _, c -> c.id }) { i, c ->
            val m = rx.find(c.name)
            val nm = m?.groupValues?.get(1) ?: c.name; val cnt = m?.groupValues?.get(2).orEmpty()
            RailItem(catIcon(nm), nm, cnt, sel == c.id, Color(RailColors[(i + 2) % RailColors.size])) { onSel(c.id) }
        }
    }
}

private val RailColors = listOf(0xFF2D3A5C, 0xFF2F6FB0, 0xFF1FA89A, 0xFF1FB36B, 0xFF7B4FD0, 0xFFE8663A, 0xFFB8478F, 0xFF4F7C88, 0xFFC9962B)

@Composable
private fun RailItem(icon: String, name: String, count: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val sh = RoundedCornerShape(14.dp)
    val tvm = compactUi()
    Column(
        Modifier.fillMaxWidth().clip(sh).background(if (selected) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.75f))) else Brush.verticalGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.22f))))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else color.copy(alpha = 0.9f), sh).tvFocus(14.dp).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = if (tvm) 3.dp else 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = if (tvm) 11.sp else 16.sp)
        Text(name, Modifier.padding(top = 1.dp), fontSize = if (tvm) 8.sp else 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        if (count.isNotEmpty()) Text(count, fontSize = 9.sp, color = Color.White.copy(alpha = 0.75f))
    }
}

/** Canlı TV satırı: sıra no, logo karosu, kanal adı, şimdi oynayan program ve ilerleme çubuğu. Uzun bas: favori. */
@Composable
private fun LiveRow(no: Int, ch: Item, fav: Boolean, api: XtreamApi?, showEpg: Boolean, showLogo: Boolean, catLabel: String, onClick: () -> Unit, onLong: () -> Unit) {
    var epg by remember(ch.key) { mutableStateOf(EpgCache.m[ch.key]?.second.orEmpty()) }
    LaunchedEffect(ch.key) {
        if (api != null && showEpg) {
            val c = EpgCache.m[ch.key]
            if (c == null || System.currentTimeMillis() - c.first > 300_000) {
                try {
                    val l = EpgCache.gate.withPermit { withContext(Dispatchers.IO) { api.shortEpg(ch.id) } }
                    EpgCache.m[ch.key] = System.currentTimeMillis() to l; epg = l
                } catch (e: Exception) { }
            }
        }
    }
    val now = System.currentTimeMillis() / 1000
    // M3U listelerinde rehber XMLTV dosyasından gelir (Xtream'de API'den)
    Xmltv.setExtra(LocalPrefs.current.str("epgUrls"))
    val xml = if (showEpg) { Xmltv.version; Xmltv.forChannel(ch) } else emptyList()
    val cur = (if (api == null || epg.isEmpty()) xml else epg).firstOrNull { now >= it.start && now < it.stop }
    val tile = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().tvFocus(16.dp).combinedClickable(onClick = onClick, onLongClick = onLong).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (fav) "★" else "$no", Modifier.width(34.dp), fontSize = 14.sp, color = if (fav) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.5f))
        if (showLogo) {
            Box(Modifier.width(78.dp).height(52.dp).clip(tile).background(Color(0xFF262A48)).border(1.dp, Color(0x44FFFFFF), tile).padding(6.dp), contentAlignment = Alignment.Center) {
                Logos.ensure()
                val dbFirst = LocalPrefs.current.int("logoSrc", 0) == 1
                val cands = remember(ch.key, Logos.version, Xmltv.version, dbFirst) {
                    val db = Logos.find(ch)
                    (if (dbFirst) listOf(db, ch.image, Xmltv.logoFor(ch)) else listOf(ch.image, Xmltv.logoFor(ch), db)).filter { it.isNotEmpty() }.distinct()
                }
                var badN by remember(cands) { mutableIntStateOf(0) }
                val logoUrl = cands.getOrNull(badN).orEmpty()
                if (logoUrl.isEmpty()) {
                    val ini = ch.title.split(' ', '-', '.').filter { it.isNotEmpty() && it[0].isLetterOrDigit() }.take(2).joinToString("") { it.take(1) }.uppercase().ifEmpty { "TV" }
                    Text(ini, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f))
                } else AsyncImage(logoUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, onError = { badN++ })
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(ch.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (cur != null) {
                Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(cur.start * 1000)) + "  " + cur.title, fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val frac = ((now - cur.start).toFloat() / (cur.stop - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).background(Color(0x33FFFFFF))) { Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color(0xFF26C6DA))) }
            } else Text(catLabel, fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RoundTile(item: Item, onClick: () -> Unit) {
    Column(Modifier.tvFocus(16.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(item.image.ifEmpty { null }, null, Modifier.size(78.dp).clip(CircleShape).background(Color(0xFF23253B)).border(2.dp, AkaiGradient, CircleShape), contentScale = if (item.kind == Kind.LIVE) ContentScale.Fit else ContentScale.Crop)
        Text(item.title, Modifier.padding(top = 4.dp), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CatRound(name: String, initials: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(66.dp).tvFocus(16.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(if (selected) AkaiGradient else Brush.linearGradient(listOf(CardBg, CardBg))).border(1.dp, if (selected) Color.White else Color(0x33FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(initials, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (selected) Ink else Color.White) }
        Text(name, Modifier.padding(top = 3.dp), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) Color.White else Color.White.copy(alpha = 0.65f))
    }
}

@Composable
private fun CatCard(name: String, selected: Boolean, onClick: () -> Unit) {
    val sh = RoundedCornerShape(12.dp)
    Text(name, Modifier.clip(sh).background(if (selected) Violet.copy(alpha = 0.35f) else CardBg).border(1.dp, if (selected) Violet else Color(0x22FFFFFF), sh).tvFocus(12.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        fontSize = 12.sp, maxLines = 1)
}

@Composable
private fun SquareBtn(label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(56.dp).widthIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(CardBg).border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
            .tvFocus().clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 14.sp) }
}
