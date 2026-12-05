package com.pla.voice.smart

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * RONDE 19b — Memori Kontak (permintaan Lutfi): keyboard mengingat
 * EMAIL dan NOMOR TELEPON yang pernah ditulis pengguna secara
 * lengkap, lalu menawarkannya kembali di panel Saran:
 *
 * - Banyak email tercatat -> buka panel Saran, geser daftarnya,
 *   ketuk email yang mau dipakai.
 * - Nomor: pengguna cukup menulis TIGA angka pertama, nomor
 *   lengkapnya muncul di panel Saran, tinggal diketuk.
 *
 * Yang diingat hanya token yang bentuknya sah sebagai email /
 * nomor telepon, ditangkap saat kata selesai (spasi / Enter).
 * Tidak pernah belajar dari kolom kata sandi (penelepon di IME
 * sudah menyaringnya). Semua tersimpan di berkas pribadi aplikasi
 * (contacts_memory.json), tidak ke mana-mana.
 */
object ContactMemory {

    private data class Entry(var count: Int, var lastUsed: Long)

    private val emails = java.util.concurrent.ConcurrentHashMap<String, Entry>()
    private val phones = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    @Volatile private var loaded = false
    @Volatile private var loading = false
    private lateinit var file: File
    private val saveExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "ContactMemorySave").apply { isDaemon = true }
    }
    private var pendingSave: ScheduledFuture<*>? = null

    private const val MAX_ENTRIES = 60

    private val emailRegex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun init(context: Context) {
        if (loaded || loading) return
        loading = true
        file = File(context.applicationContext.filesDir, "contacts_memory.json")
        saveExecutor.execute {
            try {
                if (file.exists()) {
                    val root = JSONObject(file.readText())
                    readInto(root.optJSONObject("emails"), emails)
                    readInto(root.optJSONObject("phones"), phones)
                }
            } catch (_: Exception) {}
            loaded = true
            loading = false
        }
    }

    private fun readInto(obj: JSONObject?, into: MutableMap<String, Entry>) {
        obj ?: return
        obj.keys().forEach { k ->
            val o = obj.optJSONObject(k) ?: return@forEach
            into[k] = Entry(o.optInt("c", 1), o.optLong("t", 0L))
        }
    }

    @Synchronized
    fun learnEmail(raw: String) {
        if (!loaded) return
        val v = raw.trim()
        if (!emailRegex.matches(v)) return
        bump(emails, v)
        trim(emails)
        save()
    }

    /** [raw] boleh mengandung spasi / tanda hubung / awalan +62. */
    @Synchronized
    fun learnPhone(raw: String) {
        if (!loaded) return
        val v = raw.trim().replace(Regex("[ \\-]+"), " ")
        val digits = v.filter { it.isDigit() }
        if (digits.length !in 9..15) return
        bump(phones, v)
        trim(phones)
        save()
    }

    /** Pilihan di panel Saran dipakai pengguna: perkuat ingatannya. */
    @Synchronized
    fun notePicked(value: String) {
        if (!loaded) return
        when {
            emails.containsKey(value) -> { bump(emails, value); save() }
            phones.containsKey(value) -> { bump(phones, value); save() }
        }
    }

    private fun bump(map: MutableMap<String, Entry>, key: String) {
        val e = map.getOrPut(key) { Entry(0, 0L) }
        e.count += 1
        e.lastUsed = System.currentTimeMillis()
    }

    private fun trim(map: MutableMap<String, Entry>) {
        if (map.size <= MAX_ENTRIES) return
        val keep = map.entries
            .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.count }.thenByDescending { it.value.lastUsed })
            .take(MAX_ENTRIES).map { it.key }.toSet()
        map.keys.retainAll(keep)
    }

    /** Email yang cocok dengan awalan yang sedang ditulis ("" = semua). */
    fun suggestEmails(prefix: String): List<String> {
        if (!loaded) return emptyList()
        val p = prefix.lowercase()
        return emails.entries
            .filter { p.isEmpty() || it.key.lowercase().startsWith(p) }
            .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.count }.thenByDescending { it.value.lastUsed })
            .map { it.key }
            .take(10)
    }

    /**
     * Nomor yang angka-angkanya diawali [prefix] (cukup 3 angka).
     * Awalan dinormalkan: 0.., +62.., dan 62.. dianggap sama.
     */
    fun suggestPhones(prefix: String): List<String> {
        if (!loaded) return emptyList()
        val p = normalizeDigits(prefix)
        if (p.length < 3) return emptyList()
        return phones.entries
            .filter { normalizeDigits(it.key).startsWith(p) }
            .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.count }.thenByDescending { it.value.lastUsed })
            .map { it.key }
            .take(10)
    }

    /** Semua nomor tercatat (untuk kolom telepon tanpa awalan). */
    fun allPhones(): List<String> {
        if (!loaded) return emptyList()
        return phones.entries
            .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.count }.thenByDescending { it.value.lastUsed })
            .map { it.key }
            .take(10)
    }

    private fun normalizeDigits(s: String): String {
        var d = s.filter { it.isDigit() }
        if (d.startsWith("62")) d = d.substring(2)
        if (d.startsWith("0")) d = d.substring(1)
        return d
    }

    private fun save() {
        try {
            pendingSave?.cancel(false)
            pendingSave = saveExecutor.schedule({
                try {
                    fun toJson(map: Map<String, Entry>): JSONObject {
                        val o = JSONObject()
                        map.forEach { (k, v) -> o.put(k, JSONObject().put("c", v.count).put("t", v.lastUsed)) }
                        return o
                    }
                    val root = JSONObject().put("emails", toJson(HashMap(emails))).put("phones", toJson(HashMap(phones)))
                    file.writeText(root.toString())
                } catch (_: Exception) {}
            }, 3000, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {}
    }
}
