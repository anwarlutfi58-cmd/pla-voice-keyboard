package com.pla.voice.data

import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import com.pla.voice.R

/**
 * Warna PER TOMBOL (ronde 7, perintah Lutfi: "tambahkan menu memberikan
 * warna di setiap tombol yang ada di keyboard, menjadikan orang bisa
 * tahu 'oh ini warna A, oh ini warna S' — harus diaktifkan, terus bisa
 * memilih, agar jadi keyboard yang berbeda").
 *
 * Berbeda dari tema ronde 6 (satu warna rata untuk semua tombol): bila
 * fitur ini diaktifkan dari saklar "Warna Setiap Tombol", SETIAP tombol
 * mendapat warnanya sendiri dari palet di bawah, dibagi menurut corak
 * yang dipilih pengguna, sehingga tiap tombol bisa dikenali dari
 * warnanya ("oh, ini tombol yang merah").
 *
 * Fitur ini MURNI VISUAL: nama warna dalam palet hanya dokumentasi
 * pembagian warna di kode. Atas permintaan eksplisit Lutfi, nama warna
 * TIDAK ditambahkan ke deskripsi TalkBack tombol — penyebutan warna
 * per tombol akan memperlambat dan menyusahkannya yang suka mengetik
 * cepat. Deskripsi aksesibilitas tombol tidak berubah sama sekali.
 */
data class KeyColorEntry(
    /** Nama warna bahasa Indonesia sederhana, mis. "Merah". */
    val name: String,
    @ColorRes val res: Int
)

object KeyColors {

    const val PATTERN_RAINBOW = "pelangi"
    const val PATTERN_ALTERNATING = "selang_seling"
    const val PATTERN_PER_ROW = "per_baris"
    const val PATTERN_FIXED_RANDOM = "acak_tetap"
    const val PATTERN_IPHONE = "iphone"
    const val DEFAULT_PATTERN = PATTERN_RAINBOW

    /**
     * Palet warna per tombol, diurutkan seperti pelangi lebih dulu
     * (urutan ini yang "mengalir" pada corak Pelangi), lalu warna
     * netral/tambahan. Sepuluh warna, semuanya bernama jelas.
     */
    val palette: List<KeyColorEntry> = listOf(
        KeyColorEntry("Merah", R.color.key_merah),
        KeyColorEntry("Oranye", R.color.key_oranye),
        KeyColorEntry("Kuning", R.color.key_kuning),
        KeyColorEntry("Hijau", R.color.key_hijau),
        KeyColorEntry("Toska", R.color.key_toska),
        KeyColorEntry("Biru", R.color.key_biru),
        KeyColorEntry("Ungu", R.color.key_ungu),
        KeyColorEntry("Merah Muda", R.color.key_merah_muda),
        KeyColorEntry("Cokelat", R.color.key_cokelat),
        KeyColorEntry("Abu", R.color.key_abu)
    )

    /**
     * RONDE 18: palet WARNA iPhone — warna-warna perangkat iPhone
     * yang dikenal luas (Midnight, Starlight, Sierra Blue, Deep
     * Purple, titanium gurun, Ultramarine, dsb.). Dipakai oleh corak
     * "iphone": tiap tombol mendapat warna iPhone yang berbeda,
     * mengalir mengikuti posisi tombol seperti corak Pelangi.
     */
    val iphonePalette: List<KeyColorEntry> = listOf(
        KeyColorEntry("Midnight iPhone", R.color.key_iphone_midnight),
        KeyColorEntry("Starlight iPhone", R.color.key_iphone_starlight),
        KeyColorEntry("Merah iPhone", R.color.key_iphone_red),
        KeyColorEntry("Sierra Blue iPhone", R.color.key_iphone_sierra),
        KeyColorEntry("Pacific Blue iPhone", R.color.key_iphone_pacific),
        KeyColorEntry("Alpine Green iPhone", R.color.key_iphone_alpine),
        KeyColorEntry("Deep Purple iPhone", R.color.key_iphone_deep_purple),
        KeyColorEntry("Graphite iPhone", R.color.key_iphone_graphite),
        KeyColorEntry("Titanium Gurun iPhone", R.color.key_iphone_desert_titanium),
        KeyColorEntry("Titanium Alami iPhone", R.color.key_iphone_natural_titanium),
        KeyColorEntry("Ultramarine iPhone", R.color.key_iphone_ultramarine),
        KeyColorEntry("Teal iPhone", R.color.key_iphone_teal),
        KeyColorEntry("Pink iPhone", R.color.key_iphone_pink),
        KeyColorEntry("Biru iPhone", R.color.key_iphone_blue),
        KeyColorEntry("Hijau iPhone", R.color.key_iphone_green),
        KeyColorEntry("Kuning iPhone", R.color.key_iphone_yellow),
        KeyColorEntry("Lavender iPhone", R.color.key_iphone_lavender),
        KeyColorEntry("Coral iPhone", R.color.key_iphone_coral)
    )

