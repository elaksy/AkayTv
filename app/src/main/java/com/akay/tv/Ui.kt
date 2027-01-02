package com.akay.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ======================= KÖK =======================
@Composable
fun AppRoot(st: AppState) {
    var profile by remember { mutableStateOf<Profile?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var synced by remember { mutableStateOf(false) }
    // Açılışta: yayıncının listelerini al ve (açıksa) uygulama güncellemesini denetle
    LaunchedEffect(Unit) {
        try { withContext(Dispatchers.IO) { RemoteSources.sync(st) } } catch (e: Exception) { }
        try { withContext(Dispatchers.IO) { Codes.syncActive(st) } } catch (e: Exception) { }
        synced = true
        if (st.prefs.bool("autoUpdate", true)) {
            try { Updater.pending = withContext(Dispatchers.IO) { Updater.check(ctx) } } catch (e: Exception) { }
        }
    }
    UpdateDialog()
    val crashCtx = androidx.compose.ui.platform.LocalContext.current
    var crash by remember { mutableStateOf(Diag.lastCrash()) }
    if (crash != null) AlertDialog(
        onDismissRequest = { Diag.clearCrash(); crash = null },
        title = { Text("Uygulama son seferde kapandı") },
        text = { Text("Hatanın yerini bulabilmem için tanılama raporunu paylaşabilirsin. Rapor yalnızca senin seçtiğin yere gider; adreslerdeki şifre ve anahtarlar silinir.") },
        confirmButton = { TextButton(onClick = { Diag.share(crashCtx); Diag.clearCrash(); crash = null }) { Text("Raporu paylaş") } },
        dismissButton = { TextButton(onClick = { Diag.clearCrash(); crash = null }) { Text("Kapat") } }
    )
    val p = profile
    when {
        // Önce profil (avatar, ad, Mobil/TV): TV kullanıcıları ilk ekranda mobil düzenle karşılaşmasın
        !st.prefs.bool("profileDone", false) -> CreateProfile(st) { profile = it }
        st.accounts.isEmpty() && !st.setupSkipped && !synced -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { AkaiWordmark(40.sp); Spacer(Modifier.height(16.dp)); CircularProgressIndicator() }
        }
        st.accounts.isEmpty() && !st.setupSkipped -> Onboarding(st, onSkip = {
            st.skipSetup(); profile = st.profiles.firstOrNull { it.pin.isEmpty() }
        }) { profile = it }
        p == null -> ProfileGate(st) { profile = it }
        else -> MainScreen(st, p) { profile = null }
    }
}

