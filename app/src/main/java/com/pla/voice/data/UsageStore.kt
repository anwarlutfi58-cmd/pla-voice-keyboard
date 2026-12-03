package com.pla.voice.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * RONDE 11: memori pemakaian emoji & stiker.
 *
 * Setiap emoji / stiker yang dipencet di panel dicatat di sini:
 * item apa, berapa kali dipakai, kapan terakhir, dan di aplikasi apa
 * (nama paket dari EditorInfo sesi masukan). Dari catatan ini panel
 * menyusun bagian "Terakhir Dipakai" dan mengurutkan stiker menurut
 * kebiasaan pada aplikasi yang sedang dibuka — stiker yang paling
 * sering dipakai di WhatsApp tampil paling depan saat keyboard dibuka
 * di WhatsApp, dan begitu pula di aplikasi lain. Inilah "memori
 * cerdas" versi yang mungkin di Android: keyboard TIDAK mengambil
 * stiker dari dalam aplikasi lain (aplikasi lain tidak membukanya),
 * melainkan menata koleksinya sendiri dari kebiasaan pemakaian.
 *
 * Semua catatan hanya tersimpan di usage_stats.json (penyimpanan
 * privat aplikasi), tidak dikirim ke mana pun, dan hilang bersih
 * bila aplikasi dihapus.
 *
 * ANTI-DELAY: pencatatan di jalur ketukan hanya memperbarui peta di
 * memori (ConcurrentHashMap + field @Volatile); penulisan JSON ke
 * disk dijadwalkan dengan debounce 800 ms dan berjalan seluruhnya di
 * thread latar — persis pola WordBank ronde 3/6. Jalur tombol tidak
 * pernah menunggu disk atau kunci bersama.
 */
object UsageStore {

    /** Statistik satu item (emoji atau stiker), global + per aplikasi. */
    class Stat(
        @Volatile var count: Int = 0,
        @Volatile var last: Long = 0L,
        val perPkg: MutableMap<String, PkgStat> = HashMap()
    )

    class PkgStat(@Volatile var count: Int = 0, @Volatile var last: Long = 0L)

    private const val MAX_ITEMS = 400

    private val emojiStats = java.util.concurrent.ConcurrentHashMap<String, Stat>()
    private val stickerStats = java.util.concurrent.ConcurrentHashMap<String, Stat>()

    @Volatile private var file: File? = null
    @Volatile private var loaded = false

