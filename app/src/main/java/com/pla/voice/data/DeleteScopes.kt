package com.pla.voice.data

/**
 * RONDE 25 (perintah Lutfi, 12 Des 2026): cakupan hapus di panel
 * suara-ke-teks TIDAK lagi mengikuti cakupan hapus saat mengetik
 * (tombol ⌫) — panel suara punya pengaturan cakupannya SENDIRI.
 *
 * Aturan nilainya murni di sini supaya bisa dibuktikan dengan uji
 * JVM: selama cakupan panel suara belum pernah diatur sendiri
 * ([storedVoiceMode] masih null), nilainya mengikuti cakupan
 * mengetik yang tersimpan, jadi perilaku tidak berubah mendadak
 * sesudah update. Sekali pengguna menggantinya di panel suara atau
 * di pengaturan, nilai tersimpan itu yang berlaku dan sesudah itu
 * kedua cakupan berdiri sendiri — mengganti yang satu tidak pernah
 * mengubah yang lain.
 */
object DeleteScopes {

    fun resolveVoiceDeleteMode(storedVoiceMode: String?, typingMode: String): String =
        storedVoiceMode ?: typingMode
}