// ======================= KARŞILAMA: solda logo, sağda "Listeni ekle" kartı =======================
@Composable
fun Onboarding(st: AppState, onSkip: () -> Unit, onDone: (Profile) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val accId = remember { UUID.randomUUID().toString() }
    var mode by remember { mutableIntStateOf(0) } // 0 Xtream, 1 M3U adresi, 2 yerel dosya
    var listName by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var fileUrl by remember { mutableStateOf("") }
    var fileLabel by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("auto") }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            fileUrl = copyLocalM3u(ctx, uri, accId); fileLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "Seçilen dosya"; err = null
        } catch (e: Exception) { err = e.message }
    }

    val logo: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AkaiWordmark(46.sp)
            Spacer(Modifier.height(10.dp))
            Text("Kendi akışın", color = Color.White.copy(alpha = 0.65f), letterSpacing = 3.sp, fontSize = 13.sp)
        }
    }

    val card: @Composable () -> Unit = {
        AkayCard(Modifier.widthIn(max = 420.dp)) {
            Text("Listeni ekle", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("İstersen şimdi ekle, istersen sonra Ayarlar'dan ekleyebilirsin.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(mode == 0, { mode = 0; err = null }, { Text("Xtream") })
                FilterChip(mode == 1, { mode = 1; err = null }, { Text("M3U adresi") })
                FilterChip(mode == 2, { mode = 2; err = null }, { Text("📁 Dosya") })
            }
            Spacer(Modifier.height(8.dp))
            val sh = RoundedCornerShape(12.dp)
            OutlinedTextField(listName, { listName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Liste adı (isteğe bağlı)") }, shape = sh)
            Spacer(Modifier.height(8.dp))
            when (mode) {
                0 -> {
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sunucu  http://adres:port") }, shape = sh,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Kullanıcı adı") }, shape = sh)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Şifre") }, shape = sh,
                        visualTransformation = PasswordVisualTransformation())
                }
                1 -> OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("M3U adresi") }, shape = sh,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                else -> {
                    GhostButton(if (fileLabel.isEmpty()) "📁  M3U dosyası seç" else "📁  Değiştir", Modifier.fillMaxWidth()) { picker.launch(arrayOf("*/*")) }
                    if (fileLabel.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text("Seçildi: $fileLabel", color = Violet, fontSize = 13.sp) }
                }
            }
            Spacer(Modifier.height(10.dp))
            TargetChips(target) { target = it }
            err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            Spacer(Modifier.height(14.dp))
            val ready = when (mode) { 0 -> server.isNotBlank() && user.isNotBlank() && pass.isNotBlank(); 1 -> url.isNotBlank(); else -> fileUrl.isNotBlank() }
            GradButton(if (busy) "Bağlanıyor…" else "Ekle ve başla", Modifier.fillMaxWidth(), enabled = ready && !busy) {
                busy = true; err = null
                val acc = XtreamLink.prepare(Account(accId, listName.ifBlank { "Listem" }, if (mode == 0) "xtream" else "m3u", server.trim(), user.trim(), pass,
                    if (mode == 2) fileUrl else url.trim(), target))
                scope.launch {
                    try {
                        val exp = withContext(Dispatchers.IO) {
                            if (acc.type == "xtream") XtreamApi(acc).login()
                            else { val c = M3u.parse(readList(acc.url)); if (c.items.values.all { it.isEmpty() }) throw RuntimeException("Listede kanal bulunamadı"); "" }
                        }
                        st.addAccount(acc); st.setExpiry(acc.id, exp)
                        onDone(st.profiles.first())
                    } catch (e: Exception) { err = e.message ?: "Bağlanılamadı"; busy = false }
                }
            }
            Spacer(Modifier.height(6.dp))
            GhostButton("🇹🇷  Türkiye ulusal kanalları (hazır)", Modifier.fillMaxWidth()) { st.addPreset(PresetTr); st.setExpiry(PRESET_TR_ID, ""); onDone(st.profiles.first()) }
            Spacer(Modifier.height(6.dp))
            GhostButton("🎬  Telifsiz film ve dizi arşivi (hazır)", Modifier.fillMaxWidth()) { st.addPreset(PresetOpen); onDone(st.profiles.first()) }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onSkip, Modifier.fillMaxWidth()) { Text("Şimdilik atla  →") }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF0E0F1A), Color(0xFF07070F))))) {
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxSize().padding(32.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { logo() }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { card() }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(24.dp))
                logo()
                Spacer(Modifier.height(24.dp))
                card()
            }
        }
    }
}

