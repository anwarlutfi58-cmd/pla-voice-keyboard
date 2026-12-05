package com.pla.voice.smart

/**
 * TANDA BACA OTOMATIS (ronde 18, permintaan Lutfi): keyboard memberi
 * tanda , . ? ! secara otomatis, dengan PERBEDAAN yang benar antara
 * kalimat tanya dan kalimat penjelasan:
 * - kalimat tanya (ada kata tanya: apa, siapa, kapan, di mana,
 *   kenapa, bagaimana, berapa, atau kata berakhiran -kah, atau
 *   berakhir "kan") ditutup tanda tanya "?";
 * - kalimat seru (diawali seruan: wah, aduh, astaga, hei, alamak,
 *   awas) ditutup tanda seru "!";
 * - kalimat penjelasan biasa ditutup titik ".";
 * - koma disisipkan sebelum kata sambung tengah kalimat (tetapi,
 *   namun, karena, sehingga, melainkan, sedangkan, padahal) dan
 *   sesudah kata pembuka (jadi, kemudian, setelah itu, nah) — hanya
 *   bila belum ada koma di sana.
 *
 * Mesin ini MURNI mengolah teks (tanpa Android), dipakai IME dalam
 * dua mode pilihan pengguna: Per Kalimat (saat berhenti mengetik)
 * dan Per Paragraf (saat enter ditekan, seluruh paragraf dirapikan).
 * Ia TIDAK pernah mengubah kata-kata pengguna — hanya menyisipkan
 * tanda baca. Kalimat yang sudah bertanda akhir dibiarkan.
 */
object AutoPunctuator {

    private val questionWords = setOf(
        "apa", "apakah", "siapa", "siapakah", "kapan", "kapankah",
        "mana", "kenapa", "mengapa", "bagaimana", "bagaimanakah",
        "berapa", "berapakah", "bolehkah", "bisakah", "maukah",
        "adakah", "sudahkah", "belumkah", "bukankah", "akankah"
    )

    private val questionAnywhere = setOf(
        "apa", "siapa", "kapan", "mana", "kenapa", "mengapa",
        "bagaimana", "berapa"
    )

    private val interjections = setOf("wah", "aduh", "astaga", "hei", "alamak", "awas", "aduhai")

    private val commaBefore = listOf(
        " tetapi ", " namun ", " karena ", " sehingga ",
        " melainkan ", " sedangkan ", " padahal "
    )

    private val openers = listOf("setelah itu", "kemudian", "jadi", "nah")

    /**
     * Kata-kata yang cenderung MEMULAI kalimat baru (untuk memecah
     * paragraf). SENGAJA tidak memuat kata sambung bawahan (dan,
     * karena, kalau, jika) dan kata waktu (pagi, hari, besok) —
     * kata-kata itu terlalu sering muncul di TENGAH kalimat
     * ("tadi pagi", "makan dan minum") sehingga memecah di sana
     * akan memotong kalimat yang sebenarnya utuh.
     */
    private val sentenceStarters = questionWords + setOf(
        "saya", "aku", "kamu", "dia", "kami", "kita", "mereka",
        "lalu", "kemudian", "setelah", "jadi", "nah", "terus"
    )

    /** Kata yang TIDAK boleh mengakhiri kalimat (pemecahan tidak sah sesudahnya). */
    private val noEndWords = setOf(
        "yang", "di", "ke", "dari", "untuk", "dengan", "dan", "atau",
        "karena", "tetapi", "namun", "kalau", "jika", "agar", "supaya",
        "adalah", "itu", "ini", "sangat", "lebih", "paling", "tidak",
        "bukan", "belum", "sudah", "akan", "sedang", "para", "seorang"
    )

    private fun wordsOf(text: String): List<String> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun clean(word: String): String =
        word.trim().trim('.', ',', '?', '!', ';', ':', '"', '\'', '(', ')').lowercase()

    /** Apakah kalimat ini pertanyaan? */
    fun isQuestion(sentence: String): Boolean {
        val words = wordsOf(sentence).map { clean(it) }
        if (words.isEmpty()) return false
        if (words.first() in questionWords) return true
        if (words.any { it.endsWith("kah") && it.length > 3 }) return true
        // "... kan" di akhir hampir selalu minta persetujuan = tanya.
        if (words.last() == "kan") return true
        if (words.last() in questionAnywhere) return true
        // Kata tanya di awal-awal kalimat (maks. posisi ke-3), mis.
        // "kamu kenapa diam saja" / "besok kapan berangkat".
        val head = words.take(3)
        if (head.any { it in questionAnywhere }) return true
        // RONDE 19 (koreksi Lutfi — contohnya sendiri: "kamu sudah
        // makan apa belum" kemarin tertutup titik, seharusnya tanda
        // tanya): "apa" dan "kok" di POSISI MANA PUN hampir selalu
        // penanda tanya dalam percakapan ("sudah makan apa belum",
        // "kamu kok diam saja").
        if (words.any { it == "apa" || it == "kok" }) return true
        // Tag tanya di akhir: "... bukan" dan pilihan "... atau belum /
        // atau tidak / atau enggak".
        if (words.last() == "bukan") return true
        if (words.size >= 2 && words[words.size - 2] == "atau" &&
            words.last() in setOf("belum", "tidak", "enggak", "iya")) return true
        return false
    }

