package com.akay.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun kindName(k: Kind) = when (k) { Kind.LIVE -> "Canlı TV"; Kind.MOVIE -> "Film"; Kind.SERIES -> "Dizi" }

/** Açılan her içerik (oynatılan ya da yalnızca ayrıntısına bakılan) buraya yazılır. */
fun addHistory(pf: Prefs, pid: String, item: Item) {
    val old = pf.str("hist_$pid").split('\n').filter { it.isNotEmpty() && it.substringAfter('\t') != item.key }
    pf.set("hist_$pid", (listOf("${System.currentTimeMillis()}\t${item.key}") + old).take(60).joinToString("\n"))
}

private fun history(pf: Prefs, pid: String): List<Pair<Long, String>> =
    pf.str("hist_$pid").split('\n').mapNotNull { l -> l.substringBefore('\t').toLongOrNull()?.let { it to l.substringAfter('\t') } }

/** Alt alta listelerde kullanılan satır. */
@Composable
private fun ResultRow(item: Item, note: String, onClick: () -> Unit) {
    TvPress(Modifier.fillMaxWidth().height(64.dp), 14.dp, fill = PanelFill, edge = null, onClick = onClick) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp, 54.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF23254F))) {
                if (item.image.isBlank()) TvIcon(R.drawable.tvi_tv, 30.dp, Modifier.align(Alignment.Center))
                else AsyncImage(item.image, null, Modifier.fillMaxSize(), contentScale = if (item.kind == Kind.LIVE) ContentScale.Fit else ContentScale.Crop)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(item.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(note, color = Color(0xFFCFCBFF), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvPress(modifier.height(40.dp), 20.dp, on, fill = PanelFill, onClick = onClick) {
        Text(text, Modifier.align(Alignment.Center).padding(horizontal = 18.dp), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    DesignScale {
        Column(Modifier.fillMaxSize().background(Color(0xFF03082A)).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            content()
        }
    }
}

/** Arama: yazı ya da sesle; sonuçlar alt alta. */
@Composable
fun TvSearch(cat: Catalog, onOpen: (Item) -> Unit) {
    var query by rememberSaveableString("")
    var editing by remember { mutableStateOf(false) }
    val input = remember { FocusRequester() }
    val box = remember { FocusRequester() }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it }
    }
    fun speak() {
        try {
            voice.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR"))
        } catch (e: Exception) { editing = true }
    }
    // Kumandanın arama/ses tuşu
    val tick = SearchBus.tick
    LaunchedEffect(tick) {
        if (SearchBus.query.isNotBlank()) { query = SearchBus.query; SearchBus.query = "" }
    }
    LaunchedEffect(Unit) { try { box.requestFocus() } catch (e: Exception) { } }
    LaunchedEffect(editing) { if (editing) { delay(60); try { input.requestFocus() } catch (e: Exception) { } } }
    val results by produceState<List<Item>?>(null, query, cat) {
        val q = query.trim()
        if (q.length < 2) { value = null; return@produceState }
        delay(300)
        value = withContext(Dispatchers.Default) {
            val tr = java.util.Locale("tr")
            val n = q.lowercase(tr)
            Kind.values().asSequence().flatMap { k -> cat.items[k].orEmpty().asSequence() }.filter { it.title.lowercase(tr).contains(n) }.take(80).toList()
        }
    }
    Page("Arama") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPress(Modifier.weight(1f).height(44.dp).focusRequester(box), 22.dp, fill = PanelFill, onClick = { editing = true }) {
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvIcon(R.drawable.tvi_search, 22.dp); Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Film, dizi veya kanal adı yazın", color = Color(0xFFCFCBFF), fontSize = 16.sp)
                        BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                            modifier = Modifier.fillMaxWidth().focusProperties { canFocus = editing }.focusRequester(input))
                    }
                }
            }
            Chip("🎤 Sesle ara", false) { speak() }
            if (query.isNotEmpty()) Chip("Temizle", false) { query = ""; editing = false }
        }
        val r = results
        when {
            r == null -> Text("En az iki harf yazın.", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            r.isEmpty() -> Text("Sonuç bulunamadı.", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp)) {
                items(r, key = { it.key }) { ResultRow(it, kindName(it.kind)) { onOpen(it) } }
            }
        }
    }
}

@Composable
private fun rememberSaveableString(init: String) = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(init) }

/** Geçmiş: izlenenler ve yalnızca bakılanlar, yeniden eskiye. */
@Composable
fun TvHistory(st: AppState, profile: Profile, cat: Catalog, onOpen: (Item) -> Unit) {
    val index by rememberTvIndex(cat)
    val recents = st.recents[profile.id].orEmpty()
    val raw = history(st.prefs, profile.id)
    val rows = remember(index, raw, recents) {
        val ix = index ?: return@remember null
        val watched = recents.map { it.key }.toSet()
        val fmt = java.text.SimpleDateFormat("d MMMM, HH:mm", java.util.Locale("tr", "TR"))
        val logged = raw.mapNotNull { (t, k) -> ix.byKey[k]?.let { it to ((if (k in watched) "İzlendi" else "Bakıldı") + " • " + kindName(it.kind) + " • " + fmt.format(java.util.Date(t))) } }
        // Bu sürümden önce izlenenlerin tarihi tutulmuyordu
        val older = recents.filter { r -> r.key in ix.byKey && logged.none { it.first.key == r.key } }.map { it to ("İzlendi • " + kindName(it.kind)) }
        logged + older
    }
    Page("Geçmiş") {
        when {
            rows == null -> Text("Hazırlanıyor…", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            rows.isEmpty() -> Text("Henüz bir şey izlemediniz.", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            else -> {
                Chip("Geçmişi temizle", false) { st.prefs.set("hist_${profile.id}", ""); st.clearRecents(profile.id) }
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp)) {
                    items(rows, key = { it.first.key }) { (item, note) -> ResultRow(item, note) { onOpen(item) } }
                }
            }
        }
    }
}

/** Favoriler: türe göre ayrılmış. */
@Composable
fun TvFavorites(st: AppState, profile: Profile, cat: Catalog, onOpen: (Item) -> Unit) {
    val index by rememberTvIndex(cat)
    val keys = st.favs[profile.id].orEmpty()
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val all = remember(index, keys) { index?.let { ix -> keys.mapNotNull { ix.byKey[it] } } }
    val radio = index?.radioIds.orEmpty()
    val filters: List<Pair<String, (Item) -> Boolean>> = listOf(
        "Tümü" to { _: Item -> true },
        "Canlı TV" to { i: Item -> i.kind == Kind.LIVE && i.catId !in radio },
        "Filmler" to { i: Item -> i.kind == Kind.MOVIE },
        "Diziler" to { i: Item -> i.kind == Kind.SERIES },
        "Radyo" to { i: Item -> i.kind == Kind.LIVE && i.catId in radio }
    )
    Page("Favoriler") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            filters.forEachIndexed { i, (label, ok) -> Chip("$label (${all?.count(ok) ?: 0})", tab == i) { tab = i } }
        }
        val list = all?.filter(filters[tab].second)
        when {
            list == null -> Text("Hazırlanıyor…", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            list.isEmpty() -> Text("Bu bölümde favori yok.", color = Color(0xFFCFCBFF), fontSize = 15.sp)
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp)) {
                items(list, key = { it.key }) { ResultRow(it, kindName(it.kind)) { onOpen(it) } }
            }
        }
    }
}
