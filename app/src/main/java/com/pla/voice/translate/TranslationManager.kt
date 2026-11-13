package com.pla.voice.translate

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object TranslationManager {

    private var current: Translator? = null
    private var currentKey: String? = null

    val supportedLanguages: List<Pair<String, String>> = listOf(
        "en" to "English",
        "id" to "Bahasa Indonesia",
        "ja" to "日本語",
        "ko" to "한국어",
        "zh" to "中文",
        "ar" to "العربية",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "ms" to "Bahasa Melayu",
        "th" to "ไทย",
        "vi" to "Tiếng Việt",
        "hi" to "हिन्दी",
        "ru" to "Русский",
        "pt" to "Português",
        "it" to "Italiano",
        "tr" to "Türkçe"
    )

    fun toMlKitCode(code: String): String = when (code) {
        "en" -> TranslateLanguage.ENGLISH
        "id" -> TranslateLanguage.INDONESIAN
        "ja" -> TranslateLanguage.JAPANESE
        "ko" -> TranslateLanguage.KOREAN
        "zh" -> TranslateLanguage.CHINESE
        "ar" -> TranslateLanguage.ARABIC
        "es" -> TranslateLanguage.SPANISH
        "fr" -> TranslateLanguage.FRENCH
        "de" -> TranslateLanguage.GERMAN
        "ms" -> TranslateLanguage.MALAY
        "th" -> TranslateLanguage.THAI
        "vi" -> TranslateLanguage.VIETNAMESE
        "hi" -> TranslateLanguage.HINDI
        "ru" -> TranslateLanguage.RUSSIAN
        "pt" -> TranslateLanguage.PORTUGUESE
        "it" -> TranslateLanguage.ITALIAN
        "tr" -> TranslateLanguage.TURKISH
        else -> TranslateLanguage.ENGLISH
    }

    private fun prepare(source: String, target: String): Translator {
        val key = "$source->$target"
        if (currentKey == key && current != null) return current!!
        current?.close()
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(toMlKitCode(source))
            .setTargetLanguage(toMlKitCode(target))
            .build()
        val t = Translation.getClient(options)
        current = t
        currentKey = key
        return t
    }

    /**
     * Menerjemahkan [text]. Mengembalikan null jika gagal.
     * Model diunduh otomatis pada pemakaian pertama (butuh internet sekali).
     */
    suspend fun translate(
        context: Context,
        text: String,
        sourceLang: String,
        targetLang: String
    ): String? = withContext(Dispatchers.IO) {
        try {
            val translator = prepare(sourceLang, targetLang)
            val conditions = DownloadConditions.Builder().build()
            Tasks.await(translator.downloadModelIfNeeded(conditions))
            Tasks.await(translator.translate(text))
        } catch (e: Exception) {
            null
        }
    }

    fun release() {
        current?.close()
        current = null
        currentKey = null
    }
}