    /** Apakah kalimat ini seruan? */
    fun isExclamation(sentence: String): Boolean {
        val words = wordsOf(sentence)
        if (words.isEmpty()) return false
        val firstTwo = words.take(2).joinToString(" ") { clean(it) }
        if (clean(words.first()) in interjections) return true
        if (firstTwo == "ya ampun" || firstTwo == "ya allah") return true
        return false
    }

    /** Sisipkan koma-koma yang wajar di dalam SATU kalimat (tanpa tanda akhir). */
    fun addCommas(sentence: String): String {
        var out = sentence
        for (conj in commaBefore) {
            out = out.replace(conj, ",$conj")
        }
        // Koma yang sudah ada sebelumnya tidak digandakan.
        while (out.contains(",,")) out = out.replace(",,", ",")
        out = out.replace(" , ", ", ")
        // Koma sesudah kata pembuka (kalimat cukup panjang).
        val words = wordsOf(out)
        if (words.size >= 4) {
            val lower = out.trim().lowercase()
            for (opener in openers) {
                if (lower.startsWith("$opener ") && !lower.startsWith("$opener,")) {
                    val idx = opener.length
                    out = out.substring(0, idx) + "," + out.substring(idx)
                    break
                }
            }
        }
        return out
    }

    /** Tanda akhir yang pantas untuk kalimat ini. */
    fun terminalMark(sentence: String): String = when {
        isQuestion(sentence) -> "?"
        isExclamation(sentence) -> "!"
        else -> "."
    }

    private val terminalChars = setOf('.', '?', '!', ';', '…')

    /**
     * Rapikan SATU kalimat: koma di dalam + tanda akhir. Kalimat yang
     * sudah punya tanda akhir hanya ditambah komanya, tandanya tidak
     * diganti. Mengembalikan teks asli bila kalimat terlalu pendek.
     */
    fun punctuateSentence(raw: String): String {
        val sentence = raw.trim()
        if (wordsOf(sentence).size < 2) return raw
        val trailingSpace = if (raw.endsWith(" ")) " " else ""
        val lastChar = sentence.lastOrNull()
        val withCommas = addCommas(sentence.trimEnd('.', '?', '!', ';', '…', ','))
        return if (lastChar != null && lastChar in terminalChars) {
            // Sudah bertanda akhir: pertahankan tanda aslinya.
            withCommas + lastChar + trailingSpace
        } else {
            withCommas + terminalMark(withCommas) + trailingSpace
        }
    }

    /**
     * Pecah paragraf menjadi kalimat-kalimat menurut petunjuk awal
     * kalimat baru: kata awal kalimat yang dikenal, sesudah segmen
     * minimal 3 kata yang tidak berakhir kata terlarang. Batas yang
     * sudah bertanda baca dihormati apa adanya.
     */
    fun splitSentences(paragraph: String): List<String> {
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) return emptyList()
        // Hormati tanda akhir yang sudah ada lebih dulu.
        val explicit = Regex("(?<=[.!?…])\\s+").split(trimmed).map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        for (chunk in explicit) {
            out.addAll(splitChunk(chunk))
        }
        return out
    }

    private fun splitChunk(chunk: String): List<String> {
        val words = wordsOf(chunk)
        if (words.size < 6) return listOf(chunk)
        val result = ArrayList<String>()
        var start = 0
        var i = 3
        while (i < words.size) {
            val prevOk = clean(words[i - 1]) !in noEndWords
            val segLen = i - start
            if (prevOk && segLen >= 3 && clean(words[i]) in sentenceStarters) {
                result.add(words.subList(start, i).joinToString(" "))
                start = i
                i = start + 3
                continue
            }
            i++
        }
        result.add(words.subList(start, words.size).joinToString(" "))
        return result
    }

    /** Rapikan SELURUH paragraf: tiap kalimat diberi koma + tanda akhir yang tepat. */
    fun punctuateParagraph(paragraph: String): String {
        val leading = paragraph.takeWhile { it == ' ' || it == '\n' }
        val trailing = paragraph.takeLastWhile { it == ' ' }
        val sentences = splitSentences(paragraph)
        if (sentences.isEmpty()) return paragraph
        val joined = sentences.joinToString(" ") { punctuateSentence(it).trim() }
        return leading + joined + trailing
    }
}
