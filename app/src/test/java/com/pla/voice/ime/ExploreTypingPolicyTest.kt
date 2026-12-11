package com.pla.voice.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RONDE 26: bukti komputer untuk keputusan ketik jelajah.
 * Keluhan Lutfi: mengetik di Samsung masih belum cepat, huruf
 * sebelumnya masih "terbayang" — karena kunci ronde 23 dibuka
 * lagi tiap sesi masukan. Sekarang bukti sentuh langsung permanen:
 * mode Otomatis tidak pernah menyalakan hover lagi sesudah bukti
 * itu ada, di sesi mana pun.
 */
class ExploreTypingPolicyTest {

    @Test
    fun otomatisTanpaBuktiSentuhLangsungHoverMenyala() {
        // HP seperti Xiaomi Singgih: jelajah sentuh aktif, sentuhan
        // langsung tidak pernah sampai -> ketik jelajah bekerja.
        assertTrue(ExploreTypingPolicy.exploreTypingEnabled(
            ExploreTypingPolicy.MODE_AUTO, touchExplorationEnabled = true, directTouchProven = false))
    }

    @Test
    fun otomatisSesudahBuktiSentuhLangsungHoverMatiPermanen() {
        // HP seperti Samsung Lutfi: sentuhan langsung terbukti ->
        // hover tidak pernah menyala lagi, sesi masukan mana pun.
        assertFalse(ExploreTypingPolicy.exploreTypingEnabled(
            ExploreTypingPolicy.MODE_AUTO, touchExplorationEnabled = true, directTouchProven = true))
    }

    @Test
    fun tanpaJelajahSentuhHoverTidakPernahMenyala() {
        for (mode in listOf(ExploreTypingPolicy.MODE_AUTO, ExploreTypingPolicy.MODE_ALWAYS, ExploreTypingPolicy.MODE_OFF)) {
            assertFalse(ExploreTypingPolicy.exploreTypingEnabled(
                mode, touchExplorationEnabled = false, directTouchProven = false))
            assertFalse(ExploreTypingPolicy.exploreTypingEnabled(
                mode, touchExplorationEnabled = false, directTouchProven = true))
        }
    }

    @Test
    fun selaluAktifMengabaikanBuktiSentuhLangsung() {
        assertTrue(ExploreTypingPolicy.exploreTypingEnabled(
            ExploreTypingPolicy.MODE_ALWAYS, touchExplorationEnabled = true, directTouchProven = true))
    }

    @Test
    fun matiTidakPernahMenyala() {
        assertFalse(ExploreTypingPolicy.exploreTypingEnabled(
            ExploreTypingPolicy.MODE_OFF, touchExplorationEnabled = true, directTouchProven = false))
    }
}
