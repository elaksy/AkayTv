package com.akay.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Davet kodu ile erişim. Depodaki access.json: { "enabled": true, "codes": [ { "id": "k01", "hash": "…" } ], "revoked": ["k07"] }
 * - Dosya yoksa ya da enabled=true değilse kapı kapalıdır, herkes girer (güvenli açılış).
 * - Kodlar dosyada düz yazı değil, tuzlu SHA-256 özeti olarak durur. Kod iptali: id'yi "revoked" listesine ekle ya da girdiyi sil.
 * - Doğrulanmış cihaz, internet yokken 14 gün daha çalışır.
 */
object Access {
    private const val URL = "https://raw.githubusercontent.com/elaksy/AkayTv/main/access.json"
    private const val SALT = "akaytv-erisim:"
    const val GRACE_MS = 14L * 24 * 3600 * 1000
    const val OPEN_MS = 24L * 3600 * 1000

    fun norm(c: String) = c.trim().lowercase().filter { it.isLetterOrDigit() }
    fun hash(c: String) = MessageDigest.getInstance("SHA-256").digest((SALT + norm(c)).toByteArray()).joinToString("") { "%02x".format(it) }

    sealed class Res {
        object Open : Res()                    // kapı kapalı: herkes girer
        data class Ok(val id: String) : Res()
        object Denied : Res()
        object Offline : Res()
        data class Limit(val max: Int) : Res() // kod en fazla cihaz sayısına ulaştı
    }

    /** Bu kuruluma özel rastgele kimlik (cihaz bilgisi okunmaz). */
    fun deviceId(pf: Prefs): String = pf.str("accessDev", "").ifEmpty { java.util.UUID.randomUUID().toString().also { pf.set("accessDev", it) } }

    fun check(codeHash: String, dev: String = ""): Res {
        val j: JsonObject = try { JsonParser.parseString(Http.get(URL)).asJsonObject }
        catch (e: Exception) { return if (e.message.orEmpty().contains("404")) Res.Open else Res.Offline }
        if (j.get("enabled")?.let { it.isJsonPrimitive && it.asBoolean } != true) return Res.Open
        if (codeHash.isEmpty()) return Res.Denied
        val revoked = j.get("revoked")?.asJsonArray?.map { it.asString }?.toSet().orEmpty()
        for (o in j.get("codes")?.objs().orEmpty()) {
            if (o.str("hash").equals(codeHash, true) && o.str("id") !in revoked) {
                val id = o.str("id")
                // Cihaz sınırı: access.json'da "server" adresi varsa sunucuya sorulur; ulaşılamazsa engellenmez.
                val server = j.str("server").trimEnd('/')
                if (server.startsWith("https://") && dev.isNotEmpty()) {
                    try {
                        val body = okhttp3.FormBody.Builder().add("id", id).add("hash", codeHash).add("dev", dev).build()
                        Http.client.newCall(okhttp3.Request.Builder().url("$server/check").post(body).build()).execute().use { r ->
                            val rj = JsonParser.parseString(r.body?.string().orEmpty()).asJsonObject
                            if (rj.get("ok")?.asBoolean == false) return if (rj.str("reason") == "limit") Res.Limit(rj.get("max")?.asInt ?: 0) else Res.Denied
                        }
                    } catch (e: Exception) { Diag.log("erisim", "sunucuya ulaşılamadı: ${e.message}") }
                }
                return Res.Ok(id)
            }
        }
        return Res.Denied
    }
}

@Composable
fun AccessGate(st: AppState, content: @Composable () -> Unit) {
    val pf = st.prefs
    val now = System.currentTimeMillis()
    val storedHash = pf.str("accessHash", "")
    val okAt = pf.str("accessOkAt", "0").toLongOrNull() ?: 0L
    val openAt = pf.str("accessOpenAt", "0").toLongOrNull() ?: 0L
    // 0 = doğrulanıyor, 1 = içerik, 2 = kod ekranı
    var mode by remember {
        mutableIntStateOf(if (storedHash.isNotEmpty() && now - okAt < Access.GRACE_MS) 1 else if (now - openAt < Access.OPEN_MS) 1 else 0)
    }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val r = withContext(Dispatchers.IO) { Access.check(storedHash, Access.deviceId(pf)) }
        val t = System.currentTimeMillis()
        when (r) {
            is Access.Res.Open -> { pf.set("accessOpenAt", t.toString()); mode = 1 }
            is Access.Res.Ok -> { pf.set("accessOkAt", t.toString()); pf.set("accessId", r.id); mode = 1 }
            is Access.Res.Denied -> {
                if (storedHash.isNotEmpty()) msg = "Bu davet kodunun erişimi kaldırılmış. Seni davet eden kişiden yeni kod iste."
                pf.set("accessHash", ""); pf.set("accessId", ""); pf.set("accessOkAt", "0"); mode = 2
            }
            is Access.Res.Limit -> {
                msg = "Bu kod en fazla ${r.max} cihazda kullanılabilir ve sınıra ulaşıldı. Seni davet eden kişiden cihazını sıfırlamasını iste."
                pf.set("accessHash", ""); pf.set("accessId", ""); pf.set("accessOkAt", "0"); mode = 2
            }
            is Access.Res.Offline -> {
                val ok = storedHash.isNotEmpty() && t - okAt < Access.GRACE_MS
                if (!ok) { msg = "İnternete bağlanılamadı. Bağlantını kontrol edip uygulamayı yeniden aç."; mode = 2 }
            }
        }
    }

    when (mode) {
        1 -> content()
        else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF241660), Color(0xFF07070F)))).padding(24.dp), contentAlignment = Alignment.Center) {
            if (mode == 0) CircularProgressIndicator()
            else Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AkaiWordmark(40.sp)
                Spacer(Modifier.height(10.dp))
                Text("Davet kodunu gir", color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp)
                Spacer(Modifier.height(4.dp))
                Text("Bu uygulama yalnızca davet edilenler içindir. Kodu seni davet eden kişiden al.", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(code, { code = it; if (!busy) msg = "" }, singleLine = true, label = { Text("Davet kodu") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None), modifier = Modifier.fillMaxWidth())
                if (msg.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(msg, color = Color(0xFFFF8A80), fontSize = 13.sp) }
                Spacer(Modifier.height(16.dp))
                GradButton(if (busy) "Kontrol ediliyor…" else "Devam", enabled = !busy && Access.norm(code).length >= 4) {
                    busy = true; msg = ""
                    scope.launch {
                        val h = Access.hash(code)
                        val r = withContext(Dispatchers.IO) { Access.check(h, Access.deviceId(pf)) }
                        val t = System.currentTimeMillis()
                        when (r) {
                            is Access.Res.Open -> { pf.set("accessOpenAt", t.toString()); mode = 1 }
                            is Access.Res.Ok -> { pf.set("accessHash", h); pf.set("accessId", r.id); pf.set("accessOkAt", t.toString()); mode = 1 }
                            is Access.Res.Denied -> msg = "Kod geçersiz ya da erişimi kaldırılmış."
                            is Access.Res.Limit -> msg = "Bu kod en fazla ${r.max} cihazda kullanılabilir ve sınıra ulaşıldı. Seni davet eden kişiden cihazını sıfırlamasını iste."
                            is Access.Res.Offline -> msg = "İnternete bağlanılamadı. Bağlantını kontrol edip tekrar dene."
                        }
                        busy = false
                    }
                }
            }
        }
    }
}
