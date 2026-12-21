@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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

object ScrollMem { val m = HashMap<String, Int>() }

@Composable
fun ContentScreen(kind: Kind, cat: Catalog, st: AppState, profile: Profile, radio: Boolean, onOpen: (Item) -> Unit) {
    val pf = st.prefs
    val tag = "$kind$radio"
    // Görünüm, sıralama ve kategori seçimi kalıcı: içeriğe girip çıkınca aynı kalır
    val mode = pf.int("vm_$tag", if (kind == Kind.LIVE) (if (pf.bool("liveGrid", false)) 1 else 0) else (if (pf.bool("gridDefault", true)) 1 else 0))
    val sort = pf.int("so_$tag", pf.int("sortDef", 0))
    val catMode = pf.int("cm", 0)
    val selRaw = pf.str("sel_$tag", "all")
    var q by remember(tag) { mutableStateOf("") }

    val cats = remember(cat, kind, radio) {
        cat.cats[kind].orEmpty().filter { if (kind != Kind.LIVE) true else radioRx.containsMatchIn(it.name) == radio }
    }
    val allowed = remember(cats) { cats.map { it.id }.toSet() }
    val sel = if (selRaw == "all" || selRaw == "fav" || selRaw in allowed) selRaw else "all"
    fun setSel(v: String) = pf.set("sel_$tag", v)
    val catName = remember(cats) { cats.associate { it.id to it.name } }
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val favFirst = pf.bool("favFirst", false)
    val list = remember(cat, sel, q, favKeys, allowed, sort, favFirst) {
        val l = cat.items[kind].orEmpty().filter {
            it.catId in allowed && (sel == "all" || (sel == "fav" && it.key in favKeys) || sel == it.catId) &&
                (q.isBlank() || it.title.contains(q, true))
        }
        val sorted = when (sort) { 1 -> l.sortedBy { it.title.lowercase() }; 2 -> l.asReversed(); else -> l }
        if (favFirst) sorted.sortedByDescending { it.key in favKeys } else sorted
    }

    val ls = rememberLazyListState(ScrollMem.m["$tag-l"] ?: 0)
    val gs = rememberLazyGridState(ScrollMem.m["$tag-g"] ?: 0)
    DisposableEffect(tag) { onDispose { ScrollMem.m["$tag-l"] = ls.firstVisibleItemIndex; ScrollMem.m["$tag-g"] = gs.firstVisibleItemIndex } }
    var firstRun by remember { mutableStateOf(true) }
    LaunchedEffect(sel, q, sort) { if (firstRun) firstRun = false else { ls.scrollToItem(0); gs.scrollToItem(0) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Ara…") }, shape = RoundedCornerShape(16.dp), leadingIcon = { Text("🔍") })
            SquareBtn(listOf("☰", "▦", "◉")[mode]) { pf.set("vm_$tag", (mode + 1) % 3) }
            SquareBtn(listOf("⇅", "A-Z", "Yeni")[sort]) { pf.set("so_$tag", (sort + 1) % 3) }
            SquareBtn(listOf("🏷▭", "🏷◉", "🏷▦")[catMode]) { pf.set("cm", (catMode + 1) % 3) }
        }
        when (catMode) {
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
            else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(sel == "all", { setSel("all") }, { Text("Tümü") }) }
                item { FilterChip(sel == "fav", { setSel("fav") }, { Text("★ Favori") }) }
                items(cats, key = { it.id }) { c -> FilterChip(sel == c.id, { setSel(c.id) }, { Text(c.name, maxLines = 1) }) }
            }
        }
        Text("${list.size} sonuç", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Sonuç bulunamadı", color = Color.White.copy(alpha = 0.6f)) }
        } else if (mode == 2) {
            LazyVerticalGrid(GridCells.Adaptive(92.dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.key }) { RoundTile(it) { onOpen(it) } }
            }
        } else if (mode == 1) {
            if (kind == Kind.LIVE) LazyVerticalGrid(GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.key }) { ChannelTile(it) { onOpen(it) } }
            } else LazyVerticalGrid(GridCells.Adaptive(pf.int("posterW", 116).dp - 4.dp), Modifier.fillMaxSize(), gs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.key }) { PosterCard(it) { onOpen(it) } }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), ls, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.key }) { ch ->
                    val live = kind == Kind.LIVE
                    Row(Modifier.fillMaxWidth().frame(16.dp).clickable { onOpen(ch) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!live || pf.bool("showLogos", true)) {
                            AsyncImage(ch.image.ifEmpty { null }, null,
                                (if (live) Modifier.size(52.dp) else Modifier.width(56.dp).aspectRatio(2f / 3f)).clip(RoundedCornerShape(12.dp)).background(Color(0xFF23253B)),
                                contentScale = if (live) ContentScale.Fit else ContentScale.Crop)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, maxLines = if (live) 1 else 2, overflow = TextOverflow.Ellipsis)
                            Text(catName[ch.catId].orEmpty(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { st.toggleFav(profile.id, ch) }) { Text(if (ch.key in favKeys) "★" else "☆", fontSize = 20.sp) }
                    }
                }
            }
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
