package com.pla.voice.ime

/**
 * RONDE 26 (laporan Lutfi, 12 Des 2026: mengetik di Samsung-nya
 * masih belum cepat, di antara huruf masih "terbayang" huruf
 * sebelumnya, sejak ketik jelajah ronde 21): keputusan apakah ketik
 * jelajah (hover) boleh menyala, murni tanpa Android supaya bisa
 * dibuktikan dengan uji JVM.
 *
 * Akar masalah ronde 23: kunci sentuh langsung dibuka lagi di
 * SETIAP sesi masukan baru (onStartInput). Banyak aplikasi memulai
 * ulang masukan berkali-kali, jadi jendela campur-tangan hover
 * terbuka terus: hover masuk meminta fokus aksesibilitas, pembaca
 * layar membacakan tombolnya, dan bacaan huruf sebelumnya masih
 * terdengar saat huruf berikutnya diketik — persis keluhan Lutfi.
 *
 * Perbaikannya: bukti sentuh langsung kini PERMANEN. Sekali
 * ACTION_DOWN terbukti sampai ke tombol di HP ini, ketik jelajah
 * tidak pernah menyala lagi dalam mode Otomatis — perilaku persis
 * sebelum ronde 21. HP yang sentuhannya benar-benar dicegat
 * pembaca layar (kasus Xiaomi Singgih) tidak pernah membuktikan
 * sentuh langsung, jadi ketik jelajah tetap bekerja di sana.
 * Pengguna yang berganti pembaca layar bisa memaksa lewat
 * pengaturan Aksesibilitas (Selalu aktif / Mati).
 */
object ExploreTypingPolicy {

    const val MODE_AUTO = 0
    const val MODE_ALWAYS = 1
    const val MODE_OFF = 2

    /**
     * @param mode pilihan pengguna di pengaturan (0/1/2 di atas).
     * @param touchExplorationEnabled jelajah sentuh terdeteksi aktif
     *   (tanpa ini framework tidak mengirim event hover jari sama
     *   sekali, jadi ketik jelajah tidak mungkin bekerja).
     * @param directTouchProven sentuhan langsung pernah terbukti
     *   sampai ke tombol di HP ini (tersimpan permanen).
     */
    fun exploreTypingEnabled(
        mode: Int,
        touchExplorationEnabled: Boolean,
        directTouchProven: Boolean
    ): Boolean {
        if (!touchExplorationEnabled) return false
        return when (mode) {
            MODE_ALWAYS -> true
            MODE_OFF -> false
            else -> !directTouchProven
        }
    }
}
