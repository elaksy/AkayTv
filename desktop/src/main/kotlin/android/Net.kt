package android.net

import java.io.File
import java.net.URI
import java.net.URLEncoder

class Uri private constructor(private val s: String) {
    private val body: String get() = s.substringBefore('#').substringBefore('?')
    val scheme: String? get() = Regex("^([a-zA-Z][a-zA-Z0-9+.-]+):").find(s)?.groupValues?.get(1)
    private val authority: String get() = if ("://" in body) body.substringAfter("://").substringBefore('/').substringAfterLast('@') else ""
    val host: String? get() = authority.substringBefore(':').ifEmpty { null }
    val port: Int get() = authority.substringAfter(':', "").toIntOrNull() ?: -1
    val lastPathSegment: String?
        get() = toFile()?.name ?: body.substringAfter("://").trimEnd('/').substringAfterLast('/', "").ifEmpty { null }

    fun toFile(): File? = try { if (s.startsWith("file:")) File(URI(s)) else null } catch (e: Exception) { null }
    override fun toString() = s
    override fun equals(other: Any?) = other is Uri && other.s == s
    override fun hashCode() = s.hashCode()

    companion object {
        fun parse(s: String) = Uri(s)
        fun fromFile(f: File) = Uri(f.toURI().toString())
        fun encode(s: String): String = encode(s, null)
        fun encode(s: String, allow: String?): String {
            val out = StringBuilder()
            for (ch in s) {
                if (ch.isAsciiSafe() || allow?.indexOf(ch)?.let { it >= 0 } == true) out.append(ch)
            else out.append(URLEncoder.encode(ch.toString(), "UTF-8").replace("+", "%20"))
            }
            // Vekil çiftler (emoji vb.) parça parça kodlanamaz
            return if (s.any { it.isSurrogate() }) URLEncoder.encode(s, "UTF-8").replace("+", "%20").let { e -> if (allow?.contains('/') == true) e.replace("%2F", "/") else e } else out.toString()
        }
        private fun Char.isAsciiSafe() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this in "_-!.~'()*"
    }
}
