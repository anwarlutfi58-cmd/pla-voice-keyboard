package com.pla.voice.smart

/**
 * Perintah TikTok bertanda seru: keputusan murni (tanpa Android)
 * untuk tanda seru otomatis di awal baris komentar TikTok.
 *
 * RONDE 19: "req"/"request" di awal baris + spasi menjadi "!req "
 * supaya perintah request lagu terbaca bot TikTok walau pengguna
 * lupa tanda serunya.
 *
 * RONDE 27 (laporan Lutfi, 12 Des 2026): perintah request lagunya
 * juga memakai "!play ..." — mengetik "play" tidak mendapat tanda
 * seru, jadi request-nya tidak terbaca. "play" kini perintah yang
 * sama. Kata lain tidak disentuh: "playing" tetap "playing", dan
 * "!play" yang diketik manual tidak digandakan menjadi "!!play"
 * (lihat [isLineStart]: tanda seru manual membuat kata itu bukan
 * lagi di awal baris).
 */
object BangCommand {

    private val COMMANDS = setOf("req", "request", "play")

    /** Apakah [word] perintah TikTok yang wajib diawali tanda seru? */
    fun isBangCommand(word: String): Boolean = word.lowercase() in COMMANDS

    /**
     * Apakah [word] (baru diketik, belum termasuk spasi) berdiri di
     * awal baris/kolom, dilihat dari teks [before] sebelum kursor
     * (boleh hanya ekor teksnya, asal memuat kata itu dan satu
     * karakter sebelumnya bila ada)?
     *
     * "!play" -> false (sudah ada tanda seru manual di depannya,
     * jangan digandakan). "play" di kolom kosong -> true.
     * "halo\nplay" -> true. "halo play" -> false.
     */
    fun isLineStart(before: String, word: String): Boolean {
        if (before.length <= word.length) return true
        return before[before.length - word.length - 1] == '\n'
    }
}
