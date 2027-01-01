package com.akay.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Yeni TV arayüzü: Ayarlar'dan açılır; kapalıyken (varsayılan) eski görünüm aynen kalır. */
const val TV_NEW_KEY = "tvNew"

@Composable
fun tvNewUi(): Boolean = tvMode() && LocalPrefs.current.bool(TV_NEW_KEY, false)

/** Tasarım 1280x720 birim üzerinden çizildi; her ekran çözünürlüğünde aynı oranda görünür. */
@Composable
fun DesignScale(content: @Composable () -> Unit) {
    val m = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
    val unit = minOf(m.widthPixels / 1280f, m.heightPixels / 720f)
    CompositionLocalProvider(LocalDensity provides Density(unit, 1f), content = content)
}

/** Aynı adlı kategorileri toplayan kutular; listede karşılığı yoksa gösterilmez. */
class TvGroup(val label: String, val icon: Int, val rx: Regex, val a: Color, val b: Color)
val TvGroups = listOf(
    TvGroup("Spor", R.drawable.tvi_ball, Regex("spor|sport"), Color(0xFF1FAE4A), Color(0xFF0A7C8C)),
    TvGroup("Belgesel", R.drawable.tvi_globe, Regex("belgesel|documentar"), Color(0xFFE8304A), Color(0xFF7A1FA8)),
    TvGroup("Çocuk", R.drawable.tvi_kid, Regex("çocuk|cocuk|kids"), Color(0xFF8A46E0), Color(0xFF2A58D8)),
    TvGroup("Animasyon", R.drawable.tvi_pad, Regex("animasyon|animation|çizgi"), Color(0xFFD02CB4), Color(0xFF4A2AD0))
)

fun groupItems(cat: Catalog, g: TvGroup): List<Item> = Kind.values().flatMap { k ->
    val ids = cat.cats[k].orEmpty().filter { g.rx.containsMatchIn(CmdParser.clean(it.name)) }.map { it.id }.toSet()
    if (ids.isEmpty()) emptyList() else cat.items[k].orEmpty().filter { it.catId in ids }
}

val SelectFill: Brush get() = Brush.linearGradient(listOf(Color(0xFFB80CF5), Color(0xFF7A06FE), Color(0xFF1C4FE0), Color(0xFF6A10D8)))
val NeonEdge: Brush get() = Brush.linearGradient(listOf(Color(0xFFFF5CF0), Color(0xFFA64BFF), Color(0xFF3FA0FF), Color(0xFFE04BFF)))
val PanelFill: Brush get() = Brush.linearGradient(listOf(Color(0xFF1B1F66), Color(0xFF0A0E39), Color(0xFF0A0B34), Color(0xFF1E0E52)))
val PanelEdge: Brush get() = Brush.linearGradient(listOf(Color(0xFFB45CFF), Color(0xFF3569FF), Color(0xFF4A2FC0), Color(0xFFD13CFF)))

/** Dışa taşan neon ışıması (eski cihazlarda da çalışır). */
fun Modifier.glow(color: Color, radius: Dp, on: Boolean = true): Modifier = if (!on) this else drawBehind {
    for (i in 6 downTo 1) {
        val g = i * 2.5f * density
        drawRoundRect(color.copy(alpha = 0.07f), Offset(-g, -g), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(radius.toPx() + g))
    }
}

fun Modifier.glass(radius: Dp = 16.dp): Modifier {
    val sh = RoundedCornerShape(radius)
    return clip(sh).background(PanelFill).border(1.dp, PanelEdge, sh)
}

/** Kumandayla seçilebilen yüzey: odakta mor-mavi dolgu, neon kenar, ışıma ve hafif büyüme. */
@Composable
fun TvPress(
    modifier: Modifier, radius: Dp = 16.dp, selected: Boolean = false, fill: Brush? = null, edge: Brush? = PanelEdge,
    onClick: () -> Unit, content: @Composable BoxScope.(Boolean) -> Unit
) {
    var focus by remember { mutableStateOf(false) }
    val on = focus || selected
    val sh = RoundedCornerShape(radius)
    val src = remember { MutableInteractionSource() }
    var m = modifier.graphicsLayer { val s = if (focus) 1.06f else 1f; scaleX = s; scaleY = s }
        .glow(Color(0xFFB93CFF), radius, on).clip(sh)
    m = if (on) m.background(SelectFill).border(if (focus) 3.dp else 2.dp, NeonEdge, sh)
    else m.then(if (fill != null) Modifier.background(fill) else Modifier).then(if (edge != null) Modifier.border(1.dp, edge, sh) else Modifier)
    Box(m.onFocusChanged { focus = it.isFocused }.clickable(src, null, onClick = onClick)) { content(on) }
}

@Composable
fun TvIcon(res: Int, size: Dp, modifier: Modifier = Modifier) =
    androidx.compose.foundation.Image(painterResource(res), null, modifier.size(size))

/** Sol menü listesi. Sekme numaraları MainScreen ile aynıdır. */
@Composable
fun TvNavList(selected: Int, word: String, cat: Catalog?, modifier: Modifier, onSelect: (Int) -> Unit, onGroup: (String) -> Unit) {
    val groups = remember(cat) { if (cat == null) emptyList() else TvGroups.filter { groupItems(cat, it).isNotEmpty() } }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        @Composable
        fun row(icon: Int, label: String, on: Boolean, live: Boolean = false, click: () -> Unit) {
            TvPress(Modifier.fillMaxWidth().height(44.dp), 13.dp, on, edge = null, onClick = click) {
                Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvIcon(icon, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (live) { Spacer(Modifier.weight(1f)); Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFFF2A4A))) }
                }
            }
        }
        row(R.drawable.tvi_home, "Ana Sayfa", selected == 0) { onSelect(0) }
        row(R.drawable.tvi_tv, "Canlı TV", selected == 1, true) { onSelect(1) }
        row(R.drawable.tvi_film, "Filmler", selected == 2) { onSelect(2) }
        row(R.drawable.tvi_clap, "Diziler", selected == 3) { onSelect(3) }
        groups.forEach { g -> row(g.icon, g.label, selected == 9 && word == g.label) { onGroup(g.label) } }
        row(R.drawable.tvi_note, "Radyo", selected == 4) { onSelect(4) }
        row(R.drawable.tvi_user, "Profilim", selected == 7) { onSelect(7) }
        row(R.drawable.tvi_apps, "Eklentiler", selected == 6) { onSelect(6) }
        row(R.drawable.tvi_gear, "Ayarlar", selected == 5) { onSelect(5) }
    }
}

/** Ana ekran dışındaki sayfalarda sol menü. */
@Composable
fun TvSideMenu(selected: Int, word: String, cat: Catalog?, onSelect: (Int) -> Unit, onGroup: (String) -> Unit) {
    DesignScale { TvNavList(selected, word, cat, Modifier.width(176.dp).fillMaxHeight().padding(start = 8.dp).background(Color(0xFF03082A)), onSelect, onGroup) }
}

/** Spor, Belgesel gibi kutuların açtığı liste. */
@Composable
fun TvCategory(word: String, cat: Catalog, onOpen: (Item) -> Unit) {
    val list = remember(cat, word) { TvGroups.firstOrNull { it.label == word }?.let { groupItems(cat, it) }.orEmpty() }
    LazyVerticalGrid(GridCells.Adaptive(LocalPrefs.current.int("posterW", 116).dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list, key = { it.key }) { PosterCard(it) { onOpen(it) } }
    }
}
