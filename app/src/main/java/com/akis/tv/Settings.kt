package com.akis.tv

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Profil kartı
        AkayCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(profile.name, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(if (profile.kids) "Çocuk profili" else "Standart profil", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
                }
                GhostButton("Değiştir") { onSwitch() }
            }
        }

        AkayCard {
            SectionTitle("📡 Listelerim")
            Spacer(Modifier.height(8.dp))
            st.accounts.forEach { a ->
                val active = a.id == st.activeAccountId || (st.activeAccountId.isEmpty() && a == st.accounts.first())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(active, { st.setActive(a.id) })
                    Column(Modifier.weight(1f)) {
                        Text(a.name)
                        Text(if (a.type == "xtream") "Xtream • bitiş ${fmtExp(st.expiry[a.id].orEmpty())}" else "M3U", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                    TextButton(onClick = { st.removeAccount(a.id) }) { Text("Sil") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradButton("+ Liste ekle") { addAcc = true }
                GhostButton("↻ Yenile") { onReload() }
            }
        }

        AkayCard {
            SectionTitle("👥 Profiller")
            Spacer(Modifier.height(8.dp))
            st.profiles.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.name, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("${p.name}${if (p.kids) " 🧒" else ""}${if (p.pin.isNotEmpty()) " 🔒" else ""}", Modifier.weight(1f))
                    if (p.id != profile.id) TextButton(onClick = { st.removeProfile(p.id) }) { Text("Sil") }
                }
            }
            Spacer(Modifier.height(8.dp))
            GhostButton("+ Profil ekle") { addProf = true }
        }

        AkayCard {
            SectionTitle("🎬 TMDB (afiş, özet, oyuncular)")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(tmdb, { tmdb = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("TMDB API anahtarı (ücretsiz)") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(10.dp))
            GradButton("Kaydet") { st.setTmdb(tmdb); Toast.makeText(ctx, "Kaydedildi", Toast.LENGTH_SHORT).show() }
        }

        AkayCard {
            SectionTitle("☁ Yedekleme")
            Spacer(Modifier.height(4.dp))
            Text("Listeler, profiller, favoriler ve izleme ilerlemesi tek dosyaya yedeklenir.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradButton("Yedekle") { exportL.launch("akaytv-yedek.json") }
                GhostButton("Geri yükle") { importL.launch(arrayOf("application/json", "*/*")) }
            }
        }

        Text("AkayTV 1.0", Modifier.fillMaxWidth(), color = Color.White.copy(alpha = 0.35f), fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
private fun AddAccountDialog(onDismiss: () -> Unit, onAdd: (Account, (String?) -> Unit) -> Unit) {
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
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && (mode != 2 || fileUrl.isNotEmpty()), onClick = {
                busy = true; err = null
                val acc = Account(accId, name.ifBlank { "Listem" }, if (mode == 0) "xtream" else "m3u", server.trim(), user.trim(), pass, if (mode == 2) fileUrl else url.trim())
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
