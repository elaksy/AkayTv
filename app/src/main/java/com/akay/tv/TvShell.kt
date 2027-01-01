package com.akay.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Yeni TV arayüzü: Ayarlar'dan açılır; kapalıyken (varsayılan) eski görünüm aynen kalır. */
const val TV_NEW_KEY = "tvNew"

@Composable
fun tvNewUi(): Boolean = tvMode() && LocalPrefs.current.bool(TV_NEW_KEY, false)

/** Sol menü. Sekme numaraları MainScreen ile aynıdır. */
@Composable
fun TvSideMenu(selected: Int, onSelect: (Int) -> Unit) {
    val iconStyle = LocalPrefs.current.int("iconSet", 2)
    val items = listOf(
        Triple(0, Ic.HOME, "Ana Sayfa"), Triple(1, Ic.LIVE, "Canlı TV"), Triple(2, Ic.MOVIE, "Filmler"),
        Triple(3, Ic.SERIES, "Diziler"), Triple(4, Ic.RADIO, "Radyo"), Triple(6, Ic.ADDON, "Eklentiler"), Triple(5, Ic.SETTINGS, "Ayarlar")
    )
    Column(
        Modifier.width(148.dp).fillMaxHeight().padding(start = 24.dp, top = 8.dp, bottom = 16.dp)
            .panel(18.dp).verticalScroll(rememberScrollState()).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (tab, icon, label) ->
            val on = tab == selected
            val sh = RoundedCornerShape(12.dp)
            Row(
                Modifier.fillMaxWidth().clip(sh).then(if (on) Modifier.background(AkaiGradient) else Modifier)
                    .tvFocus().clickable { onSelect(tab) }.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NeonIcon(icon, iconStyle, 18.dp, on)
                Spacer(Modifier.width(10.dp))
                Text(label, color = if (on) Ink else Color.White, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Ana sayfadaki büyük tanıtım alanı. Afişler dikey olduğu için görsel sağda kırpılmadan durur. */
@Composable
private fun TvBanner(item: Item, onOpen: (Item) -> Unit) {
    Row(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(190.dp).panel(20.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(22.dp), verticalArrangement = Arrangement.Center) {
            Text("★ Öne çıkan", fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.height(6.dp))
            Text(item.title, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            GradButton("▶  Hemen izle") { onOpen(item) }
        }
        AsyncImage(item.image, null, Modifier.fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
    }
}

/** Renkli kategori kutuları. */
@Composable
private fun TvTiles(onNav: (Int) -> Unit) {
    val iconStyle = LocalPrefs.current.int("iconSet", 2)
    val tiles = listOf(
        Triple(1 to Ic.LIVE, "Canlı TV", Color(0xFFD7263D)), Triple(2 to Ic.MOVIE, "Filmler", Color(0xFF7B2FF7)),
        Triple(3 to Ic.SERIES, "Diziler", Color(0xFF1769E0)), Triple(4 to Ic.RADIO, "Radyo", Color(0xFF0E9F6E))
    )
    Row(Modifier.padding(horizontal = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.forEach { (ids, label, color) ->
            Column(
                Modifier.weight(1f).frame(16.dp).background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.35f))))
                    .clickable { onNav(ids.first) }.padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NeonIcon(ids.second, iconStyle, 30.dp)
                Spacer(Modifier.height(6.dp))
                Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

/** Yeni TV ana sayfası: tanıtım alanı, kategori kutuları, ardından mevcut raflar. */
@Composable
fun TvHomeBody(featured: Item?, onOpen: (Item) -> Unit, onNav: (Int) -> Unit, shelves: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (featured != null) item { TvBanner(featured, onOpen) }
        item { TvTiles(onNav) }
        shelves()
    }
}
