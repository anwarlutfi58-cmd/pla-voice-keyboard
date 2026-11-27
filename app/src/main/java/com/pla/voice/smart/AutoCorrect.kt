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
}