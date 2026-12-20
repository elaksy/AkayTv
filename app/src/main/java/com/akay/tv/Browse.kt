package com.akay.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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

@Composable
fun ContentScreen(kind: Kind, cat: Catalog, st: AppState, profile: Profile, radio: Boolean, onOpen: (Item) -> Unit) {
    val pf = st.prefs
    var sel by rememberSaveable(kind, radio) { mutableStateOf("all") }
    var q by rememberSaveable(kind, radio) { mutableStateOf("") }
    var grid by rememberSaveable(kind, radio) { mutableStateOf(if (kind == Kind.LIVE) pf.bool("liveGrid", false) else pf.bool("gridDefault", true)) }
    var sort by rememberSaveable(kind, radio) { mutableIntStateOf(pf.int("sortDef", 0)) }

    val cats = remember(cat, kind, radio) {
        cat.cats[kind].orEmpty().filter { if (kind != Kind.LIVE) true else radioRx.containsMatchIn(it.name) == radio }
    }
    val allowed = remember(cats) { cats.map { it.id }.toSet() }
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

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Ara…") }, shape = RoundedCornerShape(16.dp), leadingIcon = { Text("🔍") })
            SquareBtn(if (grid) "☰" else "▦") { grid = !grid }
            SquareBtn(listOf("⇅", "A-Z", "Yeni")[sort]) { sort = (sort + 1) % 3 }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(sel == "all", { sel = "all" }, { Text("Tümü") }) }
            item { FilterChip(sel == "fav", { sel = "fav" }, { Text("★ Favori") }) }
            items(cats, key = { it.id }) { c -> FilterChip(sel == c.id, { sel = c.id }, { Text(c.name, maxLines = 1) }) }
        }
        Text("${list.size} sonuç", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))

        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Sonuç bulunamadı", color = Color.White.copy(alpha = 0.6f)) }
        } else if (kind == Kind.LIVE && !grid) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.key }) { ch ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).clickable { onOpen(ch) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (pf.bool("showLogos", true)) AsyncImage(ch.image.ifEmpty { null }, null, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Fit)
                        if (pf.bool("showLogos", true)) Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(catName[ch.catId].orEmpty(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { st.toggleFav(profile.id, ch) }) { Text(if (ch.key in favKeys) "★" else "☆", fontSize = 20.sp) }
                    }
                }
            }
        } else if (kind == Kind.LIVE) {
            LazyVerticalGrid(GridCells.Adaptive(100.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.key }) { ChannelTile(it) { onOpen(it) } }
            }
        } else if (grid) {
            LazyVerticalGrid(GridCells.Adaptive(pf.int("posterW", 116).dp - 4.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.key }) { PosterCard(it) { onOpen(it) } }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.key }) { m ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg).clickable { onOpen(m) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(m.image.ifEmpty { null }, null, Modifier.width(56.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(catName[m.catId].orEmpty(), fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1)
                        }
                        TextButton(onClick = { st.toggleFav(profile.id, m) }) { Text(if (m.key in favKeys) "★" else "☆", fontSize = 20.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareBtn(label: String, onClick: () -> Unit) {
    Box(
        Modifier.height(56.dp).widthIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(CardBg).border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 14.sp) }
}
