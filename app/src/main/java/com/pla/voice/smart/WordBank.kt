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
        @Volatile var count: Int = 0,
        @Volatile var picked: Int = 0,
        @Volatile var accepted: Int = 0,
        @Volatile var rejected: Int = 0,
        @Volatile var lastUsed: Long = 0L,
        @Volatile var personal: Boolean = false
    )

    // PERBAIKAN DELAY RONDE 3: peta KONKUREN. Bacaan di jalur panas
    // (contains/frequency/correctionPenalty pada setiap tekanan spasi di
    // main thread) tidak lagi mengambil kunci @Synchronized yang sama
    // dengan penulis latar, jadi tidak pernah menunggu I/O atau
    // pembangunan JSON. Penulisan majemuk tetap @Synchronized.
    private var stats = java.util.concurrent.ConcurrentHashMap<String, WordStats>()
    private val pairRejections = java.util.concurrent.ConcurrentHashMap<String, Int>()
    // RONDE 19b: pasangan singkatan -> bentuk lengkap yang DIAJARKAN
    // PENGGUNA SENDIRI (lihat learnFix). Kunci huruf kecil; nilai
    // disimpan seperti yang ditulis pengguna (kapital dipertahankan).
    private val learnedFixes = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var loaded = false
    @Volatile private var loading = false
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
    // RONDE 3: snapshot-nya pun tidak lagi dibangun sebagai JSON di
    // dalam kunci (dulu membangun JSONObject sampai 4.000 kata sambil
    // memegang kunci, dan main thread yang membaca kamus ikut menunggu).
    // Sekarang yang diambil di dalam kunci hanya SALINAN dangkal kedua
    // peta (cepat); pembangunan JSON dan penulisan ke disk seluruhnya
    // terjadi di thread latar terjadwal (debounce 800 ms, banyak kata
    // menyatu jadi satu penulisan).
    private val saveExecutor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wordbank-save").apply { isDaemon = true }
    }
    private var pendingSave: java.util.concurrent.ScheduledFuture<*>? = null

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

    // RONDE 16 (kecepatan): init TIDAK lagi membaca + mem-parse
    // wordbank.json (sampai 4.000 kata) secara SINKRON di thread utama.
    // Dulu VoiceImeService.onCreate memanggil init ini di main thread,
    // jadi SETIAP kemunculan pertama keyboard membayar baca-disk +
    // parse JSON penuh sebelum satu tombol pun tampil — salah satu
    // penyebab terbukti keyboard lama muncul. Sekarang berkas dimuat
    // di executor latar; selama muatan belum selesai, saran/koreksi
    // cukup memakai keadaan kosong (contains/suggest sudah aman pada
    // peta kosong) dan kata yang dipelajari masuk antrean batch di
    // bawah, diterapkan begitu muatan selesai — tidak ada yang hilang,
    // tidak ada yang menunggu disk.
    fun init(context: Context) {
        if (loaded || loading) return
        loading = true
        file = java.io.File(context.applicationContext.filesDir, "wordbank.json")
        saveExecutor.execute {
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
                        val fixes = root.optJSONObject("learnedFix")
                        fixes?.keys()?.forEach { k -> learnedFixes[k] = fixes.optString(k) }
                    } else {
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
            loading = false
            dataVersion++
            flushPendingLearn()
        }
    }

    // --- RONDE 16: pembelajaran BATCH (permintaan Lutfi: "buat lebih
    // cerdas, jangan selalu mengingat terus") ---
    // Dulu SETIAP kata selesai langsung: bump di bawah kunci + dataVersion++
    // (memicu pembangunan ulang indeks kandidat AutoCorrect) + salinan
    // HashMap seluruh kamus untuk save(). Mengetik cepat = pekerjaan
    // mengingat terus-menerus menyaingi CPU jalur ketik.
    // Sekarang kata selesai hanya DICATAT RINGAN ke peta antrean
    // konkuren (tanpa kunci, tanpa I/O, tanpa salinan); antrean
    // diterapkan sekaligus tiap jeda mengetik (4 detik) atau tiap 32
    // kata, dataVersion naik SEKALI per batch, dan save cukup SATU kali
    // per batch. Hasil belajarnya sama, bebannya menyatu.
    private val pendingLearn = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @Volatile private var flushScheduled = false

    private fun queueLearn(word: String, weight: Int) {
        pendingLearn.merge(word, weight) { a, b -> a + b }
        if (pendingLearn.size >= 32) {
            saveExecutor.execute { flushPendingLearn() }
        } else if (!flushScheduled) {
            flushScheduled = true
            try {
                saveExecutor.schedule({
                    flushScheduled = false
                    flushPendingLearn()
                }, 4, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: Exception) { flushScheduled = false }
        }
    }

    @Synchronized
    private fun flushPendingLearn() {
        if (!loaded || pendingLearn.isEmpty()) return
        val batch = HashMap(pendingLearn)
        pendingLearn.clear()
        for ((w, weight) in batch) bump(w, weight)
        dataVersion++
        trimIfNeeded()
        save()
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
    fun learn(text: String) {
        // RONDE 16: masuk antrean batch — berlaku juga sebelum muatan
        // awal selesai (diterapkan flush saat loaded, lihat init).
        Regex("[A-Za-z]{2,}").findAll(text.lowercase()).forEach { m ->
            queueLearn(m.value, 1)
        }
    }

    /** Sinyal 1: kata selesai diketik dan dibiarkan apa adanya. */
    fun learnWord(word: String, weight: Int = 1) {
        val w = word.lowercase()
        if (w.length < 2 || w.any { it.isDigit() }) return
        queueLearn(w, weight)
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
        // Bila yang ditolak adalah AJARAN pengguna sendiri, lupakan
        // ajarannya — jangan paksa lagi selamanya.
        if (learnedFixes[t]?.lowercase() == f) learnedFixes.remove(t)
        val te = entry(t)
        te.personal = true
        te.count += 2
        te.lastUsed = System.currentTimeMillis()
        stats[f]?.let { it.rejected += 1 }
        dataVersion++
        trimIfNeeded()
        save()
    }

    /** Koreksi pribadi yang diajarkan pengguna untuk [word], bila ada. */
    fun learnedFix(word: String): String? = learnedFixes[word.lowercase()]

    /**
     * Ajari keyboard satu pasangan singkatan -> bentuk lengkap DARI
     * PENGGUNA SENDIRI (ronde 19b — permintaan Lutfi: "memorinya
     * harus cerdas": pengguna menulis lengkap, lain kali bentuk
     * singkatnya langsung dibetulkan saat spasi ditekan). IME
     * memanggil ini saat pengguna menghapus satu kata utuh lalu
     * menulis kata lain sebagai gantinya.
     *
     * Katup pengaman supaya sekadar ganti pikiran tidak ikut
     * diajarkan: pasangan hanya disimpan bila kata singkatnya adalah
     * SUBSEKUENS huruf kata lengkapnya — pola singkatan sungguhan
     * (a-s-a di dalam Assalamualaikum, a-l-h di dalam Alhamdulillah,
     * y-g di dalam yang). Menghapus "makan" lalu menulis "minum"
     * TIDAK mengajarkan apa pun.
     */
    @Synchronized
    fun learnFix(from: String, to: String) {
        if (!loaded) return
        val f = from.lowercase()
        val t = to.lowercase()
        if (f.length < 2 || t.length <= f.length) return
        if (f.any { it.isDigit() } || t.any { it.isDigit() }) return
        if (f.contains(' ') || t.contains(' ')) return
        if (!isSubsequence(f, t)) return
        // Pasangan terbalik sudah ada = pengguna membatalkan ajaran
        // lamanya: hapus yang lama, jangan simpan yang baru.
        if (learnedFixes[t]?.lowercase() == f) {
            learnedFixes.remove(t)
            dataVersion++
            save()
            return
        }
        if (learnedFixes[f]?.lowercase() == t) return
        if (learnedFixes.size >= 500) learnedFixes.clear()
        learnedFixes[f] = to
        dataVersion++
        save()
    }

    private fun isSubsequence(short: String, long: String): Boolean {
        var i = 0
        for (c in long) {
            if (i < short.length && short[i] == c) i++
        }
        return i == short.length
    }

    /** Berapa kali pasangan typo->koreksi ini ditolak pengguna. */
    fun correctionPenalty(typo: String, fixed: String): Int =
        pairRejections["${typo.lowercase()}|${fixed.lowercase()}"] ?: 0

    fun contains(word: String): Boolean = stats.containsKey(word.lowercase())

    fun isPersonal(word: String): Boolean = stats[word.lowercase()]?.personal == true

    /** Skor kekuatan kata untuk memeringkat kandidat koreksi. */
    fun frequency(word: String): Int =
        stats[word.lowercase()]?.let { it.count + it.picked * 2 + it.accepted } ?: 0

    fun dictionaryWords(): Set<String> = HashSet(stats.keys)

    /** Katup pengaman: hapus semua kata hasil belajar, kembali ke kata dasar. */
    @Synchronized
    fun resetLearned() {
        if (!loaded) return
        stats = java.util.concurrent.ConcurrentHashMap()
        for (w in baseWords) stats[w.lowercase()] = WordStats(count = 1)
        pairRejections.clear()
        learnedFixes.clear()
        pendingLearn.clear()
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
        stats = java.util.concurrent.ConcurrentHashMap(stats.filterKeys { it in baseSet || it in keepPersonal })
    }

    /**
     * RONDE 16: Jadwalkan penyimpanan. Versi lama menyalin SELURUH
     * kedua peta (sampai 4.000 entri) pada SETIAP kata selesai, di
     * thread pemanggil dan di bawah kunci belajar — itulah "selalu
     * mengingat" yang membebani. Sekarang pemanggil hanya menjadwalkan
     * (membatalkan jadwal sebelumnya); salinan, pembangunan JSON, dan
     * penulisan disk seluruhnya terjadi di thread latar saat jadwal
     * jatuh tempo (debounce diperpanjang 800 ms -> 5 detik, dan flush
     * batch belajar sudah menyatukan banyak kata jadi satu save).
     */
    private fun save(delayMs: Long = 5000) {
        try {
            pendingSave?.cancel(false)
            pendingSave = saveExecutor.schedule({
                try {
                    val statsCopy = HashMap(stats)
                    val pairsCopy = HashMap(pairRejections)
                    val fixesCopy = HashMap(learnedFixes)
                    val words = JSONObject()
                    statsCopy.forEach { (k, v) ->
                        words.put(k, JSONObject()
                            .put("c", v.count).put("p", v.picked).put("a", v.accepted)
                            .put("r", v.rejected).put("t", v.lastUsed).put("u", v.personal))
                    }
                    val pairs = JSONObject()
                    pairsCopy.forEach { (k, v) -> pairs.put(k, v) }
                    val fixesJson = JSONObject()
                    fixesCopy.forEach { (k, v) -> fixesJson.put(k, v) }
                    val root = JSONObject().put("words", words).put("pairReject", pairs).put("learnedFix", fixesJson)
                    file.writeText(root.toString())
                } catch (_: Exception) {}
            }, delayMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Exception) {}
    }

    /**
     * Saran berdasarkan awalan yang sedang diketik, diurutkan dari
     * kebiasaan. Pemindaian dibatasi: hanya [limit] entri terbaik yang
     * dipertahankan dalam tumpukan terbatas (tidak lagi mengurutkan
     * seluruh entri yang cocok), dan tanpa kunci (peta konkuren).
     */
    fun suggest(prefix: String, limit: Int = 15): List<String> {
        if (!loaded || prefix.length < 1) return emptyList()
        val p = prefix.lowercase()
        val lim = limit.coerceAtLeast(1)
        val betterFirst = compareByDescending<Map.Entry<String, WordStats>> { scoreOf(it.value) }
            .thenBy { it.key.length }
            .thenBy { it.key }
        val heap = java.util.PriorityQueue<Map.Entry<String, WordStats>>(lim, betterFirst.reversed())
        for (e in stats.entries) {
            if (!e.key.startsWith(p) || e.key == p) continue
            if (heap.size < lim) {
                heap.offer(e)
            } else {
                val worst = heap.peek()
                if (worst != null && betterFirst.compare(e, worst) < 0) {
                    heap.poll()
                    heap.offer(e)
                }
            }
        }
        return heap.sortedWith(betterFirst).map { it.key }
    }

    /** Kata-kata terakhir dari hasil suara, untuk ditawarkan sebagai saran. */
    fun fromVoice(text: String, limit: Int = 8): List<String> =
        Regex("[A-Za-z]{3,}").findAll(text.lowercase()).map { it.value }.distinct().take(limit).toList()
}
