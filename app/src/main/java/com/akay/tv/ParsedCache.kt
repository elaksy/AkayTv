package com.akay.tv

import java.io.*

/**
 * İşlenmiş M3U sonucunu diske kaydeder: liste değişmediyse ayrıştırma atlanır (büyük listelerde açılışı belirgin hızlandırır).
 * Geçerlilik: ham liste dosyasının boyutu ve değişme zamanı kayıttakiyle aynı olmalı.
 */
object ParsedCache {
    private const val VER = 2

    private fun file(url: String): File? = ListCache.dir?.let { File(it, ListCache.key(url) + ".cat") }
    private fun body(url: String): File? = ListCache.dir?.let { File(it, ListCache.key(url) + ".txt") }

    private fun DataOutputStream.str(s: String?) { val b = (s ?: "").toByteArray(Charsets.UTF_8); writeInt(b.size); write(b) }
    private fun DataInputStream.str(): String { val n = readInt(); if (n < 0 || n > 8_000_000) throw IOException("bozuk"); val b = ByteArray(n); readFully(b); return String(b, Charsets.UTF_8) }

    fun save(url: String, c: Catalog) {
        val f = file(url) ?: return; val b = body(url) ?: return
        if (!b.exists()) return
        try {
            val tmp = File(f.path + ".tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 1 shl 16)).use { o ->
                o.writeInt(VER); o.writeLong(b.length()); o.writeLong(b.lastModified())
                val kinds = Kind.values()
                o.writeInt(kinds.size)
                for (k in kinds) {
                    o.writeInt(k.ordinal)
                    val cats = c.cats[k].orEmpty(); o.writeInt(cats.size)
                    for (x in cats) { o.str(x.id); o.str(x.name) }
                    val items = c.items[k].orEmpty(); o.writeInt(items.size)
                    for (i in items) {
                        o.str(i.id); o.str(i.title); o.str(i.image); o.str(i.catId); o.str(i.url); o.str(i.ext)
                        o.str(i.epgId); o.str(i.rating); o.str(i.acc); o.str(i.from)
                    }
                }
            }
            tmp.renameTo(f)
        } catch (_: Throwable) { try { f.delete() } catch (_: Throwable) { } }
    }

    /** Geçerli kayıt varsa yükler, yoksa null döner. */
    fun load(url: String): Catalog? {
        val f = file(url) ?: return null; val b = body(url) ?: return null
        if (!f.exists() || !b.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(f), 1 shl 16)).use { i ->
                if (i.readInt() != VER) return null
                if (i.readLong() != b.length() || i.readLong() != b.lastModified()) return null
                val cats = LinkedHashMap<Kind, List<Cat>>(); val items = LinkedHashMap<Kind, List<Item>>()
                val kinds = Kind.values()
                repeat(i.readInt()) {
                    val k = kinds[i.readInt()]
                    val cl = ArrayList<Cat>(); repeat(i.readInt()) { cl += Cat(i.str(), i.str()) }
                    val n = i.readInt(); val il = ArrayList<Item>(n)
                    repeat(n) {
                        val id = i.str(); val title = i.str(); val image = i.str(); val catId = i.str(); val u = i.str(); val ext = i.str()
                        val epg = i.str(); val rating = i.str(); val acc = i.str(); val from = i.str()
                        il += Item(k, id, title, image, catId, u, ext, epg, rating, acc, from)
                    }
                    cats[k] = cl; items[k] = il
                }
                Catalog(cats, items)
            }
        } catch (_: Throwable) { null }
    }
}
