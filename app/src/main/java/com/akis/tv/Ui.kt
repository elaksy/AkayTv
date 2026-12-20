package com.akis.tv

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ======================= KÖK =======================
@Composable
fun AppRoot(st: AppState) {
    var profile by remember { mutableStateOf<Profile?>(null) }
    val p = profile
    if (p == null) ProfileGate(st) { profile = it } else MainScreen(st, p) { profile = null }
}

// ======================= PROFİL SEÇİMİ =======================
@Composable
fun ProfileGate(st: AppState, onPick: (Profile) -> Unit) {
    var pinFor by remember { mutableStateOf<Profile?>(null) }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("AkışTV", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text("Kim izliyor?")
        Spacer(Modifier.height(24.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            st.profiles.forEach { p ->
                Card(Modifier.size(110.dp).clickable { if (p.pin.isEmpty()) onPick(p) else pinFor = p }) {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(if (p.kids) "🧒" else "👤", style = MaterialTheme.typography.headlineMedium)
                        Text(p.name + if (p.pin.isNotEmpty()) " 🔒" else "", maxLines = 1, overflow = TextOverflow.Ellipsis)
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

// ======================= ANA EKRAN =======================
@Composable
fun MainScreen(st: AppState, profile: Profile, onSwitch: () -> Unit) {
    val scope = rememberCoroutineScope()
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
        d != null -> { BackHandler { detail = null }
            DetailScreen(d, st, profile, api, { detail = null }) { url, title, key -> startPlay(d, url, title, key) } }
        else -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf("🏠" to "Ana", "📺" to "Canlı", "🎬" to "Film", "🎞" to "Dizi", "📻" to "Radyo", "⚙" to "Ayar").forEachIndexed { i, (ic, lb) ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(ic) }, label = { Text(lb, maxLines = 1) })
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                if (account == null && tab != 5) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Henüz bir liste eklemedin.")
                        Button(onClick = { tab = 5 }) { Text("Liste ekle") }
                    }
                } else if (tab != 5 && (loading || cat == null)) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (error != null) {
                            Text("Hata: $error", color = MaterialTheme.colorScheme.error)
                            Button(onClick = { reload++ }) { Text("Tekrar dene") }
                        } else { CircularProgressIndicator(); Spacer(Modifier.height(12.dp)); Text("Liste yükleniyor…") }
                    }
                } else when (tab) {
                    0 -> HomeScreen(st, profile, cat!!, ::open)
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

// ======================= ANA SAYFA =======================
@Composable
fun HomeScreen(st: AppState, profile: Profile, cat: Catalog, onOpen: (Item) -> Unit) {
    val recents = st.recents[profile.id].orEmpty()
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val favs = remember(favKeys, cat) { cat.items.values.flatten().filter { it.key in favKeys } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Merhaba ${profile.name} 👋", style = MaterialTheme.typography.headlineSmall) }
        if (recents.isEmpty() && favs.isEmpty()) item { Text("İzlediklerin ve favorilerin burada görünecek. Canlı, Film ve Dizi sekmelerinden başla.") }
        if (recents.isNotEmpty()) item { Row2("Devam et", recents, onOpen) }
        if (favs.isNotEmpty()) item { Row2("Favoriler", favs, onOpen) }
    }
}

@Composable
private fun Row2(title: String, list: List<Item>, onOpen: (Item) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(list, key = { it.key }) { PosterCard(it) { onOpen(it) } } }
    }
}

@Composable
fun PosterCard(item: Item, onClick: () -> Unit) {
    Column(Modifier.width(110.dp).clickable(onClick = onClick)) {
        AsyncImage(item.image.ifEmpty { null }, null, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

// ======================= LİSTELER =======================
@Composable
fun ContentScreen(kind: Kind, cat: Catalog, st: AppState, profile: Profile, radio: Boolean, onOpen: (Item) -> Unit) {
    var sel by rememberSaveable(kind, radio) { mutableStateOf("all") }
    var q by rememberSaveable(kind, radio) { mutableStateOf("") }
    val cats = remember(cat, kind, radio) {
        cat.cats[kind].orEmpty().filter { if (kind != Kind.LIVE) true else radioRx.containsMatchIn(it.name) == radio }
    }
    val allowed = remember(cats) { cats.map { it.id }.toSet() }
    val favKeys = st.favs[profile.id].orEmpty().toSet()
    val list = remember(cat, sel, q, favKeys, allowed) {
        cat.items[kind].orEmpty().filter {
            it.catId in allowed &&
                (sel == "all" || (sel == "fav" && it.key in favKeys) || sel == it.catId) &&
                (q.isBlank() || it.title.contains(q, true))
        }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), singleLine = true, placeholder = { Text("Ara…") })
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(sel == "all", { sel = "all" }, { Text("Tümü") }) }
            item { FilterChip(sel == "fav", { sel = "fav" }, { Text("★ Favori") }) }
            items(cats, key = { it.id }) { c -> FilterChip(sel == c.id, { sel = c.id }, { Text(c.name, maxLines = 1) }) }
        }
        Text("${list.size} sonuç", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
        if (kind == Kind.LIVE) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.key }) { it ->
                    Row(Modifier.fillMaxWidth().clickable { onOpen(it) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(it.image.ifEmpty { null }, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Fit)
                        Spacer(Modifier.width(12.dp))
                        Text(it.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { st.toggleFav(profile.id, it) }) { Text(if (it.key in favKeys) "★" else "☆") }
                    }
                }
            }
        } else {
            LazyVerticalGrid(GridCells.Adaptive(110.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.key }) { PosterCard(it) { onOpen(it) } }
            }
        }
    }
}

