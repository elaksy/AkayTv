@file:Suppress("UNUSED_PARAMETER")

package android.content

import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import com.akay.tv.desktop.Desk
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

open class Context {
    open val applicationContext: Context get() = this
    open val filesDir: File get() = Desk.filesDir
    open val cacheDir: File get() = Desk.cacheDir
    open val packageName: String get() = "com.akay.tv"
    open val packageManager: PackageManager get() = PackageManager
    open val resources: Resources get() = Resources
    open val contentResolver: ContentResolver get() = ContentResolver
    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences = Desk.prefs(name)
    open fun getSystemService(name: String): Any? = Desk.service(name)
    open fun startActivity(intent: Intent) = Desk.startActivity(intent)
    open fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? = null

    companion object {
        const val MODE_PRIVATE = 0
        const val NOTIFICATION_SERVICE = "notification"
        const val ALARM_SERVICE = "alarm"
        const val BATTERY_SERVICE = "battery"
        const val POWER_SERVICE = "power"
        const val AUDIO_SERVICE = "audio"
        const val UI_MODE_SERVICE = "uimode"
    }
}

open class ContextWrapper(val baseContext: Context) : Context()

object ContentResolver {
    fun openInputStream(uri: Uri): InputStream? = uri.toFile()?.takeIf { it.isFile }?.inputStream()
}

class IntentFilter(val action: String)

abstract class BroadcastReceiver { abstract fun onReceive(ctx: Context, intent: Intent) }

class ComponentName(val pkg: String, val cls: String)

open class Intent(var action: String? = null, var data: Uri? = null) {
    var type: String? = null
    var target: Class<*>? = null
    val extras = HashMap<String, Any>()

    constructor(ctx: Context, cls: Class<*>) : this() { target = cls }

    fun setType(t: String): Intent { type = t; return this }
    fun setDataAndType(u: Uri, t: String): Intent { data = u; type = t; return this }
    fun putExtra(k: String, v: String): Intent { extras[k] = v; return this }
    fun addFlags(f: Int): Intent = this
    fun getStringExtra(k: String): String? = extras[k] as? String
    fun getIntExtra(k: String, d: Int): Int = extras[k] as? Int ?: d
    @Suppress("UNCHECKED_CAST")
    fun getStringArrayListExtra(k: String): ArrayList<String>? = extras[k] as? ArrayList<String>

    companion object {
        const val ACTION_VIEW = "android.intent.action.VIEW"
        const val ACTION_SEND = "android.intent.action.SEND"
        const val ACTION_SEARCH = "android.intent.action.SEARCH"
        const val ACTION_BATTERY_CHANGED = "android.intent.action.BATTERY_CHANGED"
        const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
        const val EXTRA_TEXT = "android.intent.extra.TEXT"
        const val FLAG_ACTIVITY_NEW_TASK = 0x10000000
        const val FLAG_GRANT_READ_URI_PERMISSION = 1
        fun createChooser(i: Intent, title: String): Intent = i
    }
}

/** Android SharedPreferences karşılığı: her dosya bir JSON; yazma önce geçici dosyaya yapılır. */
class SharedPreferences(private val file: File) {
    private val map: JsonObject = try {
        if (file.exists()) JsonParser.parseString(file.readText()).asJsonObject else JsonObject()
    } catch (e: Exception) {
        try { file.copyTo(File(file.path + ".bozuk"), true) } catch (_: Exception) {}
        JsonObject()
    }

    val all: Map<String, Any> @Synchronized get() = map.entrySet().associate { (k, v) ->
        val p = v.asJsonPrimitive
        k to (if (p.isBoolean) p.asBoolean else p.asString)
    }
    @Synchronized fun getString(k: String, d: String?): String? = map.get(k)?.asString ?: d
    @Synchronized fun getBoolean(k: String, d: Boolean): Boolean = map.get(k)?.asBoolean ?: d

    fun edit() = Editor()

    inner class Editor {
        private val ops = ArrayList<(JsonObject) -> Unit>()
        fun putString(k: String, v: String): Editor { ops += { it.addProperty(k, v) }; return this }
        fun putBoolean(k: String, v: Boolean): Editor { ops += { it.addProperty(k, v) }; return this }
        fun clear(): Editor { ops += { o -> o.keySet().toList().forEach { o.remove(it) } }; return this }
        fun apply() {
            synchronized(this@SharedPreferences) {
                ops.forEach { it(map) }
                try {
                    file.parentFile.mkdirs()
                    val tmp = File(file.path + ".tmp"); tmp.writeText(map.toString())
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } catch (e: Exception) { System.err.println("Ayar yazılamadı: $e") }
            }
        }
    }
}