// ======================= PROFİL SEÇİMİ =======================
@Composable
fun ProfileGate(st: AppState, onPick: (Profile) -> Unit) {
    var pinFor by remember { mutableStateOf<Profile?>(null) }
    val gpf = LocalPrefs.current
    var chosen by remember { mutableStateOf(gpf.str("modeChosen", "") == "1") }
    var selId by remember { mutableStateOf(st.profiles.firstOrNull()?.id) }
    val firstFr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); try { firstFr.requestFocus() } catch (e: Exception) { } }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF07070F))))) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AkaiWordmark(40.sp)
            Spacer(Modifier.height(10.dp))
            Text("Kim izliyor?", color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.height(28.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                st.profiles.forEachIndexed { pi, p ->
                    Column(Modifier.width(92.dp).then(if (pi == 0) Modifier.focusRequester(firstFr) else Modifier).clip(RoundedCornerShape(16.dp)).tvFocus().clickable { if (!chosen) selId = p.id else if (p.pin.isEmpty()) onPick(p) else pinFor = p }.then(if (!chosen && p.id == selId && st.profiles.size > 1) Modifier.background(Color(0x22FFFFFF)) else Modifier).padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(p.name, 76.dp, avatar = p.avatar)
                        Spacer(Modifier.height(8.dp))
                        Text(p.name + if (p.kids) " 🧒" else "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        if (p.pin.isNotEmpty()) Text("🔒", fontSize = 12.sp)
                    }
                }
            }
            val gctx = androidx.compose.ui.platform.LocalContext.current
            var gMode by remember { mutableStateOf(isTvMode(gpf, gctx)) }
            if (!chosen) {
            Spacer(Modifier.height(30.dp))
            Text("Nasıl kullanıyorsun?", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Triple("mobile", "📱", "Mobil"), Triple("tv", "📺", "TV")).forEach { (m, ic, nm) ->
                    val on = (m == "tv") == gMode
                    Row(
                        Modifier.width(120.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (on) Brush.horizontalGradient(listOf(Violet, Pink)) else Brush.horizontalGradient(listOf(Color(0x14FFFFFF), Color(0x14FFFFFF))))
                            .border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                            .tvFocus(14.dp).clickable { gMode = m == "tv"; gpf.set("uiMode", m) }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(ic, fontSize = 20.sp); Spacer(Modifier.width(8.dp))
                        Text(nm, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
            }
            Spacer(Modifier.height(if (chosen) 30.dp else 22.dp))
            GradButton("Devam et") {
                val p = st.profiles.firstOrNull { it.id == selId } ?: st.profiles.firstOrNull()
                if (p != null) {
                    if (!chosen) { gpf.set("uiMode", if (gMode) "tv" else "mobile"); gpf.set("modeChosen", "1"); chosen = true }
                    if (p.pin.isEmpty()) onPick(p) else pinFor = p
                }
            }
        }
    }
    pinFor?.let { p ->
        var pin by remember { mutableStateOf("") }
        var bad by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pinFor = null },
            title = { Text("${p.name} için PIN") },
            text = {
                OutlinedTextField(pin, { pin = it; bad = false }, isError = bad, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    supportingText = { if (bad) Text("Yanlış PIN") })
            },
            confirmButton = { TextButton(onClick = { if (pin == p.pin) { pinFor = null; onPick(p) } else bad = true }) { Text("Aç") } },
            dismissButton = { TextButton(onClick = { pinFor = null }) { Text("İptal") } }
        )
    }
}