    // RONDE 16: executor TERJADWAL — penyimpanan tidak lagi lewat
    // Handler thread utama sama sekali (dulu writeSnapshot berjalan di
    // main thread: menyalin dua peta + menyiapkan tulis di jalur UI).
    private val saveExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "usagestore-save").apply { isDaemon = true }
    }
    @Volatile private var pendingSave: java.util.concurrent.ScheduledFuture<*>? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "usage_stats.json")
        file = f
        // Muat di latar: panel tidak menunggu disk saat service dibuat.
        saveExecutor.execute {
            try {
                if (f.exists()) {
                    val root = JSONObject(f.readText())
                    readMap(root.optJSONObject("emoji"), emojiStats)
                    readMap(root.optJSONObject("sticker"), stickerStats)
                }
            } catch (_: Exception) {
            }
            loaded = true
        }
    }

    private fun readMap(obj: JSONObject?, into: java.util.concurrent.ConcurrentHashMap<String, Stat>) {
        if (obj == null) return
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val o = obj.optJSONObject(key) ?: continue
            val st = Stat(o.optInt("c"), o.optLong("l"))
            val per = o.optJSONObject("p")
            if (per != null) {
                val pk = per.keys()
                while (pk.hasNext()) {
                    val pkg = pk.next()
                    val po = per.optJSONObject(pkg) ?: continue
                    st.perPkg[pkg] = PkgStat(po.optInt("c"), po.optLong("l"))
                }
            }
            into[key] = st
        }
    }

    private fun writeMap(map: Map<String, Stat>): JSONObject {
        val out = JSONObject()
        for ((key, st) in map) {
            val o = JSONObject()
            o.put("c", st.count)
            o.put("l", st.last)
            if (st.perPkg.isNotEmpty()) {
                val per = JSONObject()
                for ((pkg, ps) in st.perPkg) {
                    val po = JSONObject()
                    po.put("c", ps.count)
                    po.put("l", ps.last)
                    per.put(pkg, po)
                }
                o.put("p", per)
            }
            out.put(key, o)
        }
        return out
    }

    /** Ambil salinan dangkal kedua peta di bawah kunci singkat, lalu tulis JSON di latar. */
    private fun writeSnapshot() {
        val f = file ?: return
        if (!loaded) return // jangan menimpa berkas sebelum isinya selesai dimuat
        val emojiCopy: Map<String, Stat>
        val stickerCopy: Map<String, Stat>
        synchronized(this) {
            emojiCopy = HashMap(emojiStats)
            stickerCopy = HashMap(stickerStats)
        }
        saveExecutor.execute {
            try {
                val root = JSONObject()
                root.put("emoji", writeMap(emojiCopy))
                root.put("sticker", writeMap(stickerCopy))
                val tmp = File(f.parentFile, "usage_stats.json.tmp")
                tmp.writeText(root.toString())
                tmp.renameTo(f)
            } catch (_: Exception) {
            }
        }
    }

    private fun scheduleSave() {
        // RONDE 16: debounce 800 ms -> 5 detik dan seluruhnya di latar:
        // pencatatan emoji/stiker yang beruntun menyatu jadi SATU
        // penulisan, dan thread utama tidak tersentuh sama sekali.
        try {
            pendingSave?.cancel(false)
            pendingSave = saveExecutor.schedule({ writeSnapshot() }, 5, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Exception) {}
    }

    private fun record(map: java.util.concurrent.ConcurrentHashMap<String, Stat>, id: String, pkg: String?) {
        val now = System.currentTimeMillis()
        val st = map.getOrPut(id) { Stat() }
        synchronized(st) {
            st.count++
            st.last = now
            if (!pkg.isNullOrBlank()) {
                val ps = st.perPkg.getOrPut(pkg) { PkgStat() }
                ps.count++
                ps.last = now
            }
        }
        if (map.size > MAX_ITEMS) prune(map)
        scheduleSave()
    }

    /** Buang item paling lama tidak dipakai bila peta terlalu besar. */
    private fun prune(map: java.util.concurrent.ConcurrentHashMap<String, Stat>) {
        val sorted = map.entries.sortedBy { it.value.last }
        var excess = map.size - MAX_ITEMS
        for (e in sorted) {
            if (excess <= 0) break
            map.remove(e.key)
            excess--
        }
    }

    fun recordEmoji(emoji: String, pkg: String?) = record(emojiStats, emoji, pkg)

    fun recordSticker(stickerId: String, pkg: String?) = record(stickerStats, stickerId, pkg)

    /**
     * Emoji terakhir dipakai, diutamakan dari catatan aplikasi yang
     * sedang dibuka; item yang belum pernah dipakai di aplikasi ini
     * menyusul menurut waktu terakhir globalnya.
     */
    fun recentEmojis(pkg: String?, limit: Int = 24): List<String> =
        recent(emojiStats, pkg, limit)

    /** Stiker terakhir dipakai (id stiker), aturan yang sama seperti emoji. */
    fun recentStickers(pkg: String?, limit: Int = 10): List<String> =
        recent(stickerStats, pkg, limit)

    private fun recent(map: Map<String, Stat>, pkg: String?, limit: Int): List<String> {
        if (map.isEmpty()) return emptyList()
        return map.entries
            .sortedWith(compareByDescending<Map.Entry<String, Stat>> { e ->
                if (pkg != null) e.value.perPkg[pkg]?.last ?: 0L else 0L
            }.thenByDescending { it.value.last })
            .take(limit)
            .map { it.key }
    }

    /** Jumlah pemakaian satu stiker pada satu aplikasi (0 bila belum pernah). */
    fun stickerCountFor(stickerId: String, pkg: String?): Int {
        val st = stickerStats[stickerId] ?: return 0
        return if (pkg != null) st.perPkg[pkg]?.count ?: 0 else st.count
    }

    fun stickerGlobalCount(stickerId: String): Int = stickerStats[stickerId]?.count ?: 0

    /**
     * Urutkan stiker satu paket menurut kebiasaan pada aplikasi yang
     * sedang dibuka: paling sering dipakai di aplikasi ini dulu, lalu
     * paling sering secara global; urutan asli paket dipertahankan
     * untuk yang sama nilainya (sortedWith stabil).
     */
    fun <T> sortStickersForApp(items: List<T>, pkg: String?, idOf: (T) -> String): List<T> =
        items.sortedWith(
            compareByDescending<T> { stickerCountFor(idOf(it), pkg) }
                .thenByDescending { stickerGlobalCount(idOf(it)) }
        )
}
