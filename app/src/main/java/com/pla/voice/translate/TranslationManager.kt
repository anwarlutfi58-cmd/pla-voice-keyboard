package com.pla.voice.translate

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object TranslationManager {

    val languages: List<Pair<String, String>> = listOf(
        "id" to "Bahasa Indonesia",
        "en" to "English",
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

    suspend fun translate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): String? = withContext(Dispatchers.IO) {
        // PERBAIKAN: bahasa sama = tidak perlu terjemahan
        if (text.isBlank() || sourceLang == targetLang) return@withContext null

        var conn: HttpURLConnection? = null
        try {
            val encodedText = URLEncoder.encode(text, "UTF-8")
            val urlStr = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceLang&tl=$targetLang&dt=t&q=$encodedText"
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000

            if (conn.responseCode != 200) return@withContext null

            val response = conn.inputStream.bufferedReader().use { it.readText() }
            val translations = JSONArray(response).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until translations.length()) {
                // PERBAIKAN: optString agar segmen null tidak bikin crash
                sb.append(translations.getJSONArray(i).optString(0, ""))
            }
            sb.toString().ifBlank { null }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            // PERBAIKAN: koneksi selalu ditutup, sukses maupun gagal
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    fun release() {
        // Tidak ada resource yang perlu dilepas untuk terjemahan online
    }
}