    /** Semua corak untuk pemilih di pengaturan. */
    val patternIds: List<String> = listOf(PATTERN_RAINBOW, PATTERN_ALTERNATING, PATTERN_PER_ROW, PATTERN_FIXED_RANDOM, PATTERN_IPHONE)
    val patternLabels: List<String> = listOf(
        "Pelangi (warna mengalir mengikuti posisi tombol)",
        "Selang-seling (warna bergantian per tombol)",
        "Per Baris (setiap baris satu warna)",
        "Acak Tetap (tiap tombol acak, tidak berubah-ubah)",
        "Warna iPhone (tiap tombol beda, warna-warna iPhone)"
    )

    /**
     * Warna untuk satu tombol menurut coraknya:
     * - pelangi: indeks mengalir terus mengikuti urutan baca tombol
     *   (kiri-kanan, atas-bawah) di seluruh keyboard;
     * - selang_seling: indeks mulai lagi dari awal palet di setiap
     *   baris, jadi kolom yang sama berwarna sama dari atas ke bawah;
     * - per_baris: seluruh tombol dalam satu baris berbagi satu warna,
     *   baris berikutnya warna berikutnya;
     * - acak_tetap: campuran hash posisi (baris, kolom) yang
     *   deterministik — tombol yang sama selalu mendapat warna yang
     *   sama setiap keyboard dibangun, tidak berubah-ubah.
     * ID corak yang tidak dikenal diperlakukan sebagai pelangi.
     */
    fun entryFor(pattern: String?, row: Int, col: Int, global: Int): KeyColorEntry =
        if (pattern == PATTERN_IPHONE) iphonePalette[indexFor(pattern, row, col, global, iphonePalette.size)]
        else palette[indexFor(pattern, row, col, global)]

    /**
     * Indeks palet untuk satu tombol menurut coraknya (0..9). Dipakai
     * juga untuk mengindeks keluarga warna turunan foto (yang juga
     * berisi 10 warna), supaya coraknya identik, hanya warnanya yang
     * berasal dari foto.
     */
    fun indexFor(pattern: String?, row: Int, col: Int, global: Int, size: Int = palette.size): Int {
        val n = size
        return when (pattern) {
            PATTERN_ALTERNATING -> col % n
            PATTERN_PER_ROW -> row % n
            PATTERN_FIXED_RANDOM -> Math.floorMod((row * 73856093) xor (col * 19349663) xor 0x5bf03635, n)
            else -> global % n
        }
    }

    /**
     * Warna teks yang terbaca di atas warna tombol: teks gelap untuk
     * tombol terang (kuning, merah muda, oranye), teks putih untuk
     * tombol gelap. Dihitung dari luminansi warna tombol.
     */
    @ColorInt
    fun readableTextColor(@ColorInt bg: Int): Int {
        val lum = (0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)) / 255.0
        return if (lum > 0.55) Color.rgb(0x1A, 0x1A, 0x1A) else Color.WHITE
    }
}
