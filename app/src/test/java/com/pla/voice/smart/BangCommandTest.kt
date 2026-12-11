package com.pla.voice.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RONDE 27: tanda seru otomatis perintah TikTok. Laporan Lutfi:
 * menulis "play" tidak ada tanda serunya di awal padahal "req"
 * sudah ada, sehingga request lagu "!play ..." tidak terbaca.
 */
class BangCommandTest {

    @Test
    fun perintahReqDanPlayDikenali() {
        assertTrue(BangCommand.isBangCommand("req"))
        assertTrue(BangCommand.isBangCommand("request"))
        assertTrue(BangCommand.isBangCommand("play"))
        assertTrue(BangCommand.isBangCommand("Play"))
        assertTrue(BangCommand.isBangCommand("PLAY"))
        assertTrue(BangCommand.isBangCommand("Req"))
    }

    @Test
    fun kataLainTidakDisentuh() {
        assertFalse(BangCommand.isBangCommand("playing"))
        assertFalse(BangCommand.isBangCommand("reqx"))
        assertFalse(BangCommand.isBangCommand("halo"))
        assertFalse(BangCommand.isBangCommand(""))
        // Sudah ada tanda serunya: bukan kata perintah polos.
        assertFalse(BangCommand.isBangCommand("!play"))
        assertFalse(BangCommand.isBangCommand("play!"))
    }

    @Test
    fun awalBarisTerdeteksiBenar() {
        assertTrue(BangCommand.isLineStart("play", "play"))
        assertTrue(BangCommand.isLineStart("halo\nplay", "play"))
        assertTrue(BangCommand.isLineStart("\nreq", "req"))
        assertFalse(BangCommand.isLineStart("halo play", "play"))
        assertFalse(BangCommand.isLineStart(" play", "play"))
    }

    @Test
    fun tandaSeruManualTidakDigandakan() {
        // Mengetik "!" lalu "play" menghasilkan "!play" persis:
        // kata itu bukan lagi di awal baris, jadi tanda seru
        // otomatis tidak ditambahkan kedua kalinya.
        assertFalse(BangCommand.isLineStart("!play", "play"))
        assertFalse(BangCommand.isLineStart("!req", "req"))
    }

    @Test
    fun urutanMengetikPlayMenghasilkanTandaSeruDiAwal() {
        // Simulasi keputusan commitSpaceWithFix: kata perintah di
        // awal baris + spasi -> "!" + kata + " ".
        fun hasil(before: String, word: String): String =
            if (BangCommand.isBangCommand(word) && BangCommand.isLineStart(before, word))
                "!$word " else "$word "
        assertEquals("!play ", hasil("play", "play"))
        assertEquals("!req ", hasil("req", "req"))
        // Manual "!play" + spasi tetap "!play " (tidak "!!play "):
        // teks sebelum kursor "!play", yang ditambahkan hanya spasi.
        assertEquals("!play ", "!play" + hasil("!play", "play").removePrefix("play"))
        // Di tengah kalimat tidak ditambah apa pun.
        assertEquals("play ", hasil("halo play", "play"))
    }
}