// ======================= ANA İSKELET =======================
@Composable
fun MainScreen(st: AppState, profile0: Profile, onSwitch: () -> Unit) {
    val profile = st.profiles.firstOrNull { it.id == profile0.id } ?: profile0
    val enabled = st.accounts.filter { st.prefs.bool("accOn_${it.id}", true) }
    val account = enabled.firstOrNull()
    val enabledKey = enabled.joinToString(",") { it.id }
    var tab by rememberSaveable { mutableIntStateOf(st.prefs.int("startTab", 0).coerceIn(0, 4)) }
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<Item?>(null) }
    var play by remember { mutableStateOf<PlayReq?>(null) }
    var playApi by remember { mutableStateOf<XtreamApi?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var catWord by rememberSaveable { mutableStateOf("") }
    val askAssistant = remember { mutableStateOf(false) }
    var apis by remember { mutableStateOf<Map<String, XtreamApi?>>(emptyMap()) }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    val searchTab = if (tvNewUi()) 8 else 0
    LaunchedEffect(SearchBus.tick) { if (SearchBus.tick > 0 && play == null) { detail = null; tab = searchTab } }
    LaunchedEffect(enabledKey, reload) {
        catalog = null; error = null
        Perf.clear()
        val perfT0 = System.nanoTime()
        var baseCat: Catalog? = null
        if (enabled.isNotEmpty()) {
            loading = true
            val tags = enabled.mapIndexed { i, a -> a to (if (i == 0) "" else a.id.take(6)) }
            val res = kotlinx.coroutines.coroutineScope {
                tags.map { (a, t) -> async(Dispatchers.IO) { Triple(t, a, runCatching { loadCatalog(a) }) } }.awaitAll()
            }
            val ok = res.filter { it.third.isSuccess }
            val bad = res.filter { it.third.isFailure }
            if (ok.isEmpty()) error = bad.firstOrNull()?.third?.exceptionOrNull()?.message ?: "Yüklenemedi"
            else {
                apis = tags.associate { (a, t) -> t to a.takeIf { it.type == "xtream" }?.let { XtreamApi(it) } }
                baseCat = withContext(Dispatchers.Default) { Perf.time("Listeleri birleştirme") { mergeCatalogs(ok.map { Triple(it.first, it.second, it.third.getOrThrow()) }, enabled.size > 1) } }
                catalog = baseCat
                Perf.add("Listeler birleştirildi, ekran hazır: ${(System.nanoTime() - perfT0) / 1_000_000} ms (açılıştan beri)")
                if (bad.isNotEmpty()) android.widget.Toast.makeText(ctx, "Yüklenemeyen liste: " + bad.joinToString { it.second.name }, android.widget.Toast.LENGTH_LONG).show()
            }
            loading = false
            val bc = baseCat
            if (bc != null && st.prefs.bool("natRadio", true)) {
                val extra = runCatching { withContext(Dispatchers.IO) { NatRadio.load() } }.getOrNull()
                if (!extra.isNullOrEmpty()) catalog = withContext(Dispatchers.Default) { NatRadio.addTo(bc, extra) }
            }
            tags.forEach { (a, t) -> apis[t]?.let { ap -> try { st.setExpiry(a.id, withContext(Dispatchers.IO) { ap.login() }) } catch (e: Exception) { } } }
        }
    }
    val hidL = st.prefs.str("hid_LIVE"); val hidM = st.prefs.str("hid_MOVIE"); val hidS = st.prefs.str("hid_SERIES")
    val hideAdult = st.prefs.bool("hideAdult", false)
    val catState = produceState<Catalog?>(null, catalog, profile.kids, hideAdult, hidL, hidM, hidS) {
        val c0 = catalog
        value = if (c0 == null) null else withContext(Dispatchers.Default) {
            var c = if (profile.kids || hideAdult) c0.kidsSafe() else c0
            val hid = mapOf(Kind.LIVE to hidL, Kind.MOVIE to hidM, Kind.SERIES to hidS).mapValues { (_, v) -> v.split(',').filter { it.isNotEmpty() }.toSet() }
            if (hid.values.any { it.isNotEmpty() }) {
                c = Catalog(
                    c.cats.mapValues { (k, l) -> l.filterNot { it.id in hid[k].orEmpty() } },
                    c.items.mapValues { (k, l) -> l.filterNot { it.catId in hid[k].orEmpty() } }
                )
            }
            c
        }
    }
    val cat = catState.value

    fun startPlay(item: Item, url: String, title: String, key: String = item.key, queue: List<QItem> = emptyList()) {
        st.addRecent(profile.id, item)
        val liveCats = cat?.cats?.get(Kind.LIVE).orEmpty()
        val radioIds = liveCats.filter { radioRx.containsMatchIn(it.name) }.map { it.id }.toSet()
        val isRadio = item.catId in radioIds
        val q = if (item.kind == Kind.LIVE && queue.isEmpty()) {
            // Tüm canlı kanallar (aynı tür: TV ya da radyo); oynatıcıda kategoriye göre süzülür
            cat?.items?.get(Kind.LIVE).orEmpty().filter { (it.catId in radioIds) == isRadio }.take(3000)
                .map { QItem(it.title, it.url, it.key, if (apis[it.acc] != null) it.id else null, it.image, it.catId) }
        } else queue
        val used = q.map { it.cat }.toSet()
        val pcats = if (item.kind == Kind.LIVE && queue.isEmpty()) liveCats.filter { it.id in used }.map { it.id to it.name } else emptyList()
        playApi = apis[item.acc]
        play = PlayReq(title, url, key, item.kind == Kind.LIVE, if (item.kind == Kind.LIVE && apis[item.acc] != null) item.id else null, item.title, q, pcats)
    }
    fun open(item: Item) { addHistory(st.prefs, profile.id, item); if (item.kind == Kind.LIVE) startPlay(item, item.url, item.title) else detail = item }

    val p = play
    val d = detail
    // Tanılama kayıtları hangi ekranda olunduğunu bilsin
    SideEffect {
        DiagWatch.screen = when {
            p != null -> "Oynatıcı"
            d != null -> "İçerik ayrıntısı"
            else -> listOf("Ana sayfa", "Canlı TV", "Filmler", "Diziler", "Radyo", "Ayarlar", "Eklentiler", "Profilim", "Arama", "Kategori", "Geçmiş", "Favoriler", "Tümü")[tab]
        }
    }
    BackHandler(enabled = p == null && d == null && tab != 0) { tab = 0 }
    when {
        p != null -> PlayerScreen(p, st, profile.id, playApi) { play = null }
        d != null -> {
            BackHandler { detail = null }
            Box(Modifier.fillMaxSize()) {
                DetailScreen(d, st, profile, apis[d.acc], { detail = null }) { url, title, key, q -> startPlay(d, url, title, key, q) }
            }
        }
        tvNewUi() && tab == 0 && account != null && cat != null -> {
            TvDashboard(st, profile, cat, ::open, { tab = it }, { catWord = it; tab = 9 }) { askAssistant.value = true }
            AssistantOverlay(cat, ::open, { tab = it }, Modifier, askAssistant)
        }
        else -> Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { if (!tvNewUi()) AkaiBottomBar(when (tab) { 6 -> 5; 5, 7, 8, 9, 10, 11, 12 -> -1; else -> tab }) { tab = if (it == 5) 6 else it } }
        ) { pad ->
            Row(Modifier.padding(pad).fillMaxSize()) {
            if (tvNewUi()) TvSideMenu(tab, catWord, cat, { tab = it }) { catWord = it; tab = 9 }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                AkaiHeader(listOf("Ana sayfa", "Canlı TV", "Filmler", "Diziler", "Radyo", "Ayarlar", "Eklentiler", "Profilim", "Arama", "Kategori", "Geçmiş", "Favoriler", "Tümü")[tab], profile.name, if (tab != 0) ({ tab = 0 }) else null, profile.avatar, if (tab != 5) ({ tab = 5 }) else null) { tab = 7 }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (account == null && tab < 5) {
                        val (ic, ttl, sub) = when (tab) {
                            1 -> Triple("📺", "Canlı TV", "Kanallar burada listelenecek.")
                            2 -> Triple("🎬", "Filmler", "Filmler burada listelenecek.")
                            3 -> Triple("🎞", "Diziler", "Diziler ve bölümler burada listelenecek.")
                            4 -> Triple("📻", "Radyo", "Radyo kanalları burada listelenecek.")
                            else -> Triple("🏠", "Hoş geldin", "Başlamak için bir liste ekle.")
                        }
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(ic, fontSize = 56.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(ttl, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("$sub Liste eklediğinde içerik burada görünür.", Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.height(16.dp))
                            GradButton("Liste ekle") { tab = 5 }
                        }
                    } else if ((tab < 5 || tab > 7) && (loading || cat == null)) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            if (error != null) {
                                Text("Hata: $error", color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(12.dp))
                                GradButton("Tekrar dene") { reload++ }
                            } else { CircularProgressIndicator(color = Violet); Spacer(Modifier.height(12.dp)); Text("Liste yükleniyor…") }
                        }
                    } else when (tab) {
                        0 -> HomeScreen(st, profile, cat!!, account, ::open) { tab = it }
                        1 -> ContentScreen(Kind.LIVE, cat!!, st, profile, false, { apis[it.acc] }, ::open)
                        2 -> ContentScreen(Kind.MOVIE, cat!!, st, profile, false, { apis[it.acc] }, ::open)
                        3 -> ContentScreen(Kind.SERIES, cat!!, st, profile, false, { apis[it.acc] }, ::open)
                        4 -> ContentScreen(Kind.LIVE, cat!!, st, profile, true, { apis[it.acc] }, ::open)
                        6 -> AddonsScreen()
                        8 -> TvSearch(cat!!, ::open)
                        10 -> TvHistory(st, profile, cat!!, ::open)
                        11 -> TvFavorites(st, profile, cat!!, ::open)
                        12 -> HomeScreen(st, profile, cat!!, account, ::open) { tab = it }
                        9 -> TvCategory(catWord, cat!!, ::open)
                        7 -> ProfilePage(st, profile, cat, ::open, onSwitch) { tab = 5 }
                        else -> SettingsScreen(st, profile, cat, onSwitch) { reload++ }
                    }
                    if (tab != 5 && st.prefs.bool(ASSISTANT_KEY, false)) AssistantOverlay(cat, ::open, { tab = it }, Modifier.align(Alignment.BottomEnd))
                }
            }
            }
        }
    }
}

