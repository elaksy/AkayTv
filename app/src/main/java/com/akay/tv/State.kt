package com.akay.tv

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

private data class Backup(
    val accounts: List<Account> = emptyList(), val profiles: List<Profile> = emptyList(),
    val favs: Map<String, List<String>> = emptyMap(), val recents: Map<String, List<Item>> = emptyMap(),
    val progress: Map<String, Long> = emptyMap(), val tmdbKey: String = ""
)

/** Tüm kalıcı durum burada; değişiklikler Compose'u otomatik günceller. */
class AppState(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("akay", Context.MODE_PRIVATE)
    private val g = Gson()
    val prefs = Prefs(ctx)

    private inline fun <reified T> load(k: String, def: T): T = try {
        sp.getString(k, null)?.let { g.fromJson<T>(it, object : TypeToken<T>() {}.type) } ?: def
    } catch (e: Exception) { def }

    private fun save(k: String, v: Any) { sp.edit().putString(k, g.toJson(v)).apply() }

    var accounts by mutableStateOf(load<List<Account>>("accounts", emptyList())); private set
    var profiles by mutableStateOf(load("profiles", listOf(Profile("default", "Ben")))); private set
    var activeAccountId by mutableStateOf(sp.getString("activeAccount", "") ?: ""); private set
    var favs by mutableStateOf(load<Map<String, List<String>>>("favs", emptyMap())); private set
    var recents by mutableStateOf(load<Map<String, List<Item>>>("recents", emptyMap())); private set
    var progress by mutableStateOf(load<Map<String, Long>>("progress", emptyMap())); private set
    private var tmdbStored by mutableStateOf(sp.getString("tmdbKey", "") ?: "")
    /** Gömülü anahtar (CI gizli değişkeni) varsa o; yoksa bu cihazda daha önce kaydedilmiş olan. Arayüzde gösterilmez/değiştirilemez. */
    val tmdbKey: String get() = BuildConfig.TMDB_KEY.ifBlank { tmdbStored }
    val tmdbBuiltIn: Boolean get() = BuildConfig.TMDB_KEY.isNotBlank()

    var expiry by mutableStateOf(load<Map<String, String>>("expiry", emptyMap())); private set
    fun setExpiry(id: String, v: String) { expiry = expiry + (id to v); save("expiry", expiry) }
    fun setProfileAvatar(id: String, avatar: Int) {
        profiles = profiles.map { if (it.id == id) it.copy(avatar = avatar) else it }; save("profiles", profiles)
    }
    fun renameProfile(id: String, name: String) {
        profiles = profiles.map { if (it.id == id) it.copy(name = name) else it }; save("profiles", profiles)
    }

    var setupSkipped by mutableStateOf(sp.getBoolean("skipSetup", false)); private set
    fun skipSetup() { setupSkipped = true; sp.edit().putBoolean("skipSetup", true).apply() }

    fun addAccount(a: Account) { accounts = accounts + a; save("accounts", accounts); setActive(a.id) }
    fun addPreset(a: Account) {
        if (accounts.none { it.id == a.id }) { accounts = accounts + a; save("accounts", accounts) }
        setActive(a.id)
    }
    /** Yayıncı listelerini uygular: "rm-" listeleri güncellenir/eklenir/kaldırılır, kullanıcının kendi listeleri korunur. */
    fun applyRemote(remote: List<Account>) {
        val urls = remote.map { it.url }.filter { it.isNotBlank() }.toSet()
        val hasBuiltin = remote.any { it.type == "builtin" }
        val codeAccs = accounts.filter { it.id.startsWith("cd-") }
        val mine = accounts.filter { a ->
            !a.id.startsWith("rm-") && !a.id.startsWith("cd-") && !(a.url.isNotBlank() && a.url in urls) && !(hasBuiltin && a.id == PRESET_OPEN_ID)
        }
        val merged = codeAccs + remote + mine
        if (merged != accounts) { accounts = merged; save("accounts", accounts) }
        if (activeAccountId.isEmpty() || accounts.none { it.id == activeAccountId }) setActive(accounts.firstOrNull()?.id ?: "")
    }
    /** Kodla açılan özel bölüm hesaplarını değiştirir; hep listenin en başında durur. */
    fun applyCodes(codeAccs: List<Account>, replace: Boolean) {
        if (!replace) return
        val rest = accounts.filterNot { it.id.startsWith("cd-") }
        val merged = codeAccs + rest
        if (merged != accounts) { accounts = merged; save("accounts", accounts) }
        if (activeAccountId.isEmpty() || accounts.none { it.id == activeAccountId }) setActive(accounts.firstOrNull()?.id ?: "")
    }
    fun removeAccount(id: String) {
        accounts = accounts.filterNot { it.id == id }; save("accounts", accounts)
        if (activeAccountId == id) setActive(accounts.firstOrNull()?.id ?: "")
    }
    fun setActive(id: String) { activeAccountId = id; sp.edit().putString("activeAccount", id).apply() }

    fun addProfile(name: String, pin: String, kids: Boolean) {
        profiles = profiles + Profile(UUID.randomUUID().toString(), name, pin, kids); save("profiles", profiles)
    }
    fun removeProfile(id: String) {
        if (profiles.size <= 1) return
        profiles = profiles.filterNot { it.id == id }; save("profiles", profiles)
    }

    fun setTarget(id: String, t: String) {
        accounts = accounts.map { if (it.id == id) it.copy(target = t) else it }; save("accounts", accounts)
    }
    fun moveAccount(id: String, dir: Int) {
        val i = accounts.indexOfFirst { it.id == id }; val j = i + dir
        if (i < 0 || j !in accounts.indices) return
        val l = accounts.toMutableList(); val t = l[i]; l[i] = l[j]; l[j] = t
        accounts = l; save("accounts", accounts)
    }
    fun removeRecent(pid: String, item: Item) {
        recents = recents + (pid to recents[pid].orEmpty().filterNot { it.key == item.key }); save("recents", recents)
        progress = progress - "$pid|${item.key}"; save("progress", progress)
    }
    fun clearRecents(pid: String) { recents = recents + (pid to emptyList()); save("recents", recents) }
    fun clearFavs(pid: String) { favs = favs + (pid to emptyList()); save("favs", favs) }
    fun clearProgress() { progress = emptyMap(); save("progress", progress) }

    /** Haftalık otomatik yedek: uygulama dosyalarına yazılır. */
    fun autoBackup(ctx: Context) {
        if (!prefs.bool("autoBackup", false)) return
        val last = prefs.str("lastBackup", "0").toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last < 7L * 24 * 3600 * 1000) return
        try {
            java.io.File(ctx.filesDir, "auto-backup.json").writeText(exportJson())
            prefs.set("lastBackup", System.currentTimeMillis())
        } catch (e: Exception) { }
    }

    fun isFav(pid: String, it: Item) = favs[pid].orEmpty().contains(it.key)
    fun toggleFav(pid: String, it: Item) {
        val cur = favs[pid].orEmpty()
        favs = favs + (pid to if (it.key in cur) cur - it.key else cur + it.key); save("favs", favs)
    }

    fun addRecent(pid: String, it: Item) {
        val cur = recents[pid].orEmpty().filterNot { r -> r.key == it.key }
        recents = recents + (pid to (listOf(it) + cur).take(20)); save("recents", recents)
    }

    fun progressOf(pid: String, key: String): Long = progress["$pid|$key"] ?: 0L
    fun setProgress(pid: String, key: String, ms: Long) { progress = progress + ("$pid|$key" to ms); save("progress", progress) }

    fun setTmdb(k: String) { tmdbStored = k.trim(); sp.edit().putString("tmdbKey", tmdbStored).apply() }

    fun exportJson(): String = g.toJson(Backup(accounts, profiles, favs, recents, progress, ""))
    fun importJson(json: String) {
        val b = g.fromJson(json, Backup::class.java)
        accounts = b.accounts; save("accounts", accounts)
        profiles = b.profiles.ifEmpty { listOf(Profile("default", "Ben")) }; save("profiles", profiles)
        favs = b.favs; save("favs", favs)
        recents = b.recents; save("recents", recents)
        progress = b.progress; save("progress", progress)
        if (b.tmdbKey.isNotBlank()) setTmdb(b.tmdbKey)
        setActive(accounts.firstOrNull()?.id ?: "")
    }
}

// ---------- Program hatırlatıcı ----------
class EpgReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("epg", "Program hatırlatıcı", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(ctx, "epg")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(intent.getStringExtra("t") ?: "Program başlıyor")
            .setContentText(intent.getStringExtra("c") ?: "")
            .setAutoCancel(true).build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
    }
}

fun scheduleReminder(ctx: Context, title: String, channel: String, startMs: Long) {
    val i = Intent(ctx, EpgReminderReceiver::class.java).putExtra("t", title).putExtra("c", channel)
    val pi = PendingIntent.getBroadcast(ctx, (title + startMs).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(startMs - 60_000, System.currentTimeMillis() + 1000), pi)
}

// ---------- Chromecast ----------
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder().setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID).build()
    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
