package com.pla.voice.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/**
 * Mesin bunyi ketik. Semua contoh suara kini berupa berkas WAV bawaan
 * di res/raw (satu berkas per gaya, nama berkas = ID gaya — kecuali gaya
 * "default" yang berkasnya klik_default.wav karena AAPT melarang nama
 * sumber daya "default" — durasi 1 detik).
 * Dulu gaya "default" tidak punya contoh sama sekali (loadedId = -2) dan
 * gaya lain disintesis saat runtime lalu diam bila gagal — itu sebabnya
 * bunyi ketik sering mati. Sekarang semua gaya, termasuk default, dimuat
 * dari R.raw lewat SoundPool.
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

    fun init(context: Context) {
        if (initialized) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()
        soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) readyIds.add(sampleId)
        }
        initialized = true
    }

    /**
     * ID sumber daya raw untuk gaya ini, atau 0 bila tidak ditemukan.
     * Nama berkas mengikuti ID gaya, kecuali "default": AAPT menolak nama
     * sumber daya "default" (kata kunci Java), jadi berkasnya bernama
     * klik_default.wav.
     */
    private fun rawResId(context: Context, styleId: String): Int {
        val fileName = if (styleId == "default") "klik_default" else styleId
        return context.resources.getIdentifier(fileName, "raw", context.packageName)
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

        val resId = rawResId(context, styleId)
        if (resId == 0) {
            // Berkas tidak ditemukan: biarkan loadedId = -1 supaya play()
            // mengembalikan false dan pemanggil memakai bunyi sistem.
            return
        }
        loadedId = pool.load(context.applicationContext, resId, 1)
    }

    /**
     * Putar bunyi gaya aktif. Mengembalikan true bila contoh benar-benar
     * diputar; false bila belum siap/gagal supaya pemanggil bisa memakai
     * fallback bunyi sistem (tombol tidak boleh permanen diam).
     */
    fun play(volume01: Float): Boolean {
        if (volume01 <= 0f) return false
        val pool = soundPool ?: return false
        val id = loadedId
        if (id == -1 || id !in readyIds) return false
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
        initialized = false
    }
}