@Composable
fun UpdateDialog() {
    val info = Updater.pending ?: return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var err by remember { mutableStateOf<String?>(null) }
    var verified by remember { mutableStateOf(false) }
    val busy = Updater.progress != null
    val pct = Updater.progress?.filter { it.isDigit() }?.toIntOrNull()
    val canInstall = remember(busy, err, verified) { android.os.Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls() }
    val notes = remember(info.notes) {
        info.notes.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("Merge pull request") && !it.startsWith("🤖") && !it.startsWith("http") && !it.startsWith("Co-Authored") && !it.startsWith("Claude-Session") }
    }
    val card = Color(0x1AFFFFFF)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!busy) Updater.pending = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF0A0A18), Color(0xFF07070F))))) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(8.dp))
                AkaiWordmark(34.sp)
                Spacer(Modifier.height(18.dp))
                Text("🚀 Yeni sürüm hazır", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("v${Updater.currentName(ctx)}", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(card).padding(horizontal = 12.dp, vertical = 5.dp))
                    Text("→", color = Color.White.copy(alpha = 0.6f))
                    Text("v1.0.${info.code}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFFFF3D77), Color(0xFF3D8BFF)))).padding(horizontal = 12.dp, vertical = 5.dp))
                }
                Spacer(Modifier.height(18.dp))

                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp)) {
                    Text("✨ Neler yeni?", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    if (notes.isEmpty()) Text("Performans, kararlılık ve görünüm iyileştirmeleri.", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
                    else notes.forEach { Text("•  ${it.trimStart('-', '•', '*', ' ')}", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp)) }
                }
                Spacer(Modifier.height(12.dp))

                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x1A33D69F)).padding(16.dp)) {
                    Text("🛡 Güvenli güncelleme", color = Color(0xFF6BF0C0), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    listOf(
                        (if (info.sha256.isNotBlank()) "✔" else "•") + "  Dosyanın SHA-256 parmak izi, yayıncının açıkladığı değerle karşılaştırılır.",
                        "✔  Yüklü uygulamayla aynı imzaya sahip olmayan dosya kurulmaz.",
                        "✔  Güncelleme yalnızca resmi GitHub sürümünden (elaksy/AkayTv) indirilir.",
                        "✔  Verilerin ve ayarların korunur, üzerine kurulur."
                    ).forEach { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
                }
                Spacer(Modifier.height(12.dp))

                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp)) {
                    Text("ℹ️ Kurulum sırasında göreceklerin", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("1. \"Bilinmeyen kaynaklardan yükleme\" izni: Uygulama Play Store dışından güncellendiği için Android bu izni ister. İzni yalnızca AkayTV'ye ver; açılan ayar sayfasında anahtarı aç ve geri dön.", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("2. Google Play Protect: Kurulumdan önce \"Uygulamayı tara\" seçeneği çıkarsa taramayı başlat. Play Protect, dosyayı Google'ın güvenlik veritabanıyla kontrol eder; güvenli bulunursa kur. Tarama kapalıysa Play Store › profil simgesi › Play Protect bölümünden açabilirsin.", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("3. Kurulumdan sonra izni dilersen Ayarlar'dan geri kapatabilirsin.", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    if (!canInstall) { Spacer(Modifier.height(8.dp)); Text("⚠️ Bu cihazda AkayTV için yükleme izni henüz verilmemiş. \"Güncelle\"ye bastığında ayar sayfası açılır.", color = Color(0xFFFFC857), fontSize = 13.sp) }
                }

                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    if (pct != null && Updater.progress?.startsWith("İndiriliyor") == true) LinearProgressIndicator(progress = { pct / 100f }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)))
                    else LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)))
                    Spacer(Modifier.height(6.dp))
                    Text(Updater.progress.orEmpty(), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
                err?.let { Spacer(Modifier.height(10.dp)); Text(it, color = Color(0xFFFF8A8A), fontSize = 13.sp) }

                Spacer(Modifier.height(18.dp))
                GradButton(if (busy) "Lütfen bekle…" else "Güncelle", Modifier.fillMaxWidth()) {
                    if (busy) return@GradButton
                    err = null; Updater.progress = "İndiriliyor… %0"
                    scope.launch {
                        try {
                            val f = withContext(Dispatchers.IO) { Updater.download(ctx, info.url) { p -> Updater.progress = "İndiriliyor… %$p" } }
                            Updater.progress = "Güvenlik doğrulaması yapılıyor…"
                            withContext(Dispatchers.IO) { Updater.verify(ctx, f, info.sha256) }
                            verified = true
                            Updater.progress = null
                            if (Updater.install(ctx, f)) Updater.pending = null
                            else err = "Kurulum izni gerekli: açılan ayar sayfasında AkayTV için izin verip geri dönerek tekrar dene."
                        } catch (e: Exception) { Updater.progress = null; err = e.message ?: "İndirilemedi" }
                    }
                }
                TextButton(enabled = !busy, onClick = { Updater.pending = null }) { Text("Daha sonra", color = Color.White.copy(alpha = 0.6f)) }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ======================= İLK KULLANIM: KENDİ PROFİLİNİ OLUŞTUR =======================
@Composable
fun CreateProfile(st: AppState, onDone: (Profile) -> Unit) {
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var avatar by remember { mutableIntStateOf(1) }
    var tvSel by remember { mutableStateOf(isTvMode(st.prefs, ctx0)) }
    val avFr = remember { androidx.compose.ui.focus.FocusRequester() }
    val nameFr = remember { androidx.compose.ui.focus.FocusRequester() }
    val modeFr = remember { androidx.compose.ui.focus.FocusRequester() }
    BackHandler(step > 0) { step-- }
    LaunchedEffect(step) {
        kotlinx.coroutines.delay(250)
        try { when (step) { 0 -> avFr.requestFocus(); 1 -> nameFr.requestFocus(); else -> modeFr.requestFocus() } } catch (e: Exception) { }
    }
    fun finish() {
        val n = name.trim().ifEmpty { "Ben" }
        val p = st.profiles.first()
        st.renameProfile(p.id, n)
        st.setProfileAvatar(p.id, avatar)
        st.prefs.set("uiMode", if (tvSel) "tv" else "mobile"); st.prefs.set("modeChosen", "1")
        st.prefs.set("profileDone", true)
        onDone(p.copy(name = n, avatar = avatar))
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF07070F))))) {
        Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AkaiWordmark(34.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..2).forEach { i -> Box(Modifier.size(if (i == step) 22.dp else 8.dp, 8.dp).clip(RoundedCornerShape(4.dp)).background(if (i <= step) Color.White else Color(0x44FFFFFF))) }
            }
            Spacer(Modifier.height(14.dp))
            when (step) {
                0 -> {
                    Text("Avatarını seç", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Avatar("?", 72.dp, avatar = avatar)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AvatarEmoji.indices.chunked(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { i ->
                                    Avatar("", 46.dp, Modifier.then(if (avatar == i + 1) Modifier.border(3.dp, Color.White, androidx.compose.foundation.shape.CircleShape) else Modifier)
                                        .then(if (avatar == i + 1) Modifier.focusRequester(avFr) else Modifier)
                                        .tvFocus(23.dp).clickable { avatar = i + 1 }, i + 1)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    GradButton("İleri", Modifier.widthIn(max = 380.dp).fillMaxWidth()) { step = 1 }
                }
                1 -> {
                    Text("Adın ne?", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Avatar(name.ifBlank { "?" }, 72.dp, avatar = avatar)
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(name, { name = it.take(20) }, Modifier.widthIn(max = 380.dp).fillMaxWidth().focusRequester(nameFr), singleLine = true,
                        label = { Text("Adın") }, shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { step = 2 }))
                    Spacer(Modifier.height(16.dp))
                    GradButton("İleri", Modifier.widthIn(max = 380.dp).fillMaxWidth()) { step = 2 }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("Geri", Modifier.widthIn(max = 380.dp).fillMaxWidth()) { step = 0 }
                }
                else -> {
                    Text("Nerede kullanacaksın?", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Seçime göre ekran boyutları ve kumanda kontrolleri ayarlanır.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.widthIn(max = 420.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        listOf(false to ("📱" to "Mobil"), true to ("📺" to "TV")).forEach { (isTv, p) ->
                            val on = tvSel == isTv
                            Column(
                                Modifier.weight(1f).then(if (on) Modifier.focusRequester(modeFr) else Modifier).clip(RoundedCornerShape(20.dp))
                                    .background(if (on) Brush.horizontalGradient(listOf(Violet, Pink)) else androidx.compose.ui.graphics.SolidColor(Color(0x14FFFFFF)))
                                    .border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(0x33FFFFFF), RoundedCornerShape(20.dp))
                                    .tvFocus(20.dp).clickable { tvSel = isTv }.padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(p.first, fontSize = 40.sp)
                                Text(p.second, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    GradButton("Başla", Modifier.widthIn(max = 380.dp).fillMaxWidth()) { finish() }
                    Spacer(Modifier.height(8.dp))
                    GhostButton("Geri", Modifier.widthIn(max = 380.dp).fillMaxWidth()) { step = 1 }
                }
            }
        }
    }
}
