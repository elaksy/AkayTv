package com.akay.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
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

    LaunchedEffect(item.key, st.tmdbKey) {
        info = try { withContext(Dispatchers.IO) { Tmdb.fetch(st.tmdbKey, item.title, item.kind == Kind.SERIES) } } catch (e: Exception) { null }
    }
    LaunchedEffect(item.key) {
        if (item.kind == Kind.SERIES && ia) {
            try { eps = withContext(Dispatchers.IO) { Archive.episodes(item.url) } } catch (e: Exception) { err = e.message }
        } else if (item.kind == Kind.SERIES && api != null && item.url.isBlank()) {
            try { eps = withContext(Dispatchers.IO) { api.episodes(item.id) }; season = eps.firstOrNull()?.season ?: 1 } catch (e: Exception) { err = e.message }
        }
    }
    val fav = st.isFav(profile.id, item)
    val image = info?.poster?.ifEmpty { null } ?: item.image.ifEmpty { null }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(340.dp)) {
            AsyncImage(image, null, Modifier.fillMaxSize().background(CardBg), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x55000000), Color(0x00000000), MaterialTheme.colorScheme.background))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(item.title, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val r = info?.rating?.takeIf { it > 0 }?.let { "%.1f".format(it) } ?: item.rating.takeIf { it.isNotBlank() && it != "0" }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r != null) Text("★ $r", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                    Text(if (item.kind == Kind.SERIES) "DİZİ" else "FİLM", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Ink,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(AkaiGradient).padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.kind == Kind.MOVIE || (item.kind == Kind.SERIES && !ia && item.url.isNotBlank())) {
                    val pos = st.progressOf(profile.id, item.key)
                    GradButton(if (busy) "Yükleniyor…" else if (pos > 5000) "▶  Kaldığın yerden" else "▶  Oynat", Modifier.weight(1f)) {
                        if (!ia) onPlay(item.url, item.title, item.key, emptyList())
                        else if (!busy) { busy = true; err = null; scope.launch {
                            try { onPlay(withContext(Dispatchers.IO) { Archive.resolveMovie(item.url) }, item.title, item.key, emptyList()) } catch (e: Exception) { err = e.message ?: "Video adresi alınamadı" }
                            busy = false } }
                    }
                }
                GhostButton(if (fav) "★ Favoride" else "☆ Favori", if (item.kind == Kind.MOVIE || (item.kind == Kind.SERIES && !ia && item.url.isNotBlank())) Modifier else Modifier.weight(1f)) { st.toggleFav(profile.id, item) }
            }
            if (item.kind == Kind.MOVIE) err?.let { Text("Hata: $it", color = MaterialTheme.colorScheme.error) }
            info?.overview?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.85f), lineHeight = 21.sp) }
            info?.cast?.takeIf { it.isNotEmpty() }?.let {
                AkayCard { SectionTitle("Oyuncular"); Spacer(Modifier.height(6.dp)); Text(it.joinToString("  •  "), fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f)) }
            }
            if (st.tmdbKey.isBlank()) Text("İpucu: Ayarlar'a TMDB anahtarı girersen afiş, özet ve oyuncular görünür.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.5f))

            if (item.kind == Kind.SERIES && (ia || (api != null && item.url.isBlank()))) {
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
}
