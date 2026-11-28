package com.pla.voice.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import kotlin.math.*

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
    var currentStyle: String = ""
    private var initialized = false
    private var isReady = false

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
        // PERBAIKAN: tandai siap hanya setelah load selesai
        soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0 && sampleId == loadedId) {
                isReady = true
            }
        }
        initialized = true
    }

    fun loadStyle(context: Context, styleId: String) {
        if (!initialized) init(context)
        if (styleId == currentStyle && (loadedId != -1 || styleId == "default")) return
        currentStyle = styleId
        isReady = false

        if (styleId == "default") {
            loadedId = -2
            isReady = true
            return
        }

        val dir = File(context.applicationContext.filesDir, "sounds")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "$styleId.raw")

        if (!file.exists()) {
            val samples = generateSamples(styleId)
            val bytes = samplesToRaw(samples)
            FileOutputStream(file).use { it.write(bytes) }
        }

        soundPool?.let { pool ->
            loadedId = pool.load(file.absolutePath, 1)
            // isReady akan di-set true oleh OnLoadCompleteListener
        }
    }

    fun play(volume01: Float) {
        if (volume01 <= 0f) return
        if (loadedId == -2) return
        if (loadedId < 0 || !isReady) return
        soundPool?.play(loadedId, volume01, volume01, 1, 0, 1f)
    }

    fun isCustomStyle(styleId: String): Boolean = styleId != "default"

    fun release() {
        soundPool?.release()
        soundPool = null
        loadedId = -1
        currentStyle = ""
        initialized = false
        isReady = false
    }

    private const val SR = 22050

    private fun generateSamples(style: String): ShortArray {
        val floats = when (style) {
            "mechanical" -> genMechanical()
            "soft" -> genSoft()
            "wood" -> genWood()
            "water_drop" -> genWaterDrop()
            "water_flow" -> genWaterFlow()
            "bubble" -> genBubble()
            else -> genSoft()
        }
        val peak = floats.maxOfOrNull { abs(it) } ?: 1f
        return floats.map {
            ((it / peak * 0.9f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }.toShortArray()
    }

    private fun samplesToRaw(samples: ShortArray): ByteArray {
        val buf = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i]
            buf[i * 2] = (s.toInt() and 0xFF).toByte()
            buf[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        return buf
    }

    private fun genMechanical(): FloatArray {
        val n = (SR * 0.04).toInt()
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val env = exp(-t * 120f)
            val noise = (((i * 1103515245 + 12345) ushr 16) / 32768f - 1f) * 0.4f
            val tone = sin(2f * PI.toFloat() * 1800f * t) * 0.6f
            (noise + tone) * env
        }
    }

    private fun genSoft(): FloatArray {
        val n = (SR * 0.03).toInt()
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val env = exp(-t * 150f)
            sin(2f * PI.toFloat() * 800f * t) * 0.7f * env
        }
    }

    private fun genWood(): FloatArray {
        val n = (SR * 0.05).toInt()
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val env = exp(-t * 80f)
            (sin(2f * PI.toFloat() * 400f * t) * 0.5f +
             sin(2f * PI.toFloat() * 900f * t) * 0.3f +
             sin(2f * PI.toFloat() * 1400f * t) * 0.15f) * env
        }
    }

    private fun genWaterDrop(): FloatArray {
        val n = (SR * 0.12).toInt()
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val freq = 2500f * exp(-t * 25f) + 600f
            val phase = 2f * PI.toFloat() * freq * t
            val env = exp(-t * 30f) * (1f - exp(-t * 500f))
            val noise = (((i * 1103515245 + 12345) ushr 16) / 32768f - 1f) * 0.05f * exp(-t * 50f)
            (sin(phase) * 0.8f + noise) * env
        }
    }

    private fun genWaterFlow(): FloatArray {
        val n = (SR * 0.15).toInt()
        var prev = 0f
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val env = sin(PI.toFloat() * t / 0.15f).pow(2)
            val noise = (((i * 1103515245 + 12345) ushr 16) / 32768f - 1f)
            prev += 0.15f * (noise - prev)
            val bubble = sin(2f * PI.toFloat() * 1200f * t) * 0.1f * exp(-t * 20f)
            (prev * 0.7f + bubble) * env
        }
    }

    private fun genBubble(): FloatArray {
        val n = (SR * 0.08).toInt()
        return FloatArray(n) { i ->
            val t = i.toFloat() / SR
            val dur = 0.08f
            val freq = 800f + 3000f * (t / dur)
            val env = exp(-t * 40f) * (1f - exp(-t * 800f))
            sin(2f * PI.toFloat() * freq * t) * 0.8f * env
        }
    }
}