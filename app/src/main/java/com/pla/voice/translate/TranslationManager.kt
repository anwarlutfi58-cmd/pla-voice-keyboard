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

    /**
     * Hasil terjemahan yang MEMBEDAKAN penyebab gagal. Versi lama hanya
     * mengembalikan null yang sama untuk semua kegagalan (bahasa sama,
     * HTTP bukan 200, tidak ada internet, respons kosong), sehingga di
     * perangkat pengguna tidak pernah tahu terjemahan mati karena apa —
     * semua pengumuman berbunyi sama atau diam saja.
     */
    sealed class TranslateResult {
        data class Success(val text: String) : TranslateResult()
        object SameLanguage : TranslateResult()
        data class HttpError(val code: Int) : TranslateResult()
        data class NetworkError(val message: String?) : TranslateResult()
        object EmptyResponse : TranslateResult()
    }

    suspend fun translateDetailed(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslateResult = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext TranslateResult.EmptyResponse
        if (sourceLang == targetLang) return@withContext TranslateResult.SameLanguage

        var conn: HttpURLConnection? = null
        try {
            val encodedText = URLEncoder.encode(text, "UTF-8")
            val urlStr = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceLang&tl=$targetLang&dt=t&q=$encodedText"
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            // Endpoint gtx dikenal sering menolak (HTTP 403) permintaan
            // tanpa User-Agent peramban; kirim UA peramban standar.
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
            )
            conn.setRequestProperty("Accept", "application/json")

            val code = conn.responseCode
            if (code != 200) return@withContext TranslateResult.HttpError(code)

            val response = conn.inputStream.bufferedReader().use { it.readText() }
            if (response.isBlank()) return@withContext TranslateResult.EmptyResponse
            val translations = try {
                JSONArray(response).getJSONArray(0)
            } catch (e: Exception) {
                return@withContext TranslateResult.EmptyResponse
            }
            val sb = StringBuilder()
            for (i in 0 until translations.length()) {
                // optString agar segmen null tidak bikin crash
                sb.append(translations.getJSONArray(i).optString(0, ""))
            }
            val out = sb.toString()
            if (out.isBlank()) TranslateResult.EmptyResponse else TranslateResult.Success(out)
        } catch (e: Exception) {
            TranslateResult.NetworkError(e.message)
        } finally {
            // koneksi selalu ditutup, sukses maupun gagal
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /**
     * Pembungkus lama: teks hasil terjemahan atau null. Dipakai jalur
     * terjemahan hasil SUARA, yang perilakunya tidak diubah.
     */
    suspend fun translate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): String? = when (val r = translateDetailed(text, sourceLang, targetLang)) {
        is TranslateResult.Success -> r.text
        else -> null
    }

    fun release() {
        // Tidak ada resource yang perlu dilepas untuk terjemahan online
    }
}
