package com.akay.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Profilim: favoriler, izleme listesi ve izlemeye devam tek sayfada. Mobil ve TV ortak. */
@Composable
fun ProfilePage(st: AppState, profile: Profile, cat: Catalog?, onOpen: (Item) -> Unit, onSwitch: () -> Unit, onSettings: () -> Unit) {
    val all = remember(cat) { cat?.items?.values?.flatten().orEmpty() }
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val wl = st.prefs.csv("wl_${profile.id}")
    val favs = remember(all, favKeys) { all.filter { it.key in favKeys } }
    val watch = remember(all, wl) { all.filter { it.key in wl } }
    // Çocuk profilinde yalnızca süzülmüş katalogda olan içerik gösterilir
    val allowed = remember(all) { all.map { it.key }.toSet() }
    val recents = st.recents[profile.id].orEmpty().filter { !profile.kids || it.key in allowed }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            AkayCard(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile.name, 56.dp, avatar = profile.avatar)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(if (profile.kids) "Çocuk profili" else "Standart profil", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("★ ${favs.size} favori   •   📌 ${watch.size} listede   •   ▶ ${recents.size} son izlenen", fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradButton("Profil değiştir") { onSwitch() }
                    GhostButton("Ayarlar") { onSettings() }
                }
            }
        }
        if (favs.isNotEmpty()) item { Shelf("★ Favorilerim", favs, onOpen) }
        if (watch.isNotEmpty()) item { Shelf("📌 İzleme listem", watch, onOpen) }
        if (recents.isNotEmpty()) item { Shelf("▶ İzlemeye devam et", recents, onOpen) { st.removeRecent(profile.id, it) } }
        if (favs.isEmpty() && watch.isEmpty() && recents.isEmpty()) item {
            Text("Henüz bir şey yok. Kanal, film veya dizileri favorilere ekledikçe burada görünür.", Modifier.padding(24.dp), color = Color.White.copy(alpha = 0.7f))
        }
    }
}
