package com.akay.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val Soft = Color(0xFFCFCBFF)
private val LiveRed = Color(0xFFE0143C)

@Composable
private fun T(text: String, size: TextUnit, color: Color = Color.White, weight: FontWeight = FontWeight.SemiBold, lines: Int = 1, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, fontSize = size, lineHeight = size * 1.15f, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis)

private fun Modifier.at(x: Int, y: Int, w: Int, h: Int) = offset(x.dp, y.dp).size(w.dp, h.dp)

@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(LiveRed).padding(horizontal = 7.dp, vertical = 2.dp)) { T("● CANLI", 11.sp, weight = FontWeight.ExtraBold) }
}

@Composable
private fun Head(icon: Int, title: String, live: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvIcon(icon, 22.dp); Spacer(Modifier.width(6.dp)); T(title, 15.sp, weight = FontWeight.ExtraBold)
        if (live) { Spacer(Modifier.width(8.dp)); LiveBadge() }
    }
}

/** Koyu lacivert zemin; mor, pembe ve mavi ışık yalnız kenarlarda, altta neon dalgalar. */
private fun Modifier.neonBackground(): Modifier = drawWithCache {
    val half = Size(size.width / 2, size.height / 2)
    val bitmap = neonBitmap ?.takeIf { it.width == half.width.toInt() && it.height == half.height.toInt() }
        ?: ImageBitmap(half.width.toInt().coerceAtLeast(1), half.height.toInt().coerceAtLeast(1)).also { bmp ->
            CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bmp), half) { neonPaint() }
            neonBitmap = bmp
        }
    onDrawBehind { drawImage(bitmap, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
}

private var neonBitmap: ImageBitmap? = null

private fun DrawScope.neonPaint() {
    drawRect(Color(0xFF03082A))
    fun light(c: Color, x: Float, y: Float, r: Float) =
        drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(size.width * x, size.height * y), size.width * r), size.width * r, Offset(size.width * x, size.height * y))
    light(Color(0x6B145AFF), 0f, 0f, 0.4f); light(Color(0x579628FF), 1f, 0.05f, 0.4f)
    light(Color(0x73BE14DC), 0.06f, 1f, 0.42f); light(Color(0x8C1E50FF), 0.55f, 1.08f, 0.38f); light(Color(0x6BAA1EF0), 1f, 1f, 0.36f)
    val w = size.width / 1280f; val h = size.height / 720f
    fun wave(c: Color, y0: Float, a: Float, b: Float, y1: Float) {
        val p = Path().apply { moveTo(0f, y0 * h); cubicTo(260 * w, a * h, 520 * w, b * h, 720 * w, 680 * h); cubicTo(920 * w, 620 * h, 1100 * w, 740 * h, 1280 * w, y1 * h) }
        drawPath(p, c.copy(alpha = 0.25f), style = Stroke(10f * w)); drawPath(p, c, style = Stroke(3f * w))
    }
    wave(Color(0xFFD13CFF), 620f, 750f, 600f, 610f); wave(Color(0xFF2F7BFF), 680f, 600f, 760f, 690f)
}

