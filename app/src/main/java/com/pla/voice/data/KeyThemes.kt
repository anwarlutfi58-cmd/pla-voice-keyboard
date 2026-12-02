package com.pla.voice.data

import androidx.annotation.ColorRes
import com.pla.voice.R

/**
 * Preset tema warna keyboard (ronde 6, permintaan Lutfi: "warna ketika
 * mengetik juga buat lebih banyak lagi").
 *
 * Setiap preset menentukan tiga warna secara konsisten: latar panel,
 * warna tombol, dan warna teks tombol. Preset "bawaan" TIDAK ada di
 * daftar ini — ia berarti perilaku lama persis (latar @color/bg_panel,
 * warna tombol dari pemilih Warna Tombol, teks @color/text_primary),
 * dan merupakan nilai bawaan supaya tidak ada perubahan tampilan
 * paksa bagi pengguna yang tidak mengganti tema.
 */
data class KeyTheme(
    val id: String,
    val label: String,
    @ColorRes val panelRes: Int,
    @ColorRes val keyRes: Int,
    @ColorRes val textRes: Int
)

object KeyThemes {

    const val DEFAULT_ID = "bawaan"
    const val DEFAULT_LABEL = "Bawaan (Abu Gelap)"

    val presets: List<KeyTheme> = listOf(
        KeyTheme("terang", "Terang", R.color.theme_terang_panel, R.color.theme_terang_key, R.color.theme_terang_text),
        KeyTheme("biru", "Biru Laut", R.color.theme_biru_panel, R.color.theme_biru_key, R.color.theme_biru_text),
        KeyTheme("hijau", "Hijau Daun", R.color.theme_hijau_panel, R.color.theme_hijau_key, R.color.theme_hijau_text),
        KeyTheme("ungu", "Ungu", R.color.theme_ungu_panel, R.color.theme_ungu_key, R.color.theme_ungu_text),
        KeyTheme("merah_muda", "Merah Muda", R.color.theme_merah_muda_panel, R.color.theme_merah_muda_key, R.color.theme_merah_muda_text),
        KeyTheme("oranye", "Oranye", R.color.theme_oranye_panel, R.color.theme_oranye_key, R.color.theme_oranye_text),
        KeyTheme("kayu", "Cokelat Kayu", R.color.theme_kayu_panel, R.color.theme_kayu_key, R.color.theme_kayu_text),
        KeyTheme("laut", "Laut Dalam", R.color.theme_laut_panel, R.color.theme_laut_key, R.color.theme_laut_text),
        KeyTheme("merah", "Merah", R.color.theme_merah_panel, R.color.theme_merah_key, R.color.theme_merah_text),
        KeyTheme("emas", "Emas", R.color.theme_emas_panel, R.color.theme_emas_key, R.color.theme_emas_text),
        KeyTheme("abu_terang", "Abu Terang", R.color.theme_abu_terang_panel, R.color.theme_abu_terang_key, R.color.theme_abu_terang_text)
    )

    /** Semua pilihan untuk pemilih di pengaturan, "bawaan" paling atas. */
    val pickerIds: List<String> = listOf(DEFAULT_ID) + presets.map { it.id }
    val pickerLabels: List<String> = listOf(DEFAULT_LABEL) + presets.map { it.label }

    /** Preset aktif; null berarti tema bawaan (perilaku lama). ID lama yang tidak dikenal juga diperlakukan sebagai bawaan. */
    fun byId(id: String?): KeyTheme? = presets.firstOrNull { it.id == id }
}
