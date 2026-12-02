package com.pla.voice.smart

/**
 * RONDE 12 — Emoji cerdas dari ucapan.
 *
 * Frasa ucapan bahasa Indonesia yang menyebut ekspresi/emosi/benda
 * langsung diganti emoji yang sesuai di teks hasil transkripsi, TANPA
 * pengguna harus mengucapkan kata "emoji" atau kode apa pun: cukup
 * ucapkan "tertawa terbahak-bahak" → 🤣, "wajah tersenyum" → 😊.
 *
 * Pencocokan adalah FRASA: entri terpanjang didahulukan (jumlah kata,
 * lalu panjang huruf), batas kata dihormati (kata di dalam kata lain
 * tidak diganti, mis. "hati" di dalam "hati-hati" tidak berubah), dan
 * tidak peka huruf besar. Pemisah di dalam frasa boleh spasi atau
 * tanda hubung ("terbahak-bahak" = "terbahak bahak").
 *
 * Penggantian berlaku di mana pun frasa itu muncul dalam hasil
 * ucapan — termasuk bila kata itu sebenarnya sedang dibicarakan
 * sebagai kata biasa. Itu perilaku yang diminta; fitur ini dikendalikan
 * saklar "Emoji otomatis dari ucapan" (Prefs.autoEmoji) dan bisa
 * dimatikan dari menu Suara ke Teks.
 */
object EmojiMapper {

    /** Frasa (kata dipisah spasi) → emoji. Urutan di daftar ini tidak
     *  penting; pengurutan terpanjang-didahulukan dilakukan otomatis. */
    private val dictionary: List<Pair<String, String>> = listOf(
        // --- Frasa banyak kata ---
        "tertawa terbahak bahak" to "🤣",
        "tertawa terpingkal pingkal" to "🤣",
        "tertawa keras" to "😂",
        "menangis tersedu sedu" to "😭",
        "sedih sekali" to "😭",
        "sangat sedih" to "😭",
        "marah sekali" to "🤬",
        "sangat marah" to "🤬",
        "senang sekali" to "😆",
        "sangat senang" to "😆",
        "sangat bahagia" to "🥳",
        "sangat keren" to "😎",
        "sangat bagus" to "💯",
        "baik sekali" to "👍",
        "jatuh cinta" to "😍",
        "wajah tersenyum" to "😊",
        "tepuk tangan" to "👏",
        "acungkan jempol" to "👍",
        "angkat jempol" to "👍",
        "terima kasih banyak" to "🙏",

        // --- Ekspresi & emosi ---
        "terbahak bahak" to "🤣",
        "tertawa" to "😂",
        "ketawa" to "😂",
        "ngakak" to "🤣",
        "tersenyum" to "😊",
        "senyum" to "🙂",
        "senang" to "😊",
        "bahagia" to "😊",
        "gembira" to "😊",
        "sedih" to "😢",
        "menangis" to "😭",
        "nangis" to "😭",
        "marah" to "😠",
        "kesal" to "😤",
        "malu" to "😳",
        "bingung" to "😕",
        "kaget" to "😲",
        "terkejut" to "😲",
        "mengantuk" to "😴",
        "ngantuk" to "😴",
        "tidur" to "😴",
        "capek" to "😩",
        "lelah" to "😩",
        "letih" to "😩",
        "sakit" to "🤒",
        "keren" to "😎",
        "mantap" to "👍",
        "bagus" to "👍",
        "suka" to "👍",
        "cinta" to "❤️",
        "sayang" to "🥰",
        "hati" to "❤️",
        "hore" to "🥳",
        "horee" to "🥳",
        "oke" to "👌",
        "ok" to "👌",
        "berdoa" to "🙏",
        "doa" to "🙏",
        "jempol" to "👍",

        // --- Benda, alam & keseharian ---
        "api" to "🔥",
        "membara" to "🔥",
        "bintang" to "⭐",
        "makan" to "🍽️",
        "kopi" to "☕",
        "musik" to "🎵",
        "uang" to "💰",
        "hadiah" to "🎁",
        "hujan" to "🌧️",
        "matahari" to "☀️",
        "bulan" to "🌙",
        "bunga" to "🌸",
        "kucing" to "🐱",
        "anjing" to "🐶",
        "burung" to "🐦",
        "ikan" to "🐟",
        "mobil" to "🚗",
        "motor" to "🏍️",
        "pesawat" to "✈️",
        "rumah" to "🏠",
        "buku" to "📖",
        "telepon" to "📱",
        "salju" to "❄️",
        "petir" to "⚡",
        "pelangi" to "🌈",
        "pohon" to "🌳",
        "bola" to "⚽",
        "gitar" to "🎸",
        "film" to "🎬",
        "foto" to "📷"
    )

    /** Pola regex per frasa, dibangun sekali: kata-kata frasa dirangkai
     *  pemisah fleksibel (spasi/tanda hubung), dibatasi agar tidak
     *  menempel pada huruf/angka/tanda hubung di kedua sisinya. */
    private val patterns: List<Pair<Regex, String>> by lazy {
        dictionary
            .sortedWith(
                compareByDescending<Pair<String, String>> { it.first.split(' ').size }
                    .thenByDescending { it.first.length }
            )
            .map { (phrase, emoji) ->
                val body = phrase.split(' ').joinToString("[\\s-]") { Regex.escape(it) }
                Regex("(?<![\\p{L}\\p{N}-])$body(?![\\p{L}\\p{N}-])", RegexOption.IGNORE_CASE) to emoji
            }
    }

    fun apply(input: String): String {
        var result = input.trim()
        if (result.isEmpty()) return result
        for ((regex, emoji) in patterns) {
            result = regex.replace(result, emoji)
        }
        return result.trim()
    }
}
