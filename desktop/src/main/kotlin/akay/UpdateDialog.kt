package com.akay.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun UpdateDialog() {
    val info = Updater.pending ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var err by remember { mutableStateOf<String?>(null) }
    val busy = Updater.progress != null
    val notes = remember(info.notes) {
        info.notes.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("Merge pull request") && !it.startsWith("🤖") && !it.startsWith("http") && !it.startsWith("Co-Authored") && !it.startsWith("Claude-Session") }
    }
    val card = Color(0x1AFFFFFF)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!busy) Updater.pending = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF0A0A18), Color(0xFF07070F)))), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AkaiWordmark(34.sp)
                Spacer(Modifier.height(18.dp))
                Text("🚀 Yeni sürüm hazır", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("v${Updater.currentName(ctx)}  →  v1.0.${info.code}", color = Color.White, fontSize = 14.sp)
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
                        "✔  Dosya yalnızca resmi GitHub sürümünden (elaksy/AkayTv) indirilir.",
                        "✔  Akay anahtarıyla imzalanmamış dosya çalıştırılmaz.",
                        "✔  Verilerin ve ayarların korunur; uygulama kapanıp yeni sürümle açılır."
                    ).forEach { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
                }
                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)))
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
                            val f = withContext(Dispatchers.IO) { Updater.download(ctx, info) { p -> Updater.progress = "İndiriliyor… %$p" } }
                            Updater.progress = "Güvenlik doğrulaması yapılıyor…"
                            withContext(Dispatchers.IO) { Updater.verify(ctx, f, info.sha256) }
                            Updater.install(ctx, f)
                        } catch (e: Exception) { Updater.progress = null; err = e.message ?: "İndirilemedi" }
                    }
                }
                TextButton(enabled = !busy, onClick = { Updater.pending = null }) { Text("Daha sonra", color = Color.White.copy(alpha = 0.6f)) }
            }
        }
    }
}
