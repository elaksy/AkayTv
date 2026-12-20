package com.akis.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ======================= KÖK =======================
@Composable
fun AppRoot(st: AppState) {
    var profile by remember { mutableStateOf<Profile?>(null) }
    val p = profile
    when {
        st.accounts.isEmpty() -> Onboarding(st) { profile = it }
        p == null -> ProfileGate(st) { profile = it }
        else -> MainScreen(st, p) { profile = null }
    }
}

// ======================= KARŞILAMA (kullanıcı adı + liste) =======================
@Composable
fun Onboarding(st: AppState, onDone: (Profile) -> Unit) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(st.profiles.firstOrNull()?.name?.takeIf { it != "Ben" } ?: "") }
    var xt by remember { mutableStateOf(true) }
    var listName by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    if (step == 1) BackHandler { step = 0 }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF0E0F1A), Color(0xFF07070F))))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 36.dp)) {
            AkaiWordmark(34.sp)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) { i ->
                    Box(Modifier.height(6.dp).width(if (i == step) 30.dp else 10.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (i <= step) Violet else Color(0x33FFFFFF)))
                }
            }
            Spacer(Modifier.height(28.dp))

            if (step == 0) {
                Text("Hoş geldin 👋", fontSize = 30.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                Text("Sana nasıl hitap edelim? Bu ad profilinde görünecek.", color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.height(24.dp))
                OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Kullanıcı adın") },
                    shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(24.dp))
                GradButton("Devam →", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { step = 1 }
            } else {
                Text("Listeni bağla 📡", fontSize = 28.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                Text("IPTV sağlayıcının verdiği Xtream bilgilerini veya M3U adresini gir.", color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(xt, { xt = true }, { Text("Xtream Codes") }); FilterChip(!xt, { xt = false }, { Text("M3U adresi") })
                }
                Spacer(Modifier.height(10.dp))
                AkayCard {
                    val sh = RoundedCornerShape(12.dp)
                    OutlinedTextField(listName, { listName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Liste adı (isteğe bağlı)") }, shape = sh)
                    Spacer(Modifier.height(8.dp))
                    if (xt) {
                        OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Sunucu  http://adres:port") }, shape = sh,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Kullanıcı adı") }, shape = sh)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Şifre") }, shape = sh,
                            visualTransformation = PasswordVisualTransformation())
                    } else {
                        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("M3U adresi") }, shape = sh,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    }
                }
                err?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(20.dp))
                val ready = if (xt) server.isNotBlank() && user.isNotBlank() && pass.isNotBlank() else url.isNotBlank()
                GradButton(if (busy) "Bağlanıyor…" else "Bağlan ve başla", Modifier.fillMaxWidth(), enabled = ready && !busy) {
                    busy = true; err = null
                    val acc = Account(UUID.randomUUID().toString(), listName.ifBlank { "Listem" }, if (xt) "xtream" else "m3u", server.trim(), user.trim(), pass, url.trim())
                    scope.launch {
                        try {
                            val exp = withContext(Dispatchers.IO) {
                                if (acc.type == "xtream") XtreamApi(acc).login()
                                else { val c = M3u.parse(Http.get(acc.url)); if (c.items.values.all { it.isEmpty() }) throw RuntimeException("Listede kanal bulunamadı"); "" }
                            }
                            st.renameProfile(st.profiles.first().id, name.trim())
                            st.addAccount(acc); st.setExpiry(acc.id, exp)
                            onDone(st.profiles.first())
                        } catch (e: Exception) { err = e.message ?: "Bağlanılamadı"; busy = false }
                    }
                }
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { step = 0 }, Modifier.align(Alignment.CenterHorizontally)) { Text("← Geri") }
            }
        }
    }
}

// ======================= PROFİL SEÇİMİ =======================
@Composable
fun ProfileGate(st: AppState, onPick: (Profile) -> Unit) {
    var pinFor by remember { mutableStateOf<Profile?>(null) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF07070F))))) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AkaiWordmark(40.sp)
            Spacer(Modifier.height(10.dp))
            Text("Kim izliyor?", color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.height(28.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                st.profiles.forEach { p ->
                    Column(Modifier.width(92.dp).clip(RoundedCornerShape(16.dp)).clickable { if (p.pin.isEmpty()) onPick(p) else pinFor = p }.padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(p.name, 76.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(p.name + if (p.kids) " 🧒" else "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        if (p.pin.isNotEmpty()) Text("🔒", fontSize = 12.sp)
                    }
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
fun MainScreen(st: AppState, profile: Profile, onSwitch: () -> Unit) {
    val account = st.accounts.firstOrNull { it.id == st.activeAccountId } ?: st.accounts.firstOrNull()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<Item?>(null) }
    var play by remember { mutableStateOf<PlayReq?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val api = remember(account?.id) { account?.takeIf { it.type == "xtream" }?.let { XtreamApi(it) } }

    LaunchedEffect(account?.id, reload) {
        catalog = null; error = null
        if (account != null) {
            loading = true
            try { catalog = withContext(Dispatchers.IO) { loadCatalog(account) } } catch (e: Exception) { error = e.message ?: "Yüklenemedi" }
            loading = false
            if (api != null) try { st.setExpiry(account.id, withContext(Dispatchers.IO) { api.login() }) } catch (e: Exception) { }
        }
    }
    val cat = catalog?.let { if (profile.kids) it.kidsSafe() else it }

    fun startPlay(item: Item, url: String, title: String, key: String = item.key) {
        st.addRecent(profile.id, item)
        play = PlayReq(title, url, key, item.kind == Kind.LIVE, if (item.kind == Kind.LIVE && api != null) item.id else null, item.title)
    }
    fun open(item: Item) { if (item.kind == Kind.LIVE) startPlay(item, item.url, item.title) else detail = item }

    val p = play
    val d = detail
    when {
        p != null -> PlayerScreen(p, st, profile.id, api) { play = null }
        d != null -> {
            BackHandler { detail = null }
            DetailScreen(d, st, profile, api, { detail = null }) { url, title, key -> startPlay(d, url, title, key) }
        }
        else -> Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { AkaiBottomBar(tab) { tab = it } }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                AkaiHeader(listOf("Ana sayfa", "Canlı TV", "Filmler", "Diziler", "Radyo", "Ayarlar")[tab], profile.name) { tab = 5 }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (account == null && tab != 5) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Henüz bir liste eklemedin.")
                            Spacer(Modifier.height(12.dp))
                            GradButton("Liste ekle") { tab = 5 }
                        }
                    } else if (tab != 5 && (loading || cat == null)) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            if (error != null) {
                                Text("Hata: $error", color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(12.dp))
                                GradButton("Tekrar dene") { reload++ }
                            } else { CircularProgressIndicator(color = Violet); Spacer(Modifier.height(12.dp)); Text("Liste yükleniyor…") }
                        }
                    } else when (tab) {
                        0 -> HomeScreen(st, profile, cat!!, account, ::open) { tab = it }
                        1 -> ContentScreen(Kind.LIVE, cat!!, st, profile, false, ::open)
                        2 -> ContentScreen(Kind.MOVIE, cat!!, st, profile, false, ::open)
                        3 -> ContentScreen(Kind.SERIES, cat!!, st, profile, false, ::open)
                        4 -> ContentScreen(Kind.LIVE, cat!!, st, profile, true, ::open)
                        else -> SettingsScreen(st, profile, onSwitch) { reload++ }
                    }
                }
            }
        }
    }
}
