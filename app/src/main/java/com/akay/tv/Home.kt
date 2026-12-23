package com.akay.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

private fun kindLabel(k: Kind) = when (k) { Kind.LIVE -> "CANLI"; Kind.MOVIE -> "FİLM"; Kind.SERIES -> "DİZİ" }

@Composable
fun HomeScreen(st: AppState, profile: Profile, cat: Catalog, account: Account?, onOpen: (Item) -> Unit, onNav: (Int) -> Unit) {
    val pf = st.prefs
    val recents = st.recents[profile.id].orEmpty()
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val movies = cat.items[Kind.MOVIE].orEmpty()
    val series = cat.items[Kind.SERIES].orEmpty()
    val radioIds = remember(cat) { cat.cats[Kind.LIVE].orEmpty().filter { radioRx.containsMatchIn(it.name) }.map { it.id }.toSet() }
    val live = remember(cat) { cat.items[Kind.LIVE].orEmpty().filter { it.catId !in radioIds }.take(30) }
    val favs = remember(favKeys, cat) { cat.items.values.flatten().filter { it.key in favKeys } }
    val newMovies = remember(cat) { movies.asReversed().take(20) }
    val newSeries = remember(cat) { series.asReversed().take(20) }
    val featured = remember(cat, recents) {
        (recents + movies.asReversed().take(30) + series.asReversed().take(20))
            .filter { it.image.isNotBlank() && it.kind != Kind.LIVE }.distinctBy { it.key }.take(7)
    }
    val moviesByCat = remember(cat) { movies.groupBy { it.catId } }
    val seriesByCat = remember(cat) { series.groupBy { it.catId } }
    val movieShelves = remember(cat) { cat.cats[Kind.MOVIE].orEmpty().filter { (moviesByCat[it.id]?.size ?: 0) >= 1 }.take(4) }
    val seriesShelves = remember(cat) { cat.cats[Kind.SERIES].orEmpty().filter { (seriesByCat[it.id]?.size ?: 0) >= 1 }.take(2) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            Text("Merhaba, ${profile.name} 👋", Modifier.padding(horizontal = 16.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        if (pf.bool("surprise", true) && cat.items.values.any { it.isNotEmpty() }) item {
            var show by remember { mutableStateOf(false) }
            GradButton("🎲  Bana sürpriz yap", Modifier.padding(horizontal = 16.dp).fillMaxWidth()) { show = true }
            if (show) SurpriseDialog(cat, radioIds, favKeys, { show = false }) { show = false; onOpen(it) }
        }
        if (featured.isNotEmpty() && pf.bool("showHero", true)) item { Hero(featured, onOpen) }
        if (pf.bool("showShortcuts", false)) item {
            Column {
            NeonLine(Modifier.padding(horizontal = 16.dp))
            SectionTitle("✦ Kategoriler", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Triple(Ic.LIVE, "Canlı TV", 1), Triple(Ic.MOVIE, "Filmler", 2), Triple(Ic.SERIES, "Diziler", 3), Triple(Ic.RADIO, "Radyo", 4)).forEach { (ic, lb, idx) ->
                    Column(
                        Modifier.weight(1f).frame(16.dp).clickable { onNav(idx) }.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) { NeonIcon(ic, pf.int("iconSet", 2), 30.dp); Spacer(Modifier.height(6.dp)); Text(lb, fontSize = 12.sp) }
                }
            }
            NeonLine(Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
        if (recents.isNotEmpty() && pf.bool("sec_continue", true)) item { Shelf("▶ Devam et", recents, onOpen) { st.removeRecent(profile.id, it) } }
        if (favs.isNotEmpty() && pf.bool("sec_fav", true)) item { Shelf("★ Favorilerim", favs, onOpen) }
        if (live.isNotEmpty() && pf.bool("sec_live", true)) item {
            NeonBox("🔴 Şimdi canlıda") {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(live, key = { it.key }) { ChannelTile(it) { onOpen(it) } }
                }
            }
        }
        if (newMovies.isNotEmpty() && pf.bool("sec_newmovies", true)) item { Shelf("🎬 Yeni eklenen filmler", newMovies, onOpen) }
        if (pf.bool("sec_cats", true)) movieShelves.forEach { c -> item(key = "m" + c.id) { Shelf(c.name, moviesByCat[c.id].orEmpty().take(20), onOpen) } }
        if (newSeries.isNotEmpty() && pf.bool("sec_newseries", true)) item { Shelf("🎞 Yeni eklenen diziler", newSeries, onOpen) }
        if (pf.bool("sec_cats", true)) seriesShelves.forEach { c -> item(key = "s" + c.id) { Shelf(c.name, seriesByCat[c.id].orEmpty().take(20), onOpen) } }
        if (account != null && pf.bool("showAccountCard", true)) item {
            AkayCard(Modifier.padding(horizontal = 16.dp)) {
                SectionTitle("Hesap durumu")
                Spacer(Modifier.height(8.dp))
                Text("${account.name}  •  ${account.type.uppercase()}", color = Color.White.copy(alpha = 0.8f))
                if (account.type == "xtream") Text("Bitiş tarihi: ${fmtExp(st.expiry[account.id].orEmpty())}", color = Color.White.copy(alpha = 0.8f))
                Text("${cat.items[Kind.LIVE].orEmpty().size} kanal • ${movies.size} film • ${series.size} dizi", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Hero(list: List<Item>, onOpen: (Item) -> Unit) {
    val pager = rememberPagerState { list.size }
    LaunchedEffect(list.size) {
        while (list.size > 1) { delay(5000); if (!Power.low) pager.animateScrollToPage((pager.currentPage + 1) % list.size) }
    }
    Column {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(230.dp), contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { i ->
            val it = list[i]
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(CardBg).tvFocus().clickable { onOpen(it) }) {
                AsyncImage(it.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x11000000), Color(0xF007070F)))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(kindLabel(it.kind), Modifier.clip(RoundedCornerShape(6.dp)).background(AkaiGradient).padding(horizontal = 8.dp, vertical = 2.dp),
                        color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(6.dp))
                    Text(it.title, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    GradButton("▶  İzle", Modifier.wrapContentWidth()) { onOpen(it) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(list.size) { i ->
                Box(Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (i == pager.currentPage) 20.dp else 6.dp)
                    .clip(RoundedCornerShape(3.dp)).background(if (i == pager.currentPage) Violet else Color(0x33FFFFFF)))
            }
        }
    }
}

/** Neon çizgili raf çerçevesi: üstte ve altta parlayan çizgi, gradyan kenarlık. */
@Composable
fun NeonBox(title: String, content: @Composable ColumnScope.() -> Unit) {
    val sh = RoundedCornerShape(22.dp)
    val neon = LocalPrefs.current.bool("neonShelves", true)
    Column(
        Modifier.padding(horizontal = 10.dp).then(if (neon) Modifier.clip(sh).background(Color(0x1F0E0F1A)).border(1.6.dp, AkaiGradient, sh) else Modifier).padding(vertical = 8.dp)
    ) {
        if (neon) NeonLine()
        SectionTitle(title, Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        content()
        if (neon) { Spacer(Modifier.height(6.dp)); NeonLine() }
    }
}

@Composable
fun Shelf(title: String, list: List<Item>, onOpen: (Item) -> Unit, onRemove: ((Item) -> Unit)? = null) {
    NeonBox(title) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.key }) { it0 ->
                Box {
                    PosterCard(it0) { onOpen(it0) }
                    if (onRemove != null) Text("✕", Modifier.align(Alignment.TopStart).padding(5.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xDD0E0F1A)).tvFocus(14.dp).clickable { onRemove(it0) }.padding(horizontal = 9.dp, vertical = 4.dp), fontSize = 12.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
fun ChannelTile(item: Item, onClick: () -> Unit) {
    Column(
        Modifier.width(96.dp).frame(16.dp).clickable(onClick = onClick).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AsyncImage(item.image.ifEmpty { null }, null, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Fit)
        Spacer(Modifier.height(6.dp))
        Text(item.title, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun PosterCard(item: Item, onClick: () -> Unit) {
    val pf = LocalPrefs.current
    Box(Modifier.width(pf.int("posterW", 116).dp).aspectRatio(2f / 3f).frame(18.dp).clickable(onClick = onClick)) {
        AsyncImage(item.image.ifEmpty { null }, null, Modifier.fillMaxSize().background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
        if (item.image.isBlank()) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Violet.copy(alpha = 0.45f), Color(0xFF14152A)))), contentAlignment = Alignment.Center) { Text(item.title.take(1).uppercase(), fontSize = 44.sp, fontWeight = FontWeight.Black, color = Color.White.copy(alpha = 0.7f)) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xEE07070F))))
        val r = item.rating.toDoubleOrNull()
        if (r != null && r > 0 && pf.bool("showRating", true)) Text("★ %.1f".format(r), Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC07070F)).padding(horizontal = 6.dp, vertical = 2.dp),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
        Text(item.title, Modifier.align(Alignment.BottomStart).padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

/** Ne izleyeceğine karar veremeyenler için: türe göre rastgele bir film, dizi ya da kanal önerir. */
@Composable
fun SurpriseDialog(cat: Catalog, radioIds: Set<String>, favKeys: Set<String>, onClose: () -> Unit, onOpen: (Item) -> Unit) {
    var filter by remember { mutableIntStateOf(0) } // 0 hepsi, 1 film, 2 dizi, 3 canlı
    var seed by remember { mutableIntStateOf(0) }
    val pool = remember(cat, filter) {
        val m = cat.items[Kind.MOVIE].orEmpty(); val s = cat.items[Kind.SERIES].orEmpty()
        val l = cat.items[Kind.LIVE].orEmpty().filter { it.catId !in radioIds }
        when (filter) { 1 -> m; 2 -> s; 3 -> l; else -> (m + s).ifEmpty { l } }
    }
    // Posteri olanlar öne alınır; böylece öneri daha çok göze hoş gelir
    val pick = remember(pool, seed) {
        val withImg = pool.filter { it.image.isNotBlank() }
        (withImg.ifEmpty { pool }).randomOrNull()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🎲 Bugün bunu izle") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hepsi", "Film", "Dizi", "Canlı").forEachIndexed { i, t -> FilterChip(filter == i, { filter = i }, { Text(t) }) }
                }
                Spacer(Modifier.height(14.dp))
                if (pick == null) Text("Bu türde içerik yok.") else {
                    AsyncImage(pick.image.ifEmpty { null }, null,
                        Modifier.height(210.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height(10.dp))
                    Text(pick.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Text(kindLabel(pick.kind) + (pick.rating.takeIf { it.isNotBlank() && it != "0" }?.let { "  ·  ★ $it" } ?: ""), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                }
            }
        },
        confirmButton = { TextButton(enabled = pick != null, onClick = { pick?.let(onOpen) }) { Text("▶ Aç") } },
        dismissButton = {
            Row {
                TextButton(onClick = { seed++ }) { Text("🎲 Başka") }
                TextButton(onClick = onClose) { Text("Kapat") }
            }
        }
    )
}
