package com.pla.voice.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * RONDE 25: cakupan hapus panel suara terpisah dari cakupan hapus
 * saat mengetik. Uji aturan nilainya (murni, tanpa Android):
 * belum pernah diatur sendiri → mengikuti nilai mengetik yang
 * tersimpan; sudah diatur sendiri → berdiri sendiri apa pun nilai
 * mengetiknya.
 */
class DeleteScopesTest {

    @Test
    fun `belum pernah diatur sendiri mengikuti cakupan mengetik`() {
        assertEquals("char", DeleteScopes.resolveVoiceDeleteMode(null, "char"))
        assertEquals("word", DeleteScopes.resolveVoiceDeleteMode(null, "word"))
        assertEquals("paragraph", DeleteScopes.resolveVoiceDeleteMode(null, "paragraph"))
        assertEquals("all", DeleteScopes.resolveVoiceDeleteMode(null, "all"))
    }

    @Test
    fun `sudah diatur sendiri tidak mengikuti cakupan mengetik`() {
        // Panel suara per kata, mengetik per karakter — tetap per kata.
        assertEquals("word", DeleteScopes.resolveVoiceDeleteMode("word", "char"))
        // Panel suara per karakter, mengetik semua — tetap per karakter.
        assertEquals("char", DeleteScopes.resolveVoiceDeleteMode("char", "all"))
    }

    @Test
    fun `mengganti cakupan mengetik tidak mengubah cakupan panel suara`() {
        val tersimpanPanelSuara = "paragraph"
        for (mengetik in listOf("char", "word", "paragraph", "all")) {
            assertEquals("paragraph", DeleteScopes.resolveVoiceDeleteMode(tersimpanPanelSuara, mengetik))
        }
    }

    @Test
    fun `nilai panel suara yang tersimpan selalu yang berlaku`() {
        for (panel in listOf("char", "word", "paragraph", "all")) {
            for (mengetik in listOf("char", "word", "paragraph", "all")) {
                assertEquals(panel, DeleteScopes.resolveVoiceDeleteMode(panel, mengetik))
            }
        }
    }
}