// ======================= DETAY =======================
@Composable
fun DetailScreen(item: Item, st: AppState, profile: Profile, api: XtreamApi?, onBack: () -> Unit, onPlay: (url: String, title: String, key: String) -> Unit) {
    var info by remember { mutableStateOf<TmdbInfo?>(null) }
    var eps by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var season by remember { mutableIntStateOf(1) }
    var err by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.key, st.tmdbKey) {
        info = try { withContext(Dispatchers.IO) { Tmdb.fetch(st.tmdbKey, item.title, item.kind == Kind.SERIES) } } catch (e: Exception) { null }
    }
    LaunchedEffect(item.key) {
        if (item.kind == Kind.SERIES && api != null) {
            try { eps = withContext(Dispatchers.IO) { api.episodes(item.id) }; season = eps.firstOrNull()?.season ?: 1 } catch (e: Exception) { err = e.message }
        }
    }
    val fav = st.isFav(profile.id, item)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        TextButton(onClick = onBack) { Text("← Geri") }
        Row {
            AsyncImage((info?.poster?.ifEmpty { null }) ?: item.image.ifEmpty { null }, null,
                Modifier.width(130.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(item.title, style = MaterialTheme.typography.titleLarge)
                val r = info?.rating?.takeIf { it > 0 }?.let { "%.1f".format(it) } ?: item.rating.takeIf { it.isNotBlank() && it != "0" }
                if (r != null) Text("⭐ $r", color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.kind == Kind.MOVIE) {
                        val pos = st.progressOf(profile.id, item.key)
                        Button(onClick = { onPlay(item.url, item.title, item.key) }) { Text(if (pos > 5000) "▶ Devam et" else "▶ Oynat") }
                    }
                    OutlinedButton(onClick = { st.toggleFav(profile.id, item) }) { Text(if (fav) "★ Favoride" else "☆ Favori") }
                }
            }
        }
        info?.overview?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(12.dp)); Text(it) }
        info?.cast?.takeIf { it.isNotEmpty() }?.let { Spacer(Modifier.height(8.dp)); Text("Oyuncular: ${it.joinToString(", ")}", style = MaterialTheme.typography.bodySmall) }
        if (st.tmdbKey.isBlank()) Text("İpucu: Ayarlar'a TMDB anahtarı girersen afiş, özet ve oyuncular görünür.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))

        if (item.kind == Kind.SERIES) {
            Spacer(Modifier.height(16.dp))
            if (api == null) Text("Dizi bölümleri yalnızca Xtream hesaplarında desteklenir.")
            err?.let { Text("Hata: $it", color = MaterialTheme.colorScheme.error) }
            val seasons = eps.map { it.season }.distinct()
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                seasons.forEach { s -> FilterChip(season == s, { season = s }, { Text("Sezon $s") }) }
            }
            eps.filter { it.season == season }.forEach { e ->
                val key = "EP:${e.id}"
                val pos = st.progressOf(profile.id, key)
                Row(Modifier.fillMaxWidth().clickable { onPlay(e.url, "${item.title} S${e.season}B${e.num}", key) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(e.image.ifEmpty { null }, null, Modifier.width(100.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${e.num}. ${e.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (pos > 5000) Text("▶ ${pos / 60000} dk'da kaldı", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
    }
}

// ======================= AYARLAR =======================
@Composable
fun SettingsScreen(st: AppState, profile: Profile, onSwitch: () -> Unit, onReload: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var addAcc by remember { mutableStateOf(false) }
    var addProf by remember { mutableStateOf(false) }
    var tmdb by remember(st.tmdbKey) { mutableStateOf(st.tmdbKey) }

    val exportL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(st.exportJson().toByteArray()) }
            Toast.makeText(ctx, "Yedek kaydedildi", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { Toast.makeText(ctx, "Hata: ${e.message}", Toast.LENGTH_LONG).show() }
    }
    val importL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val t = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            st.importJson(t); onReload()
            Toast.makeText(ctx, "Yedek geri yüklendi", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { Toast.makeText(ctx, "Geçersiz yedek: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Listeler", style = MaterialTheme.typography.titleMedium)
        st.accounts.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(a.id == st.activeAccountId || (st.activeAccountId.isEmpty() && a == st.accounts.first()), { st.setActive(a.id) })
                Text("${a.name} (${a.type.uppercase()})", Modifier.weight(1f))
                TextButton(onClick = { st.removeAccount(a.id) }) { Text("Sil") }
            }
        }
        Button(onClick = { addAcc = true }) { Text("+ Liste ekle (Xtream / M3U)") }
        OutlinedButton(onClick = onReload) { Text("↻ Listeyi yenile") }

        HorizontalDivider()
        Text("Profiller", style = MaterialTheme.typography.titleMedium)
        st.profiles.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${if (p.kids) "🧒" else "👤"} ${p.name}${if (p.pin.isNotEmpty()) " 🔒" else ""}", Modifier.weight(1f))
                if (p.id != profile.id) TextButton(onClick = { st.removeProfile(p.id) }) { Text("Sil") }
            }
        }
        Button(onClick = { addProf = true }) { Text("+ Profil ekle") }
        OutlinedButton(onClick = onSwitch) { Text("Profil değiştir") }

        HorizontalDivider()
        Text("TMDB (afiş, özet, oyuncular)", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(tmdb, { tmdb = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("TMDB API anahtarı (ücretsiz)") })
        Button(onClick = { st.setTmdb(tmdb); Toast.makeText(ctx, "Kaydedildi", Toast.LENGTH_SHORT).show() }) { Text("Kaydet") }

        HorizontalDivider()
        Text("Yedekleme", style = MaterialTheme.typography.titleMedium)
        Text("Listeler, profiller, favoriler ve izleme ilerlemesi tek bir dosyaya yedeklenir.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { exportL.launch("akistv-yedek.json") }) { Text("Yedekle") }
            OutlinedButton(onClick = { importL.launch(arrayOf("application/json", "*/*")) }) { Text("Geri yükle") }
        }
    }

    if (addAcc) AddAccountDialog(onDismiss = { addAcc = false }) { acc, done ->
        scope.launch {
            try {
                if (acc.type == "xtream") withContext(Dispatchers.IO) { XtreamApi(acc).login() }
                st.addAccount(acc); addAcc = false; done(null)
            } catch (e: Exception) { done(e.message ?: "Bağlanılamadı") }
        }
    }
    if (addProf) AddProfileDialog(onDismiss = { addProf = false }) { n, pin, kids -> st.addProfile(n, pin, kids); addProf = false }
}

@Composable
private fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (Account, (String?) -> Unit) -> Unit) {
    var xt by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Liste ekle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(xt, { xt = true }, { Text("Xtream") }); FilterChip(!xt, { xt = false }, { Text("M3U") })
                }
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Ad") })
                if (xt) {
                    OutlinedTextField(server, { server = it }, singleLine = true, label = { Text("Sunucu (http://…:port)") })
                    OutlinedTextField(user, { user = it }, singleLine = true, label = { Text("Kullanıcı adı") })
                    OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text("Şifre") }, visualTransformation = PasswordVisualTransformation())
                } else OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("M3U adresi") })
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true; err = null
                val acc = Account(UUID.randomUUID().toString(), name.ifBlank { "Listem" }, if (xt) "xtream" else "m3u", server.trim(), user.trim(), pass, url.trim())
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
