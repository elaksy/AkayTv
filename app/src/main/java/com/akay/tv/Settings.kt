package com.akay.tv

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------- Ayar satırları ----------
private val Dim = Color.White.copy(alpha = 0.55f)

@Composable
private fun RowBase(title: String, sub: String = "", onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.tvFocus().clickable(onClick = onClick) else Modifier).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 15.sp)
            if (sub.isNotBlank()) Text(sub, fontSize = 12.sp, color = Dim)
        }
        trailing()
    }
}

@Composable
private fun SetSwitch(pf: Prefs, key: String, def: Boolean, title: String, sub: String = "") {
    val v = pf.bool(key, def)
    RowBase(title, sub, { pf.set(key, !v) }) { Switch(v, { pf.set(key, it) }) }
}

@Composable
private fun SetChoice(pf: Prefs, key: String, def: Int, title: String, options: List<String>, sub: String = "", onChange: (Int) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    val v = pf.int(key, def).coerceIn(0, options.lastIndex)
    RowBase(title, sub, { open = true }) { Text(options[v], color = Violet, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { i, o ->
                    Row(Modifier.fillMaxWidth().tvFocus().clickable { pf.set(key, i); onChange(i); open = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(i == v, { pf.set(key, i); onChange(i); open = false }); Text(o)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Kapat") } }
    )
}

@Composable
private fun SetStepper(pf: Prefs, key: String, def: Int, min: Int, max: Int, step: Int, title: String, unit: String = "", sub: String = "") {
    val v = pf.int(key, def).coerceIn(min, max)
    RowBase(title, sub) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("−", Modifier.clip(CircleShape).background(CardBg).tvFocus().clickable { pf.set(key, (v - step).coerceAtLeast(min)) }.padding(horizontal = 14.dp, vertical = 4.dp), fontSize = 18.sp)
            Text("$v$unit", Modifier.widthIn(min = 56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 14.sp)
            Text("+", Modifier.clip(CircleShape).background(CardBg).tvFocus().clickable { pf.set(key, (v + step).coerceAtMost(max)) }.padding(horizontal = 14.dp, vertical = 4.dp), fontSize = 18.sp)
        }
    }
}

@Composable
private fun SetText(pf: Prefs, key: String, title: String, hint: String = "") {
    var t by remember(key) { mutableStateOf(pf.str(key)) }
    OutlinedTextField(t, { t = it; pf.set(key, it) }, Modifier.fillMaxWidth().padding(vertical = 4.dp), singleLine = true, label = { Text(title) }, placeholder = { Text(hint) }, shape = RoundedCornerShape(12.dp))
}

@Composable
private fun SetAction(title: String, sub: String = "", danger: Boolean = false, onClick: () -> Unit) {
    RowBase(title, sub, onClick) { Text("›", fontSize = 20.sp, color = if (danger) MaterialTheme.colorScheme.error else Dim) }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    AkayCard {
        SectionTitle(title)
        Spacer(Modifier.height(2.dp))
        content()
    }
}

private val Langs = listOf("" to "Otomatik", "tr" to "Türkçe", "en" to "İngilizce", "de" to "Almanca", "fr" to "Fransızca", "ar" to "Arapça", "ru" to "Rusça")

@Composable
private fun SetLang(pf: Prefs, key: String, def: String, title: String) {
    val cur = pf.str(key, def)
    val idx = Langs.indexOfFirst { it.first == cur }.coerceAtLeast(0)
    var open by remember { mutableStateOf(false) }
    RowBase(title, "", { open = true }) { Text(Langs[idx].second, color = Violet, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Langs.forEach { (code, name) ->
                    Row(Modifier.fillMaxWidth().tvFocus().clickable { pf.set(key, code); open = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(code == cur, { pf.set(key, code); open = false }); Text(name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Kapat") } }
    )
}

private suspend fun ping(url: String): String = withContext(Dispatchers.IO) {
    try {
        val u = URL(url.removePrefix("file:").let { if (url.startsWith("http")) url else "http://$it" })
        val t0 = System.currentTimeMillis()
        val c = u.openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000; c.requestMethod = "HEAD"
        c.responseCode
        c.disconnect()
        "${System.currentTimeMillis() - t0} ms"
    } catch (e: Exception) { "ulaşılamadı" }
}

@Composable
fun SettingsScreen(st: AppState, profile: Profile, cat: Catalog?, onSwitch: () -> Unit, onReload: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pf = st.prefs
    var page by rememberSaveable { mutableStateOf("") }
    var addAcc by remember { mutableStateOf(false) }
    var addProf by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val pings = remember { mutableStateMapOf<String, String>() }
    var catKind by rememberSaveable { mutableStateOf("LIVE") }

    BackHandler(page.isNotEmpty()) { page = "" }

    fun pingAll() { st.accounts.forEach { a -> scope.launch { pings[a.id] = "…"; pings[a.id] = ping(if (a.type == "xtream") a.server else a.url) } } }
    LaunchedEffect(page) { if (page == "acc" && pf.bool("autoPing", true)) pingAll() }

    val pages = listOf(
        Triple("code", "🔑", "Kod ekle") to "Kod girerek özel bölümü aç",
        Triple("acc", "📡", "Hesap yönetimi") to "Listeler, profiller, ping ölçümü, sıralama",
        Triple("look", "🎨", "Görünüm ve tema") to "Renk teması, yazı boyutu, açılış sekmesi, poster boyutu",
        Triple("home", "🏠", "Ana sayfa") to "Bölümleri göster / gizle",
        Triple("live", "📺", "Canlı TV") to "Sıralama, EPG, logolar, yeniden bağlanma",
        Triple("play", "▶", "Oynatıcı") to "Oran, hız, jestler, tampon, PiP, harici oynatıcı",
        Triple("subs", "💬", "Altyazı ve ses") to "Dil, boyut, renk, otomatik altyazı",
        Triple("content", "🗂", "İçerik ve kategoriler") to "Kategori gizleme, yetişkin içerik filtresi",
        Triple("data", "☁", "Yedekleme ve veri") to "Yedek, otomatik yedek, önbellek, temizlik, sıfırlama",
        Triple("power", "🔋", "Pil ve performans") to "Düşük güç modu, animasyonlar, sistem pil ayarları",
        Triple("about", "ℹ", "Hakkında") to "Sürüm, gizlilik ve yasal bilgiler"
    )

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (page.isEmpty()) {
            var avDlg by remember { mutableStateOf(false) }
            val curMode = isTvMode(pf, ctx)
            AkayCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile.name, 56.dp, Modifier.tvFocus(28.dp).clickable { avDlg = true }, profile.avatar)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(if (profile.kids) "Çocuk profili · avatara dokun" else "Standart profil · avatara dokun", fontSize = 12.sp, color = Dim)
                    }
                    GhostButton("Değiştir") { onSwitch() }
                }
                Spacer(Modifier.height(12.dp))
                Text("Kullanım türü", fontSize = 12.sp, color = Dim)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple("mobile", "📱", "Mobil"), Triple("tv", "📺", "TV")).forEach { (m, ic, nm) ->
                        val on = (m == "tv") == curMode
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                .background(if (on) androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Violet, Pink)) else androidx.compose.ui.graphics.SolidColor(Color(0x14FFFFFF)))
                                .border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                                .tvFocus(14.dp).clickable { pf.set("uiMode", m) }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ic, fontSize = 22.sp); Spacer(Modifier.width(8.dp))
                            Text(nm, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
            if (avDlg) AlertDialog(
                onDismissRequest = { avDlg = false }, title = { Text("Avatar seç") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        AvatarEmoji.indices.chunked(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { i ->
                                    Avatar("", 44.dp, Modifier.then(if (profile.avatar == i + 1) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                                        .tvFocus(22.dp).clickable { st.setProfileAvatar(profile.id, i + 1); avDlg = false }, i + 1)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton({ avDlg = false }) { Text("Kapat") } }
            )
            pages.forEach { (h, sub) ->
                AkayCard(Modifier.tvFocus().clickable { page = h.first }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(h.second, fontSize = 24.sp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) { Text(h.third, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(sub, fontSize = 12.sp, color = Dim) }
                        Text("›", fontSize = 22.sp, color = Dim)
                    }
                }
            }
        } else {
            val h = pages.first { it.first.first == page }.first
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(52.dp))
                Text("${h.second}  ${h.third}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        when (page) {
            "acc" -> {
                Group("❓ İçerik nasıl eklenir?") {
                    Text("1) Aboneliğin varsa: sağlayıcının verdiği Xtream bilgilerini (sunucu, kullanıcı, şifre) ya da M3U adresini “Liste ekle” ile gir.\n" +
                        "2) Dosyan varsa: “Liste ekle” › Dosya ile .m3u seç.\n" +
                        "3) Hazır yasal içerik: aşağıdaki “Türkiye ulusal kanalları” ve “Telifsiz film arşivi” düğmeleri.\n" +
                        "Eklenen tüm listeler Canlı, Film ve Dizi bölümlerinde birlikte görünür; geçici kapatmak için listenin yanındaki anahtarı kullan.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Group("📡 Listelerim") {
                    st.accounts.forEachIndexed { i, a ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Switch(pf.bool("accOn_${a.id}", true), { pf.set("accOn_${a.id}", it) })
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name)
                                Text((if (a.type == "xtream") "Xtream • bitiş ${fmtExp(st.expiry[a.id].orEmpty())}" else if (a.type == "builtin") "Hazır arşiv" else if (a.type == "json") "JSON" else "M3U") + (pings[a.id]?.let { " • $it" } ?: ""), fontSize = 12.sp, color = Dim)
                            }
                            Text("▲", Modifier.tvFocus().clickable { st.moveAccount(a.id, -1) }.padding(8.dp), color = if (i > 0) Color.White else Color.DarkGray)
                            Text("▼", Modifier.tvFocus().clickable { st.moveAccount(a.id, 1) }.padding(8.dp), color = if (i < st.accounts.lastIndex) Color.White else Color.DarkGray)
                            TextButton(onClick = { confirm = "“${a.name}” silinsin mi?" to { st.removeAccount(a.id) } }) { Text("Sil") }
                        }
                        if (a.type != "builtin") Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("auto" to "Otomatik", "live" to "📺 Canlı", "movie" to "🎬 Film", "series" to "🎞 Dizi").forEach { (k, l) ->
                                FilterChip((a.target ?: "auto") == k, { st.setTarget(a.id, k); onReload() }, { Text(l, fontSize = 12.sp) })
                            }
                        }
                    }
                    if (st.accounts.isEmpty()) Text("Henüz liste eklenmedi.", color = Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GradButton("+ Liste ekle") { addAcc = true }
                        GhostButton("↻ Yenile") { ListCache.forceRefresh(); onReload() }
                        GhostButton("📶 Ping") { pingAll() }
                    }
                    Spacer(Modifier.height(6.dp))
                    Spacer(Modifier.height(4.dp))
                    GhostButton("🇹🇷  Türkiye ulusal kanallarını ekle") { st.addPreset(PresetTr); onReload(); Toast.makeText(ctx, "Eklendi (iptv-org herkese açık liste)", Toast.LENGTH_SHORT).show() }
                    Spacer(Modifier.height(6.dp))
                    GhostButton("🎬  Telifsiz film ve dizi arşivini ekle") { st.addPreset(PresetOpen); onReload(); Toast.makeText(ctx, "Telifsiz arşiv eklendi (internetten yüklenir)", Toast.LENGTH_SHORT).show() }
                    SetSwitch(pf, "autoPing", true, "Otomatik ping ölçümü", "Bu sayfa açılınca sunucu yanıt süresi ölçülür")
                }
                Group("👥 Profiller") {
                    st.profiles.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p.name, 34.dp, avatar = p.avatar)
                            Spacer(Modifier.width(10.dp))
                            Text("${p.name}${if (p.kids) " 🧒" else ""}${if (p.pin.isNotEmpty()) " 🔒" else ""}", Modifier.weight(1f))
                            if (p.id != profile.id) TextButton(onClick = { confirm = "“${p.name}” profili silinsin mi?" to { st.removeProfile(p.id) } }) { Text("Sil") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("+ Profil ekle") { addProf = true }
                }
                Group("🎬 Film / dizi bilgileri") {
                    Text(if (st.tmdbKey.isNotBlank()) "TMDB bağlantısı etkin ✓ (uygulamaya gömülü, değiştirilemez)" else "TMDB anahtarı yok; ücretsiz kaynaklar (TVMaze, iTunes, Vikipedi) kullanılır", fontSize = 13.sp, color = Dim)
                }
            }
            "look" -> {
                ThemePreview(cat, pf.int("iconSet", 2))
                Group("🎨 Renk teması") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Accents.forEachIndexed { i, a ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tvFocus().clickable { pf.set("accent", i); Theme.idx = i }) {
                                Box(Modifier.size(52.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(a.a, a.b)))
                                    .then(if (Theme.idx == i) Modifier.border(3.dp, Color.White, CircleShape) else Modifier))
                                Text(a.name, fontSize = 11.sp, color = if (Theme.idx == i) Color.White else Dim)
                            }
                        }
                    }
                }
                Group("✨ İkonlar ve kartlar") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(Ic.HOME, Ic.LIVE, Ic.MOVIE, Ic.SERIES, Ic.RADIO, Ic.SETTINGS).forEach { NeonIcon(it, pf.int("iconSet", 2), 36.dp) }
                    }
                    SetChoice(pf, "iconSet", 2, "İkon seti", IconSetNames, "Alt menü ve kısayollardaki ikon stili")
                    SetChoice(pf, "barStyle", 0, "Alt menü çizgileri", BarStyleNames, "Alt menü çerçevesinin neon renkleri")
                    SetChoice(pf, "cardStyle", 0, "Kart çerçevesi", listOf("Neon çerçeve", "Cam", "Düz"), "Poster, kanal ve ayar kartlarının görünümü")
                }
                Group("🎨 Uygulama simgesi") {
                    val ictx = LocalContext.current
                    val icur = pf.int("appIcon", 0).coerceIn(0, 6)
                    val icons = listOf(com.akay.tv.R.mipmap.ic_launcher, com.akay.tv.R.drawable.ic_pv_1, com.akay.tv.R.drawable.ic_pv_2, com.akay.tv.R.drawable.ic_pv_3, com.akay.tv.R.drawable.ic_pv_4, com.akay.tv.R.drawable.ic_pv_5, com.akay.tv.R.drawable.ic_pv_6)
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        icons.chunked(4).forEachIndexed { r, rowIcons ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                rowIcons.forEachIndexed { c, res ->
                                    val i = r * 4 + c
                                    Image(androidx.compose.ui.res.painterResource(res), AppIconNames[i],
                                        Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)).tvFocus()
                                            .then(if (icur == i) Modifier.border(3.dp, Color.White, RoundedCornerShape(16.dp)) else Modifier)
                                            .clickable { pf.set("appIcon", i); applyAppIcon(ictx, i) })
                                }
                            }
                        }
                    }
                    Text("Seçilen: " + AppIconNames[icur], color = Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                    Text("Ana ekran simgesi birkaç saniye içinde değişir. Bazı cihazlarda eski kısayolu yeniden eklemek gerekebilir.", color = Dim, fontSize = 11.sp)
                }
                Group("🎛 Oynatıcı düğmeleri") {
                    SetSwitch(pf, "ctlSimple", true, "Sade oynatıcı menüsü", "Ses, Görüntü ve Araçlar gruplarını dokununca açılıp kapanan menülerde toplar")
                    SetChoice(pf, "panelStyle", 1, "Kanal paneli", listOf("Yan liste (klasik)", "Alt şerit: kategori sekmeli"), "Canlı yayında ☰ Kanallar / Menü ile açılan panel")
                    SetChoice(pf, "ctlStyle", 5, "Düğme stili", CtlStyleNames, "Oynatıcının altındaki hız / ses / döndür düğmeleri")
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val pv = listOf("🔉 Ses −", "🔊 Ses +", "⏩ 1x", "💬 Altyazı", "⟳ Döndür", "⛶ Tam ekran")
                        val sty = pf.int("ctlStyle", 5)
                        if (sty == 5) Row(Modifier.clip(RoundedCornerShape(18.dp)).background(CardBg).border(1.dp, AkaiGradient, RoundedCornerShape(18.dp)), verticalAlignment = Alignment.CenterVertically) {
                            pv.forEachIndexed { i, l -> if (i > 0) Text("/", color = if (i % 2 == 0) Violet else Pink, fontSize = 26.sp, fontWeight = FontWeight.Black); CtlSeg(l) { } }
                        } else pv.forEach { CtlChip(sty, it) { } }
                    }
                }
                Group("🔤 Ekran") {
                    SetStepper(pf, "fontScale", 100, 80, 140, 10, "Yazı boyutu", "%", "Tüm uygulamadaki yazıları büyütür / küçültür")
                    SetChoice(pf, "startTab", 0, "Açılış sekmesi", listOf("Ana sayfa", "Canlı TV", "Filmler", "Diziler", "Radyo"), "Uygulama açılınca ilk gösterilen bölüm")
                    SetSwitch(pf, "splashAnim", true, "Açılış animasyonu", "AkayTV logo animasyonunu göster (sonraki açılışta)")
                }
                Group("🖼 Posterler ve listeler") {
                    SetStepper(pf, "posterW", 116, 90, 180, 10, "Poster genişliği", " dp")
                    SetSwitch(pf, "showRating", true, "Puan rozeti", "Posterlerde ★ puanını göster")
                    SetSwitch(pf, "gridDefault", true, "Film/Dizi görünümü: ızgara", "Kapalıysa liste görünümü açılır")
                    SetSwitch(pf, "liveGrid", false, "Canlı TV görünümü: ızgara", "Kapalıysa liste görünümü açılır")
                    SetChoice(pf, "sortDef", 0, "Varsayılan sıralama", listOf("Liste sırası", "A-Z", "En yeni"))
                }
            }
            "home" -> Group("🏠 Ana sayfa bölümleri") {
                SetSwitch(pf, "showHero", true, "Öne çıkanlar (slayt)")
                SetSwitch(pf, "showShortcuts", false, "Kısayol kartları", "Ana sayfada Canlı TV/Filmler/Diziler/Radyo kartları (alt menüde zaten var)")
                SetSwitch(pf, "sec_continue", true, "Devam et")
                SetSwitch(pf, "sec_fav", true, "Favorilerim")
                SetSwitch(pf, "sec_live", true, "Şimdi canlıda")
                SetSwitch(pf, "sec_newmovies", true, "Yeni eklenen filmler")
                SetSwitch(pf, "sec_newseries", true, "Yeni eklenen diziler")
                SetSwitch(pf, "sec_cats", true, "Kategori rafları")
                SetSwitch(pf, "showAccountCard", true, "Hesap durumu kartı")
                SetSwitch(pf, "surprise", true, "Sürpriz düğmesi", "Ana sayfada rastgele film, dizi veya kanal önerir")
                SetSwitch(pf, "neonShelves", true, "Neon çizgili raflar", "Ana sayfadaki rafları parlayan neon çizgilerle çerçeveler")
            }
            "live" -> {
                Group("📺 Kanal listesi") {
                    SetSwitch(pf, "showLogos", true, "Kanal logoları")
                    SetSwitch(pf, "favFirst", false, "Favoriler önce", "Favori kanallar listenin başında görünür")
                    SetSwitch(pf, "natRadio", true, "Ulusal radyolar", "Radyo sekmesine Türkiye radyolarını ekler (radio-browser.info dizini, internet gerekir)")
                    SetChoice(pf, "radioScene", 0, "Radyo ekranı sahnesi", RadioSceneNames, "Radyo çalarken video yerine gösterilir; oynatıcıda da değiştirilebilir")
                    SetChoice(pf, "ambient", 1, "Radyo ekranı ortam sesi", AmbientNames, "Çıtırtı, yağmur, rüzgâr, su sesi; radyonun arkasında kısık çalar (cihazda üretilir)")
                    SetSwitch(pf, "showEpg", true, "EPG göster", "Kanal listesinde ve oynatıcıda şimdi / sonra program bilgisi (Xtream)")
                }
                Group("🔁 Bağlantı") {
                    SetSwitch(pf, "autoRetry", true, "Yayın kesilirse yeniden bağlan")
                    SetStepper(pf, "retrySec", 2, 1, 15, 1, "Yeniden deneme süresi", " sn")
                    SetSwitch(pf, "altChannel", true, "Kanal açılmazsa alternatif öner", "Hata ekranında “Başka kanal” düğmesi")
                    SetStepper(pf, "hideSec", 4, 2, 15, 1, "Bilgi / kontrol çubuğu süresi", " sn", "Kontroller bu sürede otomatik gizlenir")
                }
            }
            "play" -> {
                Group("🎞 Görüntü") {
                    SetChoice(pf, "aspect", 0, "Varsayılan görüntü oranı", listOf("Sığdır", "Doldur", "Yakınlaştır", "16:9", "4:3"))
                    SetChoice(pf, "speed", 100, "Varsayılan hız", listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x"), onChange = { })
                    SetSwitch(pf, "autoFs", false, "Otomatik tam ekran", "Oynatma başlayınca yatay tam ekrana geç")
                    SetSwitch(pf, "pip", true, "Pencere içinde pencere (PiP)", "Uygulamadan çıkınca video küçük pencerede devam eder")
                    SetSwitch(pf, "keepOn", true, "Ekranı açık tut")
                }
                Group("👆 Jestler ve atlama") {
                    SetSwitch(pf, "gestures", true, "Kaydırma jestleri", "Sol yarı: parlaklık • sağ yarı: ses")
                    SetSwitch(pf, "dblTap", true, "Çift dokunarak ileri/geri sar", "Canlı yayında çift dokunma oynat/duraklat")
                    SetSwitch(pf, "holdSpeed", true, "Basılı tutunca 2x hız", "Ekrana basılı tut: 2x oynar, bırakınca normale döner")
                    SetStepper(pf, "seekSec", 10, 5, 60, 5, "Atlama süresi", " sn")
                }
                Group("▶ Oynatma") {
                    SetSwitch(pf, "resume", true, "Kaldığın yerden devam et")
                    SetSwitch(pf, "autoNext", true, "Sonraki bölümü otomatik oynat")
                    SetSwitch(pf, "external", false, "Harici oynatıcı kullan", "Yayınlar VLC, MX Player vb. uygulamada açılır")
                }
                Group("🎮 Kumanda tuşları") {
                    Text("Yön tuşları: odağı hareket ettirir • Tamam: seç / kontrolleri aç\n" +
                        "Oynatıcıda (kontroller gizliyken): ◀ ▶ sar (canlıda ◀ kanal listesi) • ▲ ▼ kanal değiştir • Tamam: kontroller\n" +
                        "Canlı yayında rakam tuşları: kanal numarasına git • CH+/CH−: kanal • ⏯ ⏩ ⏪: medya tuşları • Menü: kanal paneli • Geri: kapat", fontSize = 12.sp, color = Dim)
                }
                Group("⚙ Gelişmiş") {
                    SetSwitch(pf, "fallback", true, "Decoder yedekleme", "Donanım çözücü başarısız olursa yazılım çözücüyü dene")
                    SetSwitch(pf, "dynSched", false, "Verimli oynatma (deneysel)", "Pil kullanımını azaltır. Takılma olursa kapat; değişiklik bir sonraki videoda geçerli")
                    SetStepper(pf, "bufferSec", 50, 15, 120, 5, "Tampon süresi", " sn", "Yüksek değer daha akıcı, ama daha fazla veri kullanır")
                    SetStepper(pf, "connTimeout", 15, 5, 60, 5, "Bağlantı zaman aşımı", " sn")
                    SetText(pf, "ua", "User-Agent (isteğe bağlı)", "boş = varsayılan")
                    Text("Tampon, zaman aşımı ve User-Agent değişiklikleri bir sonraki yayında geçerli olur.", fontSize = 12.sp, color = Dim)
                }
            }
            "subs" -> {
                Group("💬 Altyazı") {
                    SetSwitch(pf, "subOn", false, "Altyazıyı varsayılan aç")
                    SetSwitch(pf, "subOnMute", false, "Sessize alınca otomatik altyazı", "Cihaz sesi 0 iken altyazı açılır")
                    SetLang(pf, "subLang", "tr", "Tercih edilen altyazı dili")
                    SetStepper(pf, "subSize", 100, 60, 200, 10, "Altyazı boyutu", "%")
                    SetChoice(pf, "subColor", 0, "Altyazı rengi", listOf("Beyaz", "Sarı"))
                    SetSwitch(pf, "subBg", true, "Altyazı arka planı")
                }
                Group("🔊 Ses") { SetLang(pf, "audioLang", "tr", "Tercih edilen ses dili") }
            }
            "content" -> {
                Group("🔞 Filtre") {
                    SetSwitch(pf, "hideAdult", false, "Yetişkin içeriğini gizle", "Çocuk profillerinde zaten her zaman açıktır")
                }
                Group("🗂 Kategorileri gizle") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LIVE" to "Canlı", "MOVIE" to "Film", "SERIES" to "Dizi").forEach { (k, n) -> FilterChip(catKind == k, { catKind = k }, { Text(n) }) }
                    }
                    val kind = Kind.valueOf(catKind)
                    val key = "hid_$catKind"
                    val hidden = pf.csv(key)
                    val list = cat?.cats?.get(kind).orEmpty()
                    if (cat == null) Text("Önce bir liste ekleyip yüklenmesini bekle.", color = Dim, fontSize = 13.sp)
                    else {
                        Text("${list.size} görünür kategori • ${hidden.size} gizli", fontSize = 12.sp, color = Dim)
                        if (hidden.isNotEmpty()) GhostButton("Gizlenenleri sıfırla") { pf.set(key, "") }
                    }
                    HiddenCats(pf, key, hidden, list, catKind)
                }
            }
            "data" -> {
                Group("☁ Yedek") {
                    Text("Güvenlik için dışarıya yedek dosyası verilmez. Bilgilerin yalnızca bu cihazda saklanır.", fontSize = 13.sp, color = Dim)
                    Spacer(Modifier.height(8.dp))
                    SetAction("Karşılama seçimini sıfırla", "İlk ekrandaki Mobil / TV seçimi bir sonraki açılışta yeniden sorulur") { pf.set("modeChosen", ""); Toast.makeText(ctx, "Sıfırlandı", Toast.LENGTH_SHORT).show() }
                    SetSwitch(pf, "autoBackup", false, "Haftalık otomatik yedek", "Uygulama açıldığında 7 günde bir cihaza yedek alır")
                    val last = pf.str("lastBackup", "0").toLongOrNull() ?: 0L
                    if (last > 0) {
                        Text("Son otomatik yedek: " + SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(last)), fontSize = 12.sp, color = Dim)
                        GhostButton("Otomatik yedeği geri yükle") {
                            confirm = "Son otomatik yedek geri yüklensin mi?" to {
                                try { st.importJson(File(ctx.filesDir, "auto-backup.json").readText()); onReload() } catch (e: Exception) { Toast.makeText(ctx, "Yedek okunamadı", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                }
                Group("🖼 Önbellek") {
                    SetChoice(pf, "cacheIdx", 1, "Görsel önbellek boyutu", listOf("100 MB", "250 MB", "500 MB", "1 GB"), "Değişiklik uygulama yeniden açılınca geçerli olur")
                    SetAction("Görsel önbelleğini temizle") {
                        ctx.imageLoader.diskCache?.clear(); ctx.imageLoader.memoryCache?.clear()
                        Toast.makeText(ctx, "Önbellek temizlendi", Toast.LENGTH_SHORT).show()
                    }
                }
                Group("🧹 Temizlik") {
                    SetAction("İzleme geçmişini temizle", "“Devam et” bölümü boşalır") { confirm = "İzleme geçmişi silinsin mi?" to { st.clearRecents(profile.id) } }
                    SetAction("İzleme ilerlemelerini sıfırla", "Filmlerde / bölümlerde kaldığın yerler silinir") { confirm = "Tüm ilerlemeler silinsin mi?" to { st.clearProgress() } }
                    SetAction("Favorileri temizle", "Bu profilin favorileri silinir", true) { confirm = "Favoriler silinsin mi?" to { st.clearFavs(profile.id) } }
                    SetAction("Tüm ayarları varsayılana döndür", "Listeler ve profiller silinmez", true) {
                        confirm = "Tüm ayarlar sıfırlansın mı?" to { pf.resetAll(); Theme.idx = 0 }
                    }
                }
            }
            "code" -> {
                var codeTxt by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var codeRefresh by remember { mutableIntStateOf(0) }
                Group("🔑 Kod ekle") {
                    Text("Sana verilen kodu gir. Kod doğruysa kategorilerin en başında ayrı bir bölüm açılır.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.7f))
                    OutlinedTextField(codeTxt, { codeTxt = it }, Modifier.fillMaxWidth().padding(vertical = 6.dp), singleLine = true, label = { Text("Kod") }, shape = RoundedCornerShape(12.dp), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation('★'))
                    GradButton(if (busy) "Kontrol ediliyor…" else "Etkinleştir", Modifier.fillMaxWidth()) {
                        if (!busy && codeTxt.isNotBlank()) { busy = true
                            scope.launch {
                                try {
                                    val title = withContext(Dispatchers.IO) { Codes.activate(st, codeTxt) }
                                    if (title == null) Toast.makeText(ctx, "Kod geçersiz", Toast.LENGTH_LONG).show()
                                    else { Toast.makeText(ctx, "“$title” bölümü açıldı", Toast.LENGTH_LONG).show(); codeTxt = ""; codeRefresh++; onReload() }
                                } catch (e: Exception) { Toast.makeText(ctx, "Kontrol edilemedi: ${e.message}", Toast.LENGTH_LONG).show() }
                                busy = false
                            }
                        }
                    }
                }
                val act = remember(codeRefresh) { pf.csv("codes").toList() }
                if (act.isNotEmpty()) Group("Etkin kodlar") {
                    act.forEach { c ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("🔑  " + "★".repeat(c.length.coerceIn(4, 10)), Modifier.weight(1f))
                            TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { Codes.deactivate(st, c) }; codeRefresh++; onReload() } }) { Text("Kaldır") }
                        }
                    }
                }
            }
            "power" -> {
                LaunchedEffect(pf.str("lowPower"), pf.str("autoLow")) { Power.refresh(ctx, pf) }
                Group("🔋 Pil tasarrufu") {
                    SetSwitch(pf, "lowPower", false, "Düşük güç modu", "Neon animasyonlarını ve ana sayfa otomatik kaydırmasını kapatır")
                    SetSwitch(pf, "autoLow", true, "Pil azalınca otomatik", "Pil %20 ve altına inince ya da telefonun pil tasarrufu açıkken kendiliğinden düşük güç")
                    SetSwitch(pf, "neonAnim", true, "Neon animasyonları", "Alt menü ve raflardaki hareketli çizgiler")
                    SetSwitch(pf, "autoPing", true, "Açılışta liste ping ölçümü", "Kapatırsan arka planda ağ yoklaması yapılmaz")
                    SetSwitch(pf, "keepOn", true, "Oynatırken ekranı açık tut", "Kapatırsan ekran kendi süresinde söner")
                }
                Group("⚙ Sistem ayarları") {
                    SetAction("Pil optimizasyonu ayarları", "AkayTV'yi pil kısıtlamasından muaf tutmak ya da kısıtlamak için") {
                        try { ctx.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { Toast.makeText(ctx, "Ayar açılamadı", Toast.LENGTH_SHORT).show() }
                    }
                    SetAction("Uygulama pil kullanımı", "AkayTV'nin ne kadar pil harcadığını gör") {
                        try { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { Toast.makeText(ctx, "Ayar açılamadı", Toast.LENGTH_SHORT).show() }
                    }
                }
                Text("Güncel durum: " + (if (Power.low) "düşük güç etkin" else "normal"), fontSize = 12.sp, color = Dim)
            }
            "about" -> {
                Group("ℹ AkayTV") {
                    Text("Sürüm ${Updater.currentName(ctx)} (${Updater.currentCode(ctx)})", fontSize = 15.sp)
                    SetSwitch(pf, "autoUpdate", true, "Açılışta güncellemeyi denetle", "Yeni sürüm varsa indirip kurmayı önerir")
                    GhostButton("🩺  Tanılama raporunu paylaş") { Diag.share(ctx) }
                    GhostButton("⟳  Güncellemeleri şimdi denetle") {
                        scope.launch {
                            try {
                                val i = withContext(Dispatchers.IO) { Updater.check(ctx) }
                                if (i == null) Toast.makeText(ctx, "Uygulama güncel", Toast.LENGTH_SHORT).show() else Updater.pending = i
                            } catch (e: Exception) { Toast.makeText(ctx, "Denetlenemedi: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                    GhostButton("⟳  Yayıncı listelerini şimdi yenile") {
                        scope.launch {
                            try { withContext(Dispatchers.IO) { RemoteSources.sync(st) }; onReload(); Toast.makeText(ctx, "Listeler yenilendi", Toast.LENGTH_SHORT).show() }
                            catch (e: Exception) { Toast.makeText(ctx, "Yenilenemedi: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                    Text("Oynatıcı: Media3 ExoPlayer 1.4.1 (HLS, MP4, TS, altyazı, Chromecast)", fontSize = 12.sp, color = Dim)
                    Spacer(Modifier.height(8.dp))
                    Text("AkayTV bir medya oynatıcıdır; kendi içerik sağlamaz. Yalnızca senin eklediğin liste ve bağlantıları oynatır. İçeriklerin yasal kullanımı sana aittir.", fontSize = 13.sp, color = Dim)
                }
                Group("🔒 Gizlilik") {
                    Text("Listelerin, profillerin, favorilerin ve ayarların yalnızca bu cihazda saklanır. Hiçbir veri bir sunucuya gönderilmez. TMDB anahtarı girersen yalnızca film/dizi adı TMDB’ye sorulur.", fontSize = 13.sp, color = Dim)
                }
            }
        }

        if (page.isEmpty()) Text("AkayTV ${Updater.currentName(ctx)}", Modifier.fillMaxWidth(), color = Color.White.copy(alpha = 0.35f), fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }

    if (page.isNotEmpty()) FloatingBack({ page = "" }, Modifier.align(Alignment.TopStart))
    }

    confirm?.let { (msg, act) ->
        AlertDialog(
            onDismissRequest = { confirm = null }, title = { Text("Emin misin?") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { act(); confirm = null }) { Text("Evet") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Vazgeç") } }
        )
    }
    if (addAcc) AddAccountDialog(onDismiss = { addAcc = false }) { acc, done ->
        scope.launch {
            try {
                val exp = if (acc.type == "xtream") withContext(Dispatchers.IO) { XtreamApi(acc).login() } else ""
                st.addAccount(acc); st.setExpiry(acc.id, exp); addAcc = false; done(null)
            } catch (e: Exception) { done(e.message ?: "Bağlanılamadı") }
        }
    }
    if (addProf) AddProfileDialog(onDismiss = { addProf = false }) { n, pin, kids -> st.addProfile(n, pin, kids); addProf = false }
}

@Composable
private fun HiddenCats(pf: Prefs, key: String, hidden: Set<String>, list: List<Cat>, kindKey: String) {
    // gizlenenler listeden çıkarıldığı için görünür listeyle birlikte kimlik olarak gösterilir
    list.take(300).forEach { c ->
        RowBase(c.name, "", { pf.toggleCsv(key, c.id) }) { Switch(c.id !in hidden, { pf.toggleCsv(key, c.id) }) }
    }
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (Account, (String?) -> Unit) -> Unit) {
    var target by remember { mutableStateOf("auto") }
    val ctx = LocalContext.current
    val accId = remember { UUID.randomUUID().toString() }
    var mode by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var fileUrl by remember { mutableStateOf("") }
    var fileLabel by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            fileUrl = copyLocalM3u(ctx, uri, accId); fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Seçilen dosya"; err = null
        } catch (e: Exception) { err = e.message }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Liste ekle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(mode == 0, { mode = 0 }, { Text("Xtream") }); FilterChip(mode == 1, { mode = 1 }, { Text("M3U adresi") }); FilterChip(mode == 2, { mode = 2 }, { Text("📁 Dosya") })
                }
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Ad") })
                when (mode) {
                    0 -> {
                        OutlinedTextField(server, { server = it }, singleLine = true, label = { Text("Sunucu (http://…:port)") })
                        OutlinedTextField(user, { user = it }, singleLine = true, label = { Text("Kullanıcı adı") })
                        OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text("Şifre") }, visualTransformation = PasswordVisualTransformation())
                    }
                    1 -> OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("M3U adresi") })
                    else -> {
                        GhostButton(if (fileLabel.isEmpty()) "📁  M3U dosyası seç" else "📁  Değiştir") { picker.launch(arrayOf("*/*")) }
                        if (fileLabel.isNotEmpty()) Text("Seçildi: $fileLabel", fontSize = 13.sp)
                    }
                }
                TargetChips(target) { target = it }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && (mode != 2 || fileUrl.isNotEmpty()), onClick = {
                busy = true; err = null
                val acc = XtreamLink.prepare(Account(accId, name.ifBlank { "Listem" }, if (mode == 0) "xtream" else "m3u", server.trim(), user.trim(), pass, if (mode == 2) fileUrl else url.trim(), target))
                onAdd(acc) { e -> busy = false; err = e }
            }) { Text(if (busy) "Bağlanıyor…" else "Ekle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun AddProfileDialog(onDismiss: () -> Unit, onAdd: (String, String, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var kids by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Profil ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Ad") })
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, singleLine = true, label = { Text("PIN (isteğe bağlı)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation())
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(kids, { kids = it }); Spacer(Modifier.width(8.dp)); Text("Çocuk profili (yetişkin içerik gizlenir)") }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name.trim(), pin, kids) }) { Text("Ekle") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

/** Görünüm ayarlarının üstündeki canlı önizleme: seçilen renk, ikon seti ve çerçeveler anında burada görünür. */
@Composable
private fun ThemePreview(cat: Catalog?, iconSet: Int) {
    val posters = remember(cat) {
        (cat?.items?.get(Kind.MOVIE).orEmpty() + cat?.items?.get(Kind.SERIES).orEmpty()).filter { it.image.isNotBlank() }.take(5)
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF2A2F55), Color(0xFF181A30)))).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 5) {
                val mid = i == 2
                val w = if (mid) 84.dp else if (i == 1 || i == 3) 66.dp else 54.dp
                Box(Modifier.width(w).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Violet.copy(alpha = if (mid) 0.7f else 0.35f), Pink.copy(alpha = if (mid) 0.5f else 0.2f))))
                    .then(if (mid) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(10.dp)) else Modifier)) {
                    posters.getOrNull(i)?.let { AsyncImage(it.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (mid) 1f else 0.7f) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val bar = RoundedCornerShape(22.dp)
        Row(Modifier.clip(bar).background(Color(0x66000000)).border(1.5.dp, AkaiGradient, bar).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Ic.HOME, Ic.LIVE, Ic.MOVIE, Ic.SERIES).forEachIndexed { i, ic ->
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (i == 0) Color(0x33FFFFFF) else Color.Transparent).padding(horizontal = 14.dp, vertical = 8.dp)) { NeonIcon(ic, iconSet, 24.dp) }
            }
        }
    }
}

private val AppIconNames = listOf("Varsayılan", "Yörüngeli A", "Ekranlı halka", "Film şeritli A", "Yıldız kuyruklu A", "Kanatlı oynat", "Ekranda A")

/** Seçilen simgeyi etkinleştirir, diğerlerini kapatır (activity-alias). */
private fun applyAppIcon(ctx: android.content.Context, sel: Int) {
    val pm = ctx.packageManager
    for (i in 0..6) {
        val st = if (i == sel) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if (i == sel) pm.setComponentEnabledSetting(android.content.ComponentName(ctx.packageName, "com.akay.tv.Icon$i"), st, android.content.pm.PackageManager.DONT_KILL_APP)
    }
    for (i in 0..6) if (i != sel) pm.setComponentEnabledSetting(android.content.ComponentName(ctx.packageName, "com.akay.tv.Icon$i"), android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
}
