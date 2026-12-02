package com.pla.voice.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import com.pla.voice.R

/**
 * Mesin bunyi ketik. Semua contoh suara kini berupa berkas WAV bawaan
 * di res/raw (satu berkas per gaya, nama berkas = ID gaya — kecuali gaya
 * "default" yang berkasnya klik_default.wav karena AAPT melarang nama
 * sumber daya "default" — durasi 1 detik).
 * Dulu gaya "default" tidak punya contoh sama sekali (loadedId = -2) dan
 * gaya lain disintesis saat runtime lalu diam bila gagal — itu sebabnya
 * bunyi ketik sering mati. Sekarang semua gaya, termasuk default, dimuat
 * dari R.raw lewat SoundPool.
 *
 * PERBAIKAN RONDE 2 (bunyi tetap tidak keluar di perangkat nyata):
 * 1. Stream diganti dari USAGE_ASSISTANCE_SONIFICATION (stream sistem —
 *    ikut mode dering/senyap dan volumenya sering kecil/diabaikan OEM)
 *    menjadi USAGE_MEDIA, sama seperti bunyi tombol Gboard: mengikuti
 *    volume media yang dikendalikan pengguna dan tetap bunyi saat mode
 *    getar/senyap selama volume media naik.
 * 2. SoundPool memuat secara async. Dulu play() sebelum contoh siap
 *    langsung gagal dan jatuh ke FX_KEY_CLICK yang digerbang setelan
 *    "suara sentuh" sistem (bila mati = diam total). Sekarang penekanan
 *    yang datang sebelum contoh siap DISIMPAN dan diputar begitu contoh
 *    selesai dimuat (bila masih segar), jadi tidak hilang percuma.
 * 3. SoundPool.load() mengembalikan 0 bila gagal. Dulu 0 disimpan
 *    sebagai loadedId dan dianggap "sudah termuat", sehingga tidak
 *    pernah dicoba lagi. Sekarang 0 diperlakukan sebagai gagal (-1)
 *    supaya pemuatan berikutnya (input view dibuat lagi) mencoba ulang.
 * 4. ID sumber daya kini dirujuk langsung lewat R.raw (terperiksa saat
 *    kompilasi), bukan getIdentifier yang bisa diam-diam mengembalikan 0.
 */
object SoundEngine {

    data class SoundStyle(val id: String, val label: String)

    val styles = listOf(
        SoundStyle("default", "Default Android"),
        SoundStyle("mechanical", "Mekanik (Laptop)"),
        SoundStyle("soft", "Halus (Gboard)"),
        SoundStyle("wood", "Kayu (Mesin Tik)"),
        SoundStyle("water_drop", "Tetesan Air 💧"),
        SoundStyle("water_flow", "Air Mengalir 🌊"),
        SoundStyle("bubble", "Gelembung 🫧")
    )

    private var soundPool: SoundPool? = null
    private var loadedId: Int = -1
    private val readyIds = mutableSetOf<Int>()
    var currentStyle: String = ""
    private var initialized = false

    // Penekanan tombol yang datang saat contoh belum selesai dimuat:
    // disimpan di sini dan diputar begitu contoh siap (bila masih segar).
    @Volatile
    private var pendingVolume: Float = -1f
    @Volatile
    private var pendingAtMs: Long = 0L

    fun init(context: Context) {
        if (initialized) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()
        soundPool = pool
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status != 0 && sampleId == loadedId) {
                // Contoh gagal dimuat: jangan macet — play() akan memakai
                // fallback bunyi sistem dan pemuatan dicoba lagi nanti.
                loadedId = -1
                pendingVolume = -1f
            }
            if (status == 0) {
                readyIds.add(sampleId)
                // Putar penekanan yang menunggu contoh ini (maks 250 ms
                // yang lalu) supaya ketukan pertama tidak hilang percuma.
                val vol = pendingVolume
                if (sampleId == loadedId && vol > 0f &&
                    SystemClock.uptimeMillis() - pendingAtMs <= 250L
                ) {
                    pendingVolume = -1f
                    try { pool.play(sampleId, vol, vol, 1, 0, 1f) } catch (_: Exception) {}
                }
            }
        }
        initialized = true
    }

    /**
     * ID sumber daya raw untuk gaya ini. Nama berkas mengikuti ID gaya,
     * kecuali "default": AAPT menolak nama sumber daya "default" (kata
     * kunci Java), jadi berkasnya bernama klik_default.wav. Dirujuk
     * langsung lewat R.raw supaya terperiksa saat kompilasi, untuk SEMUA
     * jalur (service, pengaturan, dan perubahan gaya).
     */
    private fun rawResId(styleId: String): Int = when (styleId) {
        "default" -> R.raw.klik_default
        "mechanical" -> R.raw.mechanical
        "soft" -> R.raw.soft
        "wood" -> R.raw.wood
        "water_drop" -> R.raw.water_drop
        "water_flow" -> R.raw.water_flow
        "bubble" -> R.raw.bubble
        else -> R.raw.klik_default
    }

    fun loadStyle(context: Context, styleId: String) {
        if (!initialized) init(context)
        if (styleId == currentStyle && loadedId != -1) return
        currentStyle = styleId

        val pool = soundPool ?: return
        if (loadedId != -1) {
            try { pool.unload(loadedId) } catch (_: Exception) {}
            readyIds.remove(loadedId)
            loadedId = -1
        }
        pendingVolume = -1f

        // SoundPool.load() mengembalikan 0 bila GAGAL memuat. 0 bukan ID
        // yang sah: perlakukan sebagai -1 agar pemuatan dicoba lagi pada
        // kesempatan berikutnya, bukan macet dianggap sudah termuat.
        val id = try {
            pool.load(context.applicationContext, rawResId(styleId), 1)
        } catch (_: Exception) { 0 }
        loadedId = if (id != 0) id else -1
    }

    /**
     * Putar bunyi gaya aktif. Mengembalikan:
     * - true bila contoh diputar sekarang, ATAU contoh belum siap tetapi
     *   penekanan ini disimpan untuk diputar begitu contoh siap (jadi
     *   pemanggil TIDAK memakai fallback bunyi sistem — menghindari
     *   bunyi ganda dan menghindari FX_KEY_CLICK yang bisa mati karena
     *   setelan "suara sentuh" sistem);
     * - false hanya bila SoundPool sendiri tidak ada/gagal total, supaya
     *   pemanggil bisa memakai fallback bunyi sistem.
     */
    fun play(volume01: Float): Boolean {
        if (volume01 <= 0f) return false
        val pool = soundPool ?: return false
        val id = loadedId
        if (id == -1) return false
        if (id !in readyIds) {
            pendingVolume = volume01
            pendingAtMs = SystemClock.uptimeMillis()
            return true
        }
        return try {
            pool.play(id, volume01, volume01, 1, 0, 1f) != 0
        } catch (_: Exception) { false }
    }

    fun isCustomStyle(styleId: String): Boolean = styleId != "default"

    fun release() {
        soundPool?.release()
        soundPool = null
        loadedId = -1
        readyIds.clear()
        currentStyle = ""
        pendingVolume = -1f
        initialized = false
    }
}
