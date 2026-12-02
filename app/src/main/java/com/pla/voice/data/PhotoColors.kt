package com.pla.voice.data

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Warna turunan dari FOTO LATAR (tambahan ronde 7, perintah Lutfi:
 * "jika pengguna mengunggah foto pasangan untuk background di latar
 * belakang keyboard, warna-warna juga bisa menyesuaikan").
 *
 * Warna dominan foto diekstrak SEKALI dari bitmap foto yang diperkecil
 * (maks. 48 piksel): piksel dikelompokkan ke ember warna 3-bit per
 * kanal, ember terbanyak dirata-rata menjadi warna dominan. Dari warna
 * dominan itu diturunkan:
 * - [Derived.keyColor]: warna tombol seragam (rona foto, kecerahan
 *   sedang) untuk mode foto saja;
 * - [Derived.panelColor]: versi gelap warna dominan untuk scrim di
 *   atas foto, menggantikan warna panel tema;
 * - [Derived.family]: 10 variasi rona/kecerahan di sekitar warna
 *   dominan, menjadi palet warna per tombol bila fitur Warna Setiap
 *   Tombol juga aktif — coraknya tetap dari pemilih corak, warnanya
 *   serasi dengan foto.
 *
 * Hasilnya disimpan di Prefs oleh pemanggil (dijaga cap berkas foto),
 * jadi ekstraksi tidak berulang. Tidak ada pekerjaan apa pun di jalur
 * ketukan: fungsi ini hanya dipanggil saat input view dibangun dan
 * foto/versi berkasnya berubah.
 *
 * Foto nyaris abu-abu (saturasi sangat rendah) diperlakukan jujur:
 * saturasi TIDAK dipaksakan naik, supaya foto hitam-putih tidak
 * menghasilkan tombol kemerahan; keluarganya hanya bermain kecerahan.
 */
object PhotoColors {

    data class Derived(
        val keyColor: Int,
        val panelColor: Int,
        val family: List<Int>
    )

    /** Penampung akumulasi satu ember warna selama pemindaian piksel. */
    private class BucketAcc {
        var count: Long = 0
        var sumR: Long = 0
        var sumG: Long = 0
        var sumB: Long = 0
    }

    /** Ekstrak warna turunan dari bitmap foto; null bila foto tidak berisi piksel terlihat. */
    fun extract(source: Bitmap): Derived? {
        if (source.width <= 0 || source.height <= 0) return null
        val maxDim = 48
        val scale = minOf(maxDim.toFloat() / source.width, maxDim.toFloat() / source.height, 1f)
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val small = if (w == source.width && h == source.height) source else Bitmap.createScaledBitmap(source, w, h, true)
        try {
            // Ember warna 3-bit per kanal, masing-masing menampung
            // jumlah piksel dan jumlah tiap kanal untuk dirata-rata.
            val buckets = HashMap<Int, BucketAcc>()
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            for (p in pixels) {
                if (Color.alpha(p) < 128) continue
                val key = ((Color.red(p) shr 5) shl 6) or ((Color.green(p) shr 5) shl 3) or (Color.blue(p) shr 5)
                val acc = buckets.getOrPut(key) { BucketAcc() }
                acc.count++
                acc.sumR += Color.red(p)
                acc.sumG += Color.green(p)
                acc.sumB += Color.blue(p)
            }
            val dom = buckets.values.maxByOrNull { it.count } ?: return null
            val n = dom.count.coerceAtLeast(1)
            val dominant = Color.rgb((dom.sumR / n).toInt(), (dom.sumG / n).toInt(), (dom.sumB / n).toInt())
            val hsv = FloatArray(3)
            Color.colorToHSV(dominant, hsv)
            val hue = hsv[0]
            val nearGray = hsv[1] < 0.12f
            val keySat = if (nearGray) hsv[1] else hsv[1].coerceIn(0.30f, 0.85f)
            val famSat = if (nearGray) hsv[1] else hsv[1].coerceIn(0.30f, 0.90f)
            val keyColor = Color.HSVToColor(floatArrayOf(hue, keySat, hsv[2].coerceIn(0.45f, 0.70f)))
            val panelColor = Color.HSVToColor(floatArrayOf(hue, if (nearGray) hsv[1] else hsv[1].coerceIn(0.20f, 0.80f), (hsv[2] * 0.40f).coerceIn(0.08f, 0.35f)))
            val family = (0 until 10).map { i ->
                val shifted = ((hue + (i - 4.5f) * 6f) % 360f + 360f) % 360f
                Color.HSVToColor(floatArrayOf(shifted, famSat, 0.38f + (i % 5) * 0.11f))
            }
            return Derived(keyColor, panelColor, family)
        } finally {
            if (small !== source) small.recycle()
        }
    }
}
