package com.akay.tv

import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DetailScreen(item: Item, st: AppState, profile: Profile, api: XtreamApi?, onBack: () -> Unit, onPlay: (url: String, title: String, key: String, queue: List<QItem>) -> Unit) {
    var info by remember { mutableStateOf<TmdbInfo?>(null) }
    var eps by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var season by remember { mutableIntStateOf(1) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ia = item.url.startsWith("ia:")
    var busy by remember { mutableStateOf(false) }

    val pf = LocalPrefs.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val wlKey = "wl_${profile.id}"
    val inList = item.key in pf.csv(wlKey)
    var fixDialog by remember { mutableStateOf(false) }
    val forced = pf.str("tmdbfix_${item.key}")
    LaunchedEffect(item.key, st.tmdbKey, forced) {
        info = try { withContext(Dispatchers.IO) { Tmdb.fetch(st.tmdbKey, item.title.substringBefore("  ·  "), item.kind == Kind.SERIES, forced) } } catch (e: Exception) { null }
    }
    LaunchedEffect(item.key) {
        if (item.kind == Kind.SERIES && ia) {
            try { eps = withContext(Dispatchers.IO) { Archive.episodes(item.url) } } catch (e: Exception) { err = e.message }
        } else if (item.kind == Kind.SERIES && api != null && item.url.isBlank()) {
            try { eps = withContext(Dispatchers.IO) { api.episodes(item.id) }; season = eps.firstOrNull()?.season ?: 1 } catch (e: Exception) { err = e.message }
        }
    }
    val isGroup = item.from == "grp" && GroupStore.m[item.id].orEmpty().isNotEmpty()
    val gSeries = item.kind == Kind.SERIES
    val ordered = remember(item.id) { GroupStore.m[item.id].orEmpty().sortedWith(compareBy({ parseTitle(it.title, gSeries).season }, { parseTitle(it.title, gSeries).num })) }
    val gQueue = remember(ordered) { ordered.map { QItem(it.title, it.url, it.key) } }
    fun gLabel(m: Item) = parseTitle(m.title, gSeries).let { if (gSeries) (if (it.num > 0) "S${it.season} · Bölüm ${it.num}" else "S${it.season}") else "${it.num}. film" }
    var selIdx by remember(item.id) { mutableIntStateOf(ordered.indexOfLast { st.progressOf(profile.id, it.key) > 5000 }.coerceAtLeast(0)) }
    val fav = st.isFav(profile.id, item)
    val image = info?.poster?.ifEmpty { null } ?: item.image.ifEmpty { null }

    val playFr = remember { androidx.compose.ui.focus.FocusRequester() }
    val tvm = tvMode()
    LaunchedEffect(item.key) { if (tvm) { kotlinx.coroutines.delay(350); try { playFr.requestFocus() } catch (e: Exception) { } } }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(if (tvm) 260.dp else 400.dp)) {
            AsyncImage(info?.backdrop?.ifEmpty { null } ?: image, null, Modifier.fillMaxWidth().height(if (tvm) 200.dp else 300.dp).background(CardBg), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            Box(Modifier.fillMaxWidth().height(if (tvm) 200.dp else 300.dp).background(Brush.verticalGradient(listOf(Color(0x66000000), Color(0x00000000), MaterialTheme.colorScheme.background))))
            Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
                AsyncImage(image, null, Modifier.width(112.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(CardBg), contentScale = ContentScale.Crop)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text(item.title.substringBefore("  ·  "), fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val r = info?.rating?.takeIf { it > 0 }?.let { "%.1f".format(it) } ?: item.rating.takeIf { it.isNotBlank() && it != "0" }
                    val meta = listOfNotNull(
                        info?.year?.takeIf { it.isNotBlank() },
                        info?.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() },
                        r?.let { "★ $it" },
                        info?.minutes?.takeIf { it > 0 }?.let { if (it >= 60) "${it / 60} sa ${it % 60} dk" else "$it dk" }
                    ).ifEmpty { listOf(if (item.kind == Kind.SERIES) "Dizi" else "Film") }
                    Text(meta.joinToString(" · "), fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f), modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            info?.genres?.takeIf { it.isNotEmpty() }?.let { g ->
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    g.forEach { Text(it, Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0x33FFFFFF)).padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 13.sp) }
                }
            }
            if (isGroup) {
                val cm = ordered.getOrNull(selIdx)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GradButton("▶  " + (cm?.let { if (st.progressOf(profile.id, it.key) > 5000) "Devam: " + gLabel(it) else gLabel(it) } ?: "Oynat"), Modifier.focusRequester(playFr)) {
                        cm?.let { onPlay(it.url, it.title, it.key, gQueue.drop(selIdx)) }
                    }
                    GhostButton(if (gSeries) "⏮ Önceki bölüm" else "⏮ Önceki") { if (selIdx > 0) selIdx-- }
                    GhostButton(if (gSeries) "Sonraki bölüm ⏭" else "Sonraki ⏭") { if (selIdx < ordered.lastIndex) selIdx++ }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isGroup && (item.kind == Kind.MOVIE || (item.kind == Kind.SERIES && !ia && item.url.isNotBlank()))) {
                    val pos = st.progressOf(profile.id, item.key)
                    GradButton(if (busy) "Yükleniyor…" else if (pos > 5000) "▶  Kaldığın yerden" else "▶  Oynat", Modifier.weight(1f).focusRequester(playFr)) {
                        if (!ia) onPlay(item.url, item.title, item.key, emptyList())
                        else if (!busy) { busy = true; err = null; scope.launch {
                            try { onPlay(withContext(Dispatchers.IO) { Archive.resolveMovie(item.url) }, item.title, item.key, emptyList()) } catch (e: Exception) { err = e.message ?: "Video adresi alınamadı" }
                            busy = false } }
                    }
                }
                GhostButton(if (fav) "★ Favoride" else "☆ Favori") { st.toggleFav(profile.id, item) }
                GhostButton(if (inList) "✓ Listemde" else "＋ Listem") { pf.toggleCsv(wlKey, item.key) }
            }
            if (item.kind == Kind.MOVIE) err?.let { Text("Hata: $it", color = MaterialTheme.colorScheme.error) }
            info?.overview?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.85f), lineHeight = 21.sp) }
            info?.people?.takeIf { it.isNotEmpty() }?.let { ppl ->
                SectionTitle("Oyuncular")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(ppl) { p ->
                        Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0xFF23253B)), contentAlignment = Alignment.Center) {
                                if (p.photo.isNotEmpty()) AsyncImage(p.photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Text(p.name.take(1), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))
                            }
                            Text(p.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            if (p.role.isNotBlank()) Text(p.role, fontSize = 11.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            info?.let { i ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (i.creator.isNotBlank()) Text((if (item.kind == Kind.SERIES) "Yaratıcı: " else "Yönetmen: ") + i.creator, fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                    if (i.country.isNotBlank()) Text("Ülke: ${i.country}", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                    if (i.language.isNotBlank()) Text("Dil: ${i.language}", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                }
            }
            if (st.tmdbKey.isNotBlank()) Text("Yanlış içerik mi eşleşti? Doğrusunu seç", Modifier.clickable { fixDialog = true }.padding(vertical = 6.dp), fontSize = 13.sp, color = Color(0xFFFFC857))

            if (isGroup) {
                SectionTitle(if (gSeries) "Bölümler" else "Filmler")
                if (gSeries) {
                    val seasons = ordered.map { parseTitle(it.title, true).season }.distinct()
                    var gs by remember(item.id) { mutableIntStateOf(ordered.getOrNull(selIdx)?.let { parseTitle(it.title, true).season } ?: seasons.firstOrNull() ?: 1) }
                    if (seasons.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        seasons.forEach { s -> FilterChip(gs == s, { gs = s }, { Text("Sezon $s") }) }
                    }
                    ordered.forEachIndexed { idx, m ->
                        if (parseTitle(m.title, true).season == gs) GroupRow(m, gLabel(m), idx == selIdx, st.progressOf(profile.id, m.key)) { selIdx = idx; onPlay(m.url, m.title, m.key, gQueue.drop(idx)) }
                    }
                } else ordered.forEachIndexed { idx, m -> GroupRow(m, gLabel(m), idx == selIdx, st.progressOf(profile.id, m.key)) { selIdx = idx; onPlay(m.url, m.title, m.key, gQueue.drop(idx)) } }
            }
            if (!isGroup && item.kind == Kind.SERIES && (ia || (api != null && item.url.isBlank()))) {
                SectionTitle("Bölümler")
                if (api == null && !ia) Text("Dizi bölümleri yalnızca Xtream hesaplarında desteklenir.")
                err?.let { Text("Hata: $it", color = MaterialTheme.colorScheme.error) }
                val seasons = eps.map { it.season }.distinct()
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    seasons.forEach { s -> FilterChip(season == s, { season = s }, { Text("Sezon $s") }) }
                }
                eps.filter { it.season == season }.forEach { e ->
                    val key = "EP:${e.id}"
                    val pos = st.progressOf(profile.id, key)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardBg)
                            .tvFocus().clickable { onPlay(e.url, "${item.title} S${e.season}B${e.num}", key, eps.filter { x -> x.season == season }.map { x -> QItem("${item.title} S${x.season}B${x.num}", x.url, "EP:${x.id}") }) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            AsyncImage(e.image.ifEmpty { null }, null, Modifier.width(110.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                            Text("${e.num}", Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC07070F)).padding(horizontal = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                            if (pos > 5000) Text("▶ ${pos / 60000} dk'da kaldı", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }
    }
    if (fixDialog) {
        var hits by remember { mutableStateOf<List<TmdbHit>?>(null) }
        LaunchedEffect(Unit) { hits = try { withContext(Dispatchers.IO) { Tmdb.search(st.tmdbKey, item.title.substringBefore("  ·  "), item.kind == Kind.SERIES) } } catch (e: Exception) { emptyList() } }
        AlertDialog(onDismissRequest = { fixDialog = false }, confirmButton = { TextButton({ fixDialog = false }) { Text("Kapat") } },
            dismissButton = if (forced.isNotEmpty()) ({ TextButton({ pf.set("tmdbfix_${item.key}", ""); fixDialog = false }) { Text("Otomatiğe dön") } }) else null,
            title = { Text("Doğru içeriği seç") },
            text = {
                val h = hits
                if (h == null) Text("Aranıyor…") else if (h.isEmpty()) Text("Sonuç bulunamadı")
                else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    h.forEach { x ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pf.set("tmdbfix_${item.key}", x.id); fixDialog = false }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(x.poster.ifEmpty { null }, null, Modifier.width(46.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
                            Spacer(Modifier.width(10.dp))
                            Column { Text(x.title, fontSize = 14.sp, maxLines = 2); if (x.year.isNotBlank()) Text(x.year, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f)) }
                        }
                    }
                }
            })
    }
    FloatingBack(onBack, Modifier.align(Alignment.TopStart).focusProperties { down = playFr })
    }
}

@Composable
private fun GroupRow(m: Item, label: String, selected: Boolean, pos: Long, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (selected) Color(0x33FFFFFF) else CardBg)
            .then(if (selected) Modifier.border(1.5.dp, AkaiGradient, RoundedCornerShape(16.dp)) else Modifier)
            .tvFocus().clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(m.image.ifEmpty { null }, null, Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF23253B)), contentScale = ContentScale.Crop)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            Text(m.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            if (pos > 5000) Text("▶ ${pos / 60000} dk'da kaldı", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
        }
        Text("▶", fontSize = 16.sp)
    }
}
