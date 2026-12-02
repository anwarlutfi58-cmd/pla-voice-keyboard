package com.pla.voice.smart

import android.content.Context
import org.json.JSONObject

/**
 * Kamus kata + memori cerdas keyboard.
 *
 * Selain frekuensi, setiap kata kini menyimpan sinyal belajar:
 * berapa kali dipilih dari saran, berapa kali hasil koreksinya diterima
 * atau ditolak, dan kapan terakhir dipakai. Data tersimpan lokal di
 * wordbank.json (penyimpanan privat aplikasi), tidak dikirim ke mana-mana,
 * dan berkembang sendiri dari cara pengguna mengetik — pengguna tidak
 * perlu mengedit kamus secara manual.
 */
object WordBank {

    private const val MAX_WORDS = 4000

    class WordStats(
        var count: Int = 0,
        var picked: Int = 0,
        var accepted: Int = 0,
        var rejected: Int = 0,
        var lastUsed: Long = 0L,
        var personal: Boolean = false
    )

    private var stats = HashMap<String, WordStats>()
    private val pairRejections = HashMap<String, Int>()
    private var loaded = false
    private lateinit var file: java.io.File

    /**
     * Versi data: naik setiap kali isi kamus berubah. Dipakai AutoCorrect
     * untuk menyimpan cache kandidat koreksi (dulu daftar kandidat dibangun
     * ulang dari nol pada SETIAP tekanan spasi di main thread).
     */
    @Volatile
    var dataVersion: Int = 0
        private set