@Composable
fun TvDashboard(
    st: AppState, profile: Profile, cat: Catalog, onOpen: (Item) -> Unit, onNav: (Int) -> Unit,
    onGroup: (String) -> Unit, onAssistant: () -> Unit
) {
    val pf = st.prefs
    // Listeyi tarayan işler arka planda ve katalog başına bir kez yapılır (TvIndex)
    val index by rememberTvIndex(cat)
    val radioIds = index?.radioIds.orEmpty()
    val recents = st.recents[profile.id].orEmpty().let { r -> if (!profile.kids) r else r.filter { index?.byKey?.containsKey(it.key) == true } }
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val wl = pf.csv("wl_${profile.id}")
    val channels = remember(index, recents) {
        val ix = index ?: return@remember emptyList<Item>()
        (recents.filter { it.kind == Kind.LIVE && it.catId !in ix.radioIds }.mapNotNull { ix.byKey[it.key] } + ix.channels).distinctBy { it.key }.take(4)
    }
    val news = index?.news.orEmpty()
    val picks = remember(index, recents, favKeys) {
        val ix = index ?: return@remember emptyList<Item>()
        val seen = recents.map { it.key }.toSet() + favKeys
        val liked = (recents + favKeys.mapNotNull { ix.byKey[it] }).filter { it.kind != Kind.LIVE }.map { it.catId }.toSet()
        val pool = ix.newest.filter { it.key !in seen }
        (pool.filter { it.catId in liked }.shuffled() + pool.take(30).shuffled()).distinctBy { it.key }.take(3)
    }
    val featured = index?.newest?.firstOrNull()
    val resume = recents.firstOrNull { it.kind != Kind.LIVE }
    val groups = TvGroups.filter { index?.groups?.containsKey(it.label) == true }
    var surprise by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { first.requestFocus() } catch (e: Exception) { } }
    var now by remember { mutableStateOf(java.util.Date()) }
    LaunchedEffect(Unit) { while (true) { now = java.util.Date(); kotlinx.coroutines.delay(20_000) } }
    val tr = java.util.Locale("tr", "TR")

    DesignScale {
        Box(Modifier.fillMaxSize().neonBackground(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(1280.dp, 720.dp)) {
                // Üst şerit
                Row(Modifier.at(24, 12, 260, 52), verticalAlignment = Alignment.CenterVertically) {
                    TvIcon(R.drawable.tvi_logo, 48.dp); Spacer(Modifier.width(10.dp))
                    Column {
                        Row { T("Akay ", 26.sp, weight = FontWeight.ExtraBold); T("TV", 26.sp, Color(0xFFFF6BC4), FontWeight.ExtraBold) }
                        T("Sınırsız Eğlence Dünyası", 13.sp, Soft)
                    }
                }
                TvPress(Modifier.at(324, 16, 490, 40), 20.dp, fill = PanelFill, onClick = { onNav(8) }) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvIcon(R.drawable.tvi_search, 22.dp); Spacer(Modifier.width(12.dp)); T("Film, dizi veya kanal ara…", 14.sp, Soft)
                    }
                }
                TvPress(Modifier.at(820, 16, 40, 40), 20.dp, fill = SelectFill, onClick = onAssistant) { TvIcon(R.drawable.tvi_mic, 24.dp, Modifier.align(Alignment.Center)) }
                Column(Modifier.at(1100, 16, 100, 44), horizontalAlignment = Alignment.CenterHorizontally) {
                    T(java.text.SimpleDateFormat("HH:mm", tr).format(now), 19.sp, weight = FontWeight.ExtraBold)
                    T(java.text.SimpleDateFormat("d MMM EEE", tr).format(now), 13.sp, Soft)
                }
                TvPress(Modifier.at(1216, 16, 42, 42), 21.dp, edge = null, onClick = { onNav(7) }) { Avatar(profile.name, 42.dp, avatar = profile.avatar) }

                TvNavList(0, "", cat, Modifier.at(6, 74, 170, 556), onNav, onGroup)

                // Öne çıkan
                Box(Modifier.at(182, 76, 844, 240).glow(Color(0xFF8A3CFF), 16.dp).glass()) {
                    if (featured != null) {
                        AsyncImage(featured.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.4f)
                        AsyncImage(featured.image, null, Modifier.align(Alignment.CenterEnd).padding(end = 60.dp).fillMaxHeight().width(170.dp), contentScale = ContentScale.Crop)
                    }
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xF208062C), 0.4f to Color(0xC008062C), 0.7f to Color.Transparent)))
                    Column(Modifier.padding(start = 28.dp, top = 20.dp).width(430.dp)) {
                        T("★ ÖNE ÇIKAN", 14.sp, Color(0xFFFFD75A), FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        Text(featured?.title ?: "Akay TV", color = Color.White, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (featured != null) Row(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TvPress(Modifier.size(160.dp, 42.dp), 21.dp, fill = SelectFill, edge = NeonEdge, onClick = { onOpen(featured) }) { T("▶  Hemen İzle", 15.sp, weight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.Center)) }
                        TvPress(Modifier.size(160.dp, 42.dp), 21.dp, fill = PanelFill, onClick = { pf.toggleCsv("wl_${profile.id}", featured.key) }) { T(if (featured.key in wl) "✓  Listemde" else "+  Listeme Ekle", 15.sp, modifier = Modifier.align(Alignment.Center)) }
                    }
                }

                // Profil paneli
                Column(Modifier.at(1038, 76, 228, 178).glow(Color(0xFF6D4DFF), 16.dp).glass().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile.name, 44.dp, avatar = profile.avatar); Spacer(Modifier.width(10.dp))
                        Column { T(profile.name, 18.sp, weight = FontWeight.ExtraBold); T(if (profile.kids) "Çocuk profili" else "Standart profil", 13.sp, Color(0xFFFFD75A)) }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf(Triple(R.drawable.tvi_clock, recents.size, "İzlenen"), Triple(R.drawable.tvi_heart, favKeys.size, "Favori"), Triple(R.drawable.tvi_star, wl.size, "Listem")).forEach { (ic, n, l) ->
                            Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) { TvIcon(ic, 24.dp); T("$n", 16.sp, weight = FontWeight.ExtraBold); T(l, 12.sp, Soft) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TvPress(Modifier.fillMaxWidth().height(32.dp), 12.dp, fill = PanelFill, onClick = { onNav(7) }) { T("Profilim  →", 14.sp, modifier = Modifier.align(Alignment.Center)) }
                }
                Row(Modifier.at(1038, 262, 228, 54).glass(), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(14.dp)); TvIcon(R.drawable.tvi_star, 30.dp); Spacer(Modifier.width(10.dp))
                    Column { T("Akay TV", 15.sp, weight = FontWeight.ExtraBold); T("Her yerde seninle!", 13.sp, Soft) }
                }

                // Kategoriler
                class Tile(val label: String, val icon: Int, val a: Color, val b: Color, val click: () -> Unit)
                val tiles = listOf(
                    Tile("Canlı TV", R.drawable.tvi_tv, Color(0xFFA43CFF), Color(0xFF3C0F90)) { onNav(1) },
                    Tile("Filmler", R.drawable.tvi_film, Color(0xFF3B3F9E), Color(0xFF6A2BD0)) { onNav(2) },
                    Tile("Diziler", R.drawable.tvi_clap, Color(0xFF0A8FE8), Color(0xFF2A46D8)) { onNav(3) }
                ) + groups.map { g -> Tile(g.label, g.icon, g.a, g.b) { onGroup(g.label) } } + listOf(
                    Tile("Radyo", R.drawable.tvi_note, Color(0xFF0CC4A0), Color(0xFF1668D0)) { onNav(4) },
                    Tile("Diğer", R.drawable.tvi_apps, Color(0xFF48509C), Color(0xFF3A2470)) { onNav(12) }
                )
                Row(Modifier.at(182, 330, 1084, 88), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.forEachIndexed { i, t ->
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            TvPress(Modifier.fillMaxSize().then(if (i == 0) Modifier.focusRequester(first) else Modifier), 16.dp,
                                fill = Brush.verticalGradient(0f to t.a, 0.65f to Color(0xFF16185C), 1f to t.b), edge = Brush.linearGradient(listOf(t.a, Color(0xFF5FA8FF), t.b)), onClick = t.click) {
                                Box(Modifier.fillMaxWidth().height(34.dp).background(Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color.Transparent))))
                                T(t.label, 15.sp, weight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp))
                            }
                            // İkon kartın üstüne taşar
                            TvIcon(t.icon, 66.dp, Modifier.align(Alignment.TopCenter).offset(y = (-7).dp))
                            if (i == 0) LiveBadge(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-10).dp))
                        }
                    }
                }

                // Canlı TV
                Column(Modifier.at(182, 430, 356, 196).glass().padding(10.dp)) {
                    Head(R.drawable.tvi_tv, "Canlı TV", true)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ch = channels.firstOrNull()
                        Column(Modifier.width(176.dp)) {
                            if (ch != null) {
                                TvPress(Modifier.fillMaxWidth().height(108.dp), 10.dp, fill = PanelFill, onClick = { onOpen(ch) }) {
                                    TvIcon(R.drawable.tvi_tv, 56.dp, Modifier.align(Alignment.Center))
                                    AsyncImage(ch.image.ifEmpty { null }, null, Modifier.fillMaxSize().padding(16.dp), contentScale = ContentScale.Fit)
                                    TvIcon(R.drawable.tvi_play, 30.dp, Modifier.align(Alignment.BottomEnd).padding(4.dp))
                                }
                                T(ch.title, 14.sp, weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
                            } else T("Listede canlı kanal yok", 14.sp, Soft)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            channels.forEach { c ->
                                TvPress(Modifier.fillMaxWidth().height(34.dp), 9.dp, fill = PanelFill, edge = null, onClick = { onOpen(c) }) {
                                    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(22.dp)) { TvIcon(R.drawable.tvi_tv, 22.dp); AsyncImage(c.image.ifEmpty { null }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                                        Spacer(Modifier.width(6.dp)); T(c.title, 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Size özel
                Column(Modifier.at(548, 430, 300, 196).glass().padding(10.dp)) {
                    Head(R.drawable.tvi_star, "Size Özel")
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        picks.forEach { p -> Box(Modifier.weight(1f).height(146.dp)) { Poster(p, Modifier.fillMaxSize()) { onOpen(p) } } }
                        repeat(3 - picks.size) { Spacer(Modifier.weight(1f)) }
                    }
                    if (picks.isEmpty()) T("İzledikçe öneriler burada görünür", 13.sp, Soft, lines = 2)
                }

                // Devam ettir
                Column(Modifier.at(858, 430, 214, 196).glass().padding(10.dp)) {
                    Head(R.drawable.tvi_play, "Devam Ettir")
                    if (resume == null) T("Yarım bıraktığın film ve diziler burada görünür", 13.sp, Soft, lines = 3, modifier = Modifier.padding(top = 12.dp))
                    else {
                        TvPress(Modifier.padding(top = 8.dp).fillMaxWidth().height(108.dp), 11.dp, fill = PanelFill, onClick = { onOpen(resume) }) {
                            AsyncImage(resume.image.ifEmpty { null }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            TvIcon(R.drawable.tvi_play, 34.dp, Modifier.align(Alignment.BottomEnd).padding(5.dp))
                        }
                        T(resume.title, 14.sp, weight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
                        val min = st.progressOf(profile.id, resume.key) / 60_000
                        if (min > 0) T("$min. dakikada kaldın", 13.sp, Soft)
                    }
                }

                // Yenilikler
                Column(Modifier.at(1082, 430, 184, 196).glass().padding(10.dp)) {
                    Head(R.drawable.tvi_star, "Yenilikler")
                    news.forEach { n ->
                        TvPress(Modifier.padding(top = 5.dp).fillMaxWidth().height(46.dp), 9.dp, edge = null, onClick = { onOpen(n) }) {
                            Row(Modifier.fillMaxSize().padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(n.image.ifEmpty { null }, null, Modifier.size(40.dp, 42.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF23254F)), contentScale = ContentScale.Crop)
                                Spacer(Modifier.width(7.dp)); T(n.title, 13.sp, lines = 2)
                            }
                        }
                    }
                }

                // Alt şerit
                TvPress(Modifier.at(14, 638, 300, 70), 24.dp, fill = PanelFill, edge = NeonEdge, onClick = onAssistant) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Mascot(58.dp, false); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { T("Akay Asistan", 15.sp, weight = FontWeight.ExtraBold); T("“TRT 1 aç” de, açayım", 13.sp, Soft) }
                        TvIcon(R.drawable.tvi_mic, 24.dp)
                    }
                }
                Row(Modifier.at(336, 638, 612, 70).glass(35.dp).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    @Composable
                    fun dock(icon: Int, label: String, w: Dp = 98.dp, big: Boolean = false, click: () -> Unit) {
                        TvPress(Modifier.size(w, 62.dp), 18.dp, edge = null, onClick = click) {
                            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                TvIcon(icon, if (big) 40.dp else 30.dp); T(label, 13.sp)
                            }
                        }
                    }
                    dock(R.drawable.tvi_search, "Arama") { onNav(8) }
                    dock(R.drawable.tvi_clock, "Geçmiş") { onNav(10) }
                    dock(R.drawable.tvi_dice, "Her Şey Senin İçin", 160.dp, true) { surprise = true }
                    dock(R.drawable.tvi_heart, "Favoriler") { onNav(11) }
                    dock(R.drawable.tvi_apps, "Kategoriler") { onNav(2) }
                }
                TvPress(Modifier.at(970, 638, 296, 70), 24.dp, fill = PanelFill, onClick = { surprise = true }) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvIcon(R.drawable.tvi_dice, 38.dp); Spacer(Modifier.width(10.dp))
                        Column { T("Sınırsız Eğlence", 14.sp, weight = FontWeight.ExtraBold); T("Ne izlesem?  Keşfet →", 13.sp, Soft) }
                    }
                }
            }
        }
    }
    // Pencere ölçeklemenin dışında: eski boyutunda açılır
    if (surprise) SurpriseDialog(cat, radioIds, favKeys, { surprise = false }) { surprise = false; onOpen(it) }
}

@Composable
private fun Poster(item: Item, modifier: Modifier, onClick: () -> Unit) {
    TvPress(modifier, 11.dp, fill = PanelFill, onClick = onClick) {
        AsyncImage(item.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xF007061C))))
        T(item.title, 13.sp, lines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(7.dp))
    }
}
