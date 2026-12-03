package com.pla.voice.smart

object AutoCorrect {

    // Kamus kecil singkatan/typo umum bahasa Indonesia gaul
    private val fixes = mapOf(
        "aq" to "aku",
        "ak" to "aku",
        "gw" to "gue",
        "gua" to "gue",
        "km" to "kamu",
        "kmu" to "kamu",
        "yg" to "yang",
        "yng" to "yang",
        "dg" to "dengan",
        "dgn" to "dengan",
        "dn" to "dan",
        "d" to "di",
        "dlm" to "dalam",
        "dr" to "dari",
        "dri" to "dari",
        "utk" to "untuk",
        "untk" to "untuk",
        "sdh" to "sudah",
        "udh" to "sudah",
        "udah" to "sudah",
        "ud" to "sudah",
        "blm" to "belum",
        "belom" to "belum",
        "bs" to "bisa",
        "bsa" to "bisa",
        "ga" to "enggak",
        "gak" to "enggak",
        "gk" to "enggak",
        "tdk" to "tidak",
        "gpp" to "enggak apa-apa",
        "bgt" to "banget",
        "bngt" to "banget",
        "bnr" to "benar",
        "bener" to "benar",
        "btw" to "ngomong-ngomong",
        "cm" to "cuma",
        "cuman" to "cuma",
        "aja" to "saja",
        "aj" to "saja",
        "sy" to "saya",
        "sya" to "saya",
        "sm" to "sama",
        "sma" to "sama",
        "tp" to "tapi",
        "tapii" to "tapi",
        "krn" to "karena",
        "karna" to "karena",
        "krna" to "karena",
        "jd" to "jadi",
        "jdi" to "jadi",
        "jg" to "juga",
        "jga" to "juga",
        "kl" to "kalau",
        "klo" to "kalau",
        "kalo" to "kalau",
        "lg" to "lagi",
        "lgi" to "lagi",
        "msh" to "masih",
        "masi" to "masih",
        "mw" to "mau",
        "mo" to "mau",
        "pgn" to "pengen",
        "pngn" to "pengen",
        "skrg" to "sekarang",
        "skr" to "sekarang",
        "skg" to "sekarang",
        "bsk" to "besok",
        "kmrn" to "kemarin",
        "dmn" to "di mana",
        "kmn" to "ke mana",
        "gmn" to "gimana",
        "gmna" to "gimana",
        "knp" to "kenapa",
        "knpa" to "kenapa",
        "brp" to "berapa",
        "brpa" to "berapa",
        "ap" to "apa",
        "apaan" to "apaan",
        "siapa" to "siapa",
        "makasih" to "terima kasih",
        "mksh" to "terima kasih",
        "trims" to "terima kasih",
        "tq" to "terima kasih",
        "okelah" to "oke",
        "okee" to "oke",
        "okk" to "oke",
        "iy" to "iya",
        "iyaa" to "iya",
        "y" to "iya",
        "g" to "enggak",
        "engga" to "enggak",
        "ngga" to "enggak",
        "nggak" to "enggak",
        "gada" to "enggak ada",
        "gapapa" to "enggak apa-apa",
        "dimana" to "di mana",
        "kemana" to "ke mana",
        "disini" to "di sini",
        "disitu" to "di situ",
        "kesini" to "ke sini",
        "kesitu" to "ke situ"
    )

    // Kata tunggal yang berdiri sendiri jangan diubah (biar tidak salah tebak)
    private val skipSingle = setOf("d", "g", "y", "ap", "sm", "cm", "lg", "kl", "jd", "tp", "dr", "dn", "bs", "mw", "mo", "sy")

