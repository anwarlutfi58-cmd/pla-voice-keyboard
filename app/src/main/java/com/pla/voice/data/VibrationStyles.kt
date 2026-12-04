package com.pla.voice.data

import android.os.Build
import android.os.VibrationEffect

/**
 * RONDE 17 (permintaan Lutfi): pilihan gaya getaran yang LEBIH BANYAK,
 * dan semuanya HALUS — tidak ada pola kasar.
 *
 * "Halus" ditegakkan dari datanya, bukan dari labelnya:
 * - amplitudo tidak pernah di atas 110 dari 255 (getaran kasar pada
 *   umumnya memakai amplitudo penuh 255 dan durasi panjang);
 * - pola bertahap memakai tangga amplitudo naik/turun perlahan
 *   (30 -> 60 -> 95), bukan hentakan penuh seketika;
 * - durasi total setiap pola pendek (di bawah 200 ms).
 *
 * Gaya "klasik" mempertahankan perilaku lama persis: satu ketukan
 * yang lamanya mengikuti preferensi Durasi Getaran pengguna.
 * Di perangkat Android 8+ pola dimainkan sebagai waveform dengan
 * amplitudo; di perangkat lebih lama pola waktunya dipakai sebagai
 * pola getar warisan (amplitudo tidak tersedia di sana).
 */
object VibrationStyles {

    data class Style(val id: String, val label: String)

    val styles = listOf(
        Style("klasik", "Klasik (satu ketuk)"),
        Style("halus_sekali", "Sentuhan Halus Sekali"),
        Style("lembut", "Lembut"),
        Style("panjang_halus", "Panjang Halus"),
        Style("ketuk_ganda", "Ketuk Ganda Lembut"),
        Style("detak", "Detak Ganda Halus"),
        Style("denyut", "Denyut Lembut"),
        Style("gelombang", "Gelombang Halus"),
        Style("naik", "Naik Bertahap"),
        Style("turun", "Turun Bertahap")
    )

    /**
     * (timings, amplitudos) satu gaya. timings mulai dengan jeda 0.
     *
     * PERBAIKAN (laporan Lutfi: getar mati total sesudah ronde 17):
     * VibrationEffect.createWaveform MENOLAK pasangan yang panjang
     * timings dan amplitudosnya tidak sama (IllegalArgumentException).
     * Di ronde 17 amplitudo ditulis tanpa unsur untuk segmen jeda,
     * jadi SEMUA gaya — termasuk klasik — melempar pengecualian itu,
     * yang tertelan diam-diam oleh penangkap pengecualian di tombol,
     * sehingga getaran tidak pernah terjadi sama sekali. Sekarang
     * kedua larik selalu sama panjang: amplitudo segmen jeda adalah
     * 0 (diam), lalu tiap segmen nyala membawa amplitudonya sendiri.
     */
    private fun pattern(styleId: String, durationMs: Int): Pair<LongArray, IntArray> = when (styleId) {
        "halus_sekali" -> longArrayOf(0, 30) to intArrayOf(0, 45)
        "lembut" -> longArrayOf(0, 45) to intArrayOf(0, 70)
        "panjang_halus" -> longArrayOf(0, 95) to intArrayOf(0, 55)
        "ketuk_ganda" -> longArrayOf(0, 25, 45, 25) to intArrayOf(0, 60, 0, 60)
        "detak" -> longArrayOf(0, 18, 32, 18) to intArrayOf(0, 110, 0, 80)
        "denyut" -> longArrayOf(0, 35, 35) to intArrayOf(0, 35, 80)
        "gelombang" -> longArrayOf(0, 40, 40, 40) to intArrayOf(0, 30, 70, 40)
        "naik" -> longArrayOf(0, 25, 25, 25) to intArrayOf(0, 30, 60, 95)
        "turun" -> longArrayOf(0, 25, 25, 25) to intArrayOf(0, 95, 60, 30)
        else -> longArrayOf(0, durationMs.toLong().coerceIn(5, 200)) to intArrayOf(0, 100) // klasik
    }

    /** Efek getaran modern untuk gaya ini. Hanya dipanggil pada API 26+ (semua pemanggil menjaga dengan cek SDK). */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    fun effect(styleId: String, durationMs: Int): VibrationEffect {
        val (timings, amps) = pattern(styleId, durationMs)
        return VibrationEffect.createWaveform(timings, amps, -1)
    }

    /** Pola waktu warisan (API < 26): [jeda, nyala, mati, nyala, ...]. */
    fun legacyPattern(styleId: String, durationMs: Int): LongArray = pattern(styleId, durationMs).first
}