    // PERBAIKAN DELAY: penulisan wordbank.json tidak lagi dilakukan
    // seketika di dalam kunci @Synchronized pada setiap kata selesai.
    // Dulu main thread (jalur spasi -> AutoCorrect.fixTypo -> contains/
    // frequency/dictionaryWords) ikut menunggu I/O disk yang memegang
    // kunci yang sama, sehingga mengetik terasa lambat. Sekarang snapshot
    // JSON dibangun di memori, lalu ditulis oleh thread latar terjadwal
    // (debounce 800 ms, banyak kata menyatu jadi satu penulisan).
    private val saveExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wordbank-save").apply { isDaemon = true }
    }
    private var pendingSave: java.util.concurrent.ScheduledFuture<*>? = null
    @Volatile
    private var pendingSnapshot: String? = null

    // Kata dasar bahasa Indonesia supaya saran langsung berguna sejak awal
    private val baseWords = listOf(
        "aku","kamu","dia","saya","kita","kami","mereka","yang","dan","di","ke","dari",
        "untuk","dengan","tidak","bisa","sudah","belum","mau","akan","lagi","juga",
        "ada","apa","siapa","kapan","kenapa","bagaimana","berapa","kalau","tapi",
        "karena","jadi","atau","ini","itu","sana","sini","situ","sekarang","besok",
        "kemarin","nanti","tadi","pagi","siang","sore","malam","hari","bulan","tahun",
        "makan","minum","tidur","bangun","mandi","kerja","belajar","main","baca",
        "tulis","dengar","lihat","bilang","tanya","jawab","pikir","rasa","cinta",
        "sayang","suka","senang","sedih","marah","takut","berani","baik","buruk",
        "besar","kecil","panjang","pendek","tinggi","rendah","baru","lama","cepat",
        "lambat","mudah","susah","murah","mahal","banyak","sedikit","semua","satu",
        "dua","tiga","empat","lima","enam","tujuh","delapan","sembilan","sepuluh",
        "rumah","sekolah","kantor","pasar","jalan","mobil","motor","uang","barang",
        "nama","orang","teman","keluarga","ayah","ibu","anak","kakak","adik",
        "terima","kasih","maaf","tolong","silakan","permisi","halo","hai","iya",
        "oke","benar","salah","betul","pasti","mungkin","biasanya","selalu","sering",
        "jarang","pernah","sedang","masih","hanya","saja","dong","sih","deh","nih",
        "banget","sekali","sangat","lebih","paling","kurang","cukup","hampir",
        "makanan","minuman","nasi","ayam","ikan","sayur","buah","kopi","teh","air",
        "telepon","pesan","kabar","cerita","foto","video","lagu","film","buku",
        "Indonesia","Jakarta","Bandung","Surabaya","Medan","Semarang","Makassar",
        "minggu","senin","selasa","rabu","kamis","jumat","sabtu","januari","februari",
        "maret","april","mei","juni","juli","agustus","september","oktober","november","desember"
    )
    private val baseSet = baseWords.map { it.lowercase() }.toSet()

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        file = java.io.File(context.applicationContext.filesDir, "wordbank.json")
        try {
            if (file.exists()) {
                val root = JSONObject(file.readText())
                val words = root.optJSONObject("words")
                if (words != null) {
                    words.keys().forEach { k ->
                        val o = words.optJSONObject(k)
                        if (o != null) {
                            stats[k] = WordStats(
                                o.optInt("c", 0), o.optInt("p", 0), o.optInt("a", 0),
                                o.optInt("r", 0), o.optLong("t", 0L), o.optBoolean("u", false)
                            )
                        }
                    }
                    val pairs = root.optJSONObject("pairReject")
                    pairs?.keys()?.forEach { k -> pairRejections[k] = pairs.optInt(k) }
                } else {
                    // Format lama: objek datar kata -> frekuensi
                    root.keys().forEach { k ->
                        val lk = k.lowercase()
                        stats[lk] = WordStats(count = root.optInt(k, 1), personal = lk !in baseSet)
                    }
                }
            }
        } catch (_: Exception) {}
        for (w in baseWords) {
            val lw = w.lowercase()
            if (!stats.containsKey(lw)) stats[lw] = WordStats(count = 1)
        }
        loaded = true
    }

    private fun scoreOf(s: WordStats): Int =
        s.count + s.picked * 3 + s.accepted * 2 - s.rejected * 2

    private fun entry(word: String): WordStats {
        val w = word.lowercase()
        return stats.getOrPut(w) {
            WordStats(personal = w !in baseSet)
        }
    }

    /** Catat teks bebas (hasil suara / saran lama) sebagai bahan belajar. */
    @Synchronized
    fun learn(text: String) {
        if (!loaded) return
        Regex("[A-Za-z]{2,}").findAll(text.lowercase()).forEach { m ->
            bump(m.value, 1)
        }
        trimIfNeeded()
        save()
    }

    /** Sinyal 1: kata selesai diketik dan dibiarkan apa adanya. */
    @Synchronized
    fun learnWord(word: String, weight: Int = 1) {
        if (!loaded) return
        val w = word.lowercase()
        if (w.length < 2 || w.any { it.isDigit() }) return
        bump(w, weight)
        trimIfNeeded()
        save()
    }

    private fun bump(w: String, weight: Int) {
        val e = entry(w)
        e.count += weight
        e.lastUsed = System.currentTimeMillis()
        if (w !in baseSet) e.personal = true
        dataVersion++
    }

    /** Sinyal 2: kata dipilih dari panel/strip saran — penguatan lebih besar. */
    @Synchronized
    fun noteSuggestionPicked(word: String) {
        if (!loaded) return
        val w = word.lowercase()
        if (w.length < 2) return
        val e = entry(w)
        e.picked += 1
        e.count += 2
        e.lastUsed = System.currentTimeMillis()
        if (w !in baseSet) e.personal = true
        dataVersion++
        trimIfNeeded()
        save()
    }

    /** Sinyal 3: hasil autocorrect tetap dipakai sampai kata berikutnya selesai. */
    @Synchronized
    fun noteCorrectionAccepted(typo: String, fixed: String) {
        if (!loaded) return
        if (fixed.contains(' ')) return // koreksi frasa (map singkatan) bukan kata kamus
        val e = entry(fixed.lowercase())
        e.accepted += 1
        e.count += 1
        e.lastUsed = System.currentTimeMillis()
        dataVersion++
        save()
    }

    /**
     * Sinyal 4: hasil autocorrect segera dihapus dan pengguna mengetik ulang
     * versi awalnya. Versi pengguna diperkuat sebagai kata pribadi dan
     * pasangan koreksi itu diberi penalti agar tidak dipaksakan lagi.
     */
    @Synchronized
    fun noteCorrectionRejected(typo: String, fixed: String) {
        if (!loaded) return
        if (fixed.contains(' ')) return // koreksi frasa (map singkatan) bukan kata kamus
        val t = typo.lowercase()
        val f = fixed.lowercase()
        val key = "$t|$f"
        pairRejections[key] = (pairRejections[key] ?: 0) + 1
        val te = entry(t)
        te.personal = true
        te.count += 2
        te.lastUsed = System.currentTimeMillis()
        stats[f]?.let { it.rejected += 1 }
        dataVersion++
        trimIfNeeded()
        save()
    }

    /** Berapa kali pasangan typo->koreksi ini ditolak pengguna. */
    @Synchronized
    fun correctionPenalty(typo: String, fixed: String): Int =
        pairRejections["${typo.lowercase()}|${fixed.lowercase()}"] ?: 0

    @Synchronized
    fun contains(word: String): Boolean = stats.containsKey(word.lowercase())

    @Synchronized
    fun isPersonal(word: String): Boolean = stats[word.lowercase()]?.personal == true

    /** Skor kekuatan kata untuk memeringkat kandidat koreksi. */
    @Synchronized
    fun frequency(word: String): Int =
        stats[word.lowercase()]?.let { it.count + it.picked * 2 + it.accepted } ?: 0

    @Synchronized
    fun dictionaryWords(): Set<String> = HashSet(stats.keys)

    /** Katup pengaman: hapus semua kata hasil belajar, kembali ke kata dasar. */
    @Synchronized
    fun resetLearned() {
        if (!loaded) return
        stats = HashMap()
        for (w in baseWords) stats[w.lowercase()] = WordStats(count = 1)
        pairRejections.clear()
        dataVersion++
        save(delayMs = 0)
    }

    private fun trimIfNeeded() {
        if (stats.size <= MAX_WORDS) return
        val personal = stats.entries.filter { it.key !in baseSet }
            .sortedWith(
                compareByDescending<Map.Entry<String, WordStats>> { scoreOf(it.value) }
                    .thenByDescending { it.value.lastUsed }
            )
        val keepPersonal = personal.take((MAX_WORDS - baseSet.size).coerceAtLeast(0)).map { it.key }.toSet()
        stats = HashMap(stats.filterKeys { it in baseSet || it in keepPersonal })
    }

    /**
     * Jadwalkan penyimpanan. Snapshot JSON dibangun di sini (di dalam
     * kunci pemanggil, murni CPU di memori), tetapi penulisan ke disk
     * dilakukan thread latar setelah jeda [delayMs] dan di luar kunci —
     * perubahan yang beruntun menyatu menjadi satu penulisan.
     */
    private fun save(delayMs: Long = 800) {
        try {
            val words = JSONObject()
            stats.forEach { (k, v) ->
                words.put(k, JSONObject()
                    .put("c", v.count).put("p", v.picked).put("a", v.accepted)
                    .put("r", v.rejected).put("t", v.lastUsed).put("u", v.personal))
            }
            val pairs = JSONObject()
            pairRejections.forEach { (k, v) -> pairs.put(k, v) }
            val root = JSONObject().put("words", words).put("pairReject", pairs)
            pendingSnapshot = root.toString()
            pendingSave?.cancel(false)
            pendingSave = saveExecutor.schedule({
                val text = pendingSnapshot
                if (text != null) {
                    try { file.writeText(text) } catch (_: Exception) {}
                }
            }, delayMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Exception) {}
    }

    /** Saran berdasarkan awalan yang sedang diketik, diurutkan dari kebiasaan. */
    @Synchronized
    fun suggest(prefix: String, limit: Int = 15): List<String> {
        if (!loaded || prefix.length < 1) return emptyList()
        val p = prefix.lowercase()
        return stats.entries
            .filter { it.key.startsWith(p) && it.key != p }
            .sortedWith(compareByDescending<Map.Entry<String, WordStats>> { scoreOf(it.value) }.thenBy { it.key.length })
            .take(limit)
            .map { it.key }
    }

    /** Kata-kata terakhir dari hasil suara, untuk ditawarkan sebagai saran. */
    fun fromVoice(text: String, limit: Int = 8): List<String> =
        Regex("[A-Za-z]{3,}").findAll(text.lowercase()).map { it.value }.distinct().take(limit).toList()
}