    /**
     * Betulkan kata terakhir sebelum spasi.
     * Mengembalikan kata pengganti, atau null jika tidak perlu diubah.
     */
    fun fixWord(word: String): String? {
        if (word.length < 2) return null
        val lower = word.lowercase()
        // Kata pendek rawan ambigu: hanya betulkan kalau panjang >= 3
        if (lower in skipSingle && word.length < 3) return null
        val fixed = fixes[lower] ?: return null
        if (fixed == lower) return null
        // Pertahankan huruf kapital awal
        return if (word.first().isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed
    }

    /**
     * Kandidat kata sah: nilai map singkatan (kata tunggal) + seluruh
     * kamus WordBank, DIINDEKS PER PANJANG KATA.
     *
     * PERBAIKAN DELAY RONDE 3: indeks ini dibangun di THREAD LATAR,
     * bukan di main thread. Versi sebelumnya membangun ulang HashSet
     * seluruh kamus (sampai ±4.300 entri) pada tekanan spasi pertama
     * setelah dataVersion berubah — dan dataVersion berubah pada SETIAP
     * kata yang selesai dipelajari, jadi hampir setiap spasi membayar
     * pembangunan ulang itu. Sekarang fixTypo selalu membaca indeks
     * terbit terakhir (boleh tertinggal satu versi sesaat; pembangunan
     * ulang berjalan di latar dan diterbitkan secara atomik), dan
     * pemindaian Damerau-Levenshtein hanya menyentuh ember panjang yang
     * relevan (panjang kata ± maxDist), bukan seluruh kamus.
     */
    @Volatile
    private var candidateBuckets: Map<Int, List<String>> = emptyMap()
    @Volatile
    private var cachedVersion: Int = -1
    @Volatile
    private var rebuildScheduled = false
    // RONDE 16: pembangunan ulang indeks kandidat dibatasi paling
    // sering 10 detik sekali. Indeks terbit terakhir tetap dipakai
    // selama jeda itu — kata yang baru dipelajari masuk koreksi
    // paling lambat 10 detik kemudian, bukan dengan membangun ulang
    // indeks (pindai ±4.000 kata) pada hampir setiap spasi seperti
    // sebelumnya. Inilah "lebih cerdas, tidak selalu mengingat".
    @Volatile
    private var lastRebuildAtMs = 0L

    private val rebuildExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "autocorrect-candidates").apply { isDaemon = true }
    }

    private fun ensureCandidates() {
        val v = WordBank.dataVersion
        if (v == cachedVersion || rebuildScheduled) return
        if (candidateBuckets.isNotEmpty() &&
            System.currentTimeMillis() - lastRebuildAtMs < 10_000L) return
        rebuildScheduled = true
        lastRebuildAtMs = System.currentTimeMillis()
        rebuildExecutor.execute {
            try {
                val out = HashSet<String>()
                fixes.values.forEach { value -> if (!value.contains(' ') && !value.contains('-')) out.add(value) }
                out.addAll(WordBank.dictionaryWords())
                candidateBuckets = out.groupBy { it.length }
                cachedVersion = v
            } catch (_: Exception) {
            } finally {
                rebuildScheduled = false
            }
        }
    }

    /** Kandidat yang panjangnya dalam jangkauan koreksi kata sepanjang [length]. */
    private fun candidatesFor(length: Int, maxDist: Int): List<String> {
        ensureCandidates()
        val buckets = candidateBuckets
        if (buckets.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (len in (length - maxDist)..(length + maxDist)) {
            buckets[len]?.let { out.addAll(it) }
        }
        return out
    }

    /**
     * Koreksi TYPO berdasarkan kemiripan ejaan (Damerau-Levenshtein),
     * bukan hanya singkatan. Aturan aman:
     * - kata < 4 huruf tidak dikoreksi di sini (hanya map singkatan persis);
     * - kata yang sudah ada di kamus/kamus pribadi tidak diubah;
     * - kata 4-6 huruf: jarak maksimal 1; kata >= 7 huruf: maksimal 2,
     *   dan hanya bila kandidatnya kata yang dikenal (frekuensi >= 2);
     * - pasangan koreksi yang sudah ditolak pengguna >= 2 kali dilewati;
     * - bila dua kandidat sama kuat, TIDAK diganti (daripada salah tebak).
     */
    fun fixTypo(word: String): String? {
        val lower = word.lowercase()
        if (lower.length < 4) return null
        if (lower.any { !it.isLetter() }) return null
        if (WordBank.contains(lower)) return null
        val maxDist = if (lower.length <= 6) 1 else 2
        var best: String? = null
        var bestDist = Int.MAX_VALUE
        var bestScore = Int.MIN_VALUE
        var tie = false
        // Hanya kandidat dari ember panjang yang relevan yang diperiksa;
        // correctionPenalty/frequency kini bacaan bebas kunci (peta
        // konkuren WordBank), jadi pemindaian ini murni hitungan ringan.
        for (cand in candidatesFor(lower.length, maxDist)) {
            if (cand == lower) continue
            if (WordBank.correctionPenalty(lower, cand) >= 2) continue
            val d = damerauLevenshtein(lower, cand, maxDist)
            if (d > maxDist) continue
            if (d == 2 && WordBank.frequency(cand) < 2) continue
            // Skor: frekuensi pengguna paling utama; huruf pertama yang sama
            // jadi penentu seri (mis. "mkan" -> "makan", bukan "ikan").
            val score = WordBank.frequency(cand) * 10 +
                if (cand.firstOrNull() == lower.first()) 5 else 0
            when {
                d < bestDist || (d == bestDist && score > bestScore) -> {
                    best = cand; bestDist = d; bestScore = score; tie = false
                }
                d == bestDist && score == bestScore && cand != best -> tie = true
            }
        }
        val winner = best ?: return null
        if (tie) return null
        return if (word.first().isUpperCase()) winner.replaceFirstChar { it.uppercase() } else winner
    }

    /** Damerau-Levenshtein (optimal string alignment) dengan batas jarak. */
    private fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > maxDist) return maxDist + 1
        val prev2 = IntArray(lb + 1)
        var prev = IntArray(lb + 1) { it }
        var cur = IntArray(lb + 1)
        for (i in 1..la) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..lb) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = minOf(v, prev2[j - 2] + 1)
                }
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return maxDist + 1
            prev.copyInto(prev2)
            // cur menjadi prev untuk baris berikutnya; tukar buffer
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[lb]
    }
}