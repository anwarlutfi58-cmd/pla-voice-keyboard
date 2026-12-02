package com.pla.voice.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * RONDE 5: mesin terjemahan diganti menjadi LOKAL (di perangkat) dengan
 * ML Kit Translate. Terjemahan online (endpoint gtx) gagal terus di HP
 * Lutfi dengan NetworkError padahal Wi-Fi lancar — koneksi ke server
 * gratis itu yang putus di tengah jalan. Dengan mesin lokal, tidak ada
 * jaringan sama sekali saat menerjemahkan.
 *
 * Syarat Lutfi: pilihan bahasa harus BANYAK seperti versi online, dan
 * pengguna SENDIRI yang mengunduh paket bahasanya. Karena itu:
 * - [languages] dibangun dari SELURUH bahasa yang didukung ML Kit
 *   ([TranslateLanguage.getAllLanguages], 50+ bahasa), bukan daftar
 *   ringkas buatan sendiri.
 * - Tidak ada model yang dibundel atau diunduh diam-diam. Model pasangan
 *   bahasa hanya diunduh dari tombol eksplisit "Unduh Paket Bahasa Ini"
 *   di pengaturan ([downloadModel]), dan bisa dihapus dari tombol
 *   "Hapus Paket Bahasa Ini" ([deleteModel]).
 */
object TranslationManager {

    /** Nama tampilan bahasa (Indonesia bila wajar, jika tidak nama resminya). */
    private val languageNames: Map<String, String> = mapOf(
        "af" to "Afrikaans",
        "sq" to "Albania",
        "ar" to "Arab",
        "be" to "Belarusia",
        "bg" to "Bulgaria",
        "bn" to "Bengali",
        "ca" to "Katalan",
        "zh" to "Tionghoa",
        "hr" to "Kroasia",
        "cs" to "Ceko",
        "da" to "Denmark",
        "nl" to "Belanda",
        "en" to "Inggris",
        "eo" to "Esperanto",
        "et" to "Estonia",
        "fi" to "Finlandia",
        "fr" to "Prancis",
        "gl" to "Galisia",
        "ka" to "Georgia",
        "de" to "Jerman",
        "el" to "Yunani",
        "gu" to "Gujarati",
        "ht" to "Kreol Haiti",
        "he" to "Ibrani",
        "hi" to "Hindi",
        "hu" to "Hungaria",
        "is" to "Islandia",
        "id" to "Indonesia",
        "ga" to "Irlandia",
        "it" to "Italia",
        "ja" to "Jepang",
        "kn" to "Kannada",
        "ko" to "Korea",
        "lt" to "Lituania",
        "lv" to "Latvia",
        "mk" to "Makedonia",
        "ms" to "Melayu",
        "mt" to "Malta",
        "mr" to "Marathi",
        "no" to "Norwegia",
        "fa" to "Persia",
        "pl" to "Polandia",
        "pt" to "Portugis",
        "ro" to "Rumania",
        "ru" to "Rusia",
        "sk" to "Slowakia",
        "sl" to "Slovenia",
        "es" to "Spanyol",
        "sv" to "Swedia",
        "sw" to "Swahili",
        "tl" to "Tagalog",
        "ta" to "Tamil",
        "te" to "Telugu",
        "th" to "Thailand",
        "tr" to "Turki",
        "uk" to "Ukraina",
        "ur" to "Urdu",
        "vi" to "Vietnam",
        "cy" to "Wales"
    )

    /**
     * Daftar (kode, nama) untuk pemilih bahasa: SELURUH bahasa ML Kit.
     * "id" dan "en" disematkan di depan (bawaan aplikasi), sisanya
     * menurut abjad nama tampilannya.
     */
    val languages: List<Pair<String, String>> = run {
        val all = TranslateLanguage.getAllLanguages()
            .map { code -> code to (languageNames[code] ?: code) }
        val pinned = listOf("id", "en").mapNotNull { code -> all.firstOrNull { it.first == code } }
        val rest = all.filter { it.first != "id" && it.first != "en" }.sortedBy { it.second }
        pinned + rest
    }

    private val supportedCodes: Set<String> = languages.map { it.first }.toSet()

    /**
     * Petakan kode bahasa tersimpan ke bahasa ML Kit. Nilai preferensi
     * lama yang tidak didukung ML Kit dikembalikan dengan aman ke
     * [fallback] — tidak boleh crash.
     */
    fun normalizeLang(code: String?, fallback: String): String =
        if (code != null && code in supportedCodes) code else fallback

    /**
     * Hasil terjemahan yang MEMBEDAKAN penyebab gagal, dipakai tombol
     * "Uji Terjemahan" di pengaturan. Jalur ketikan tetap diam total
     * (aturan ronde 4) apa pun hasilnya.
     */
    sealed class TranslateResult {
        data class Success(val text: String) : TranslateResult()
        object SameLanguage : TranslateResult()
        /** Paket bahasa pasangan ini belum diunduh pengguna. */
        object ModelNotDownloaded : TranslateResult()
        /** Kegagalan lokal lain (mesin ML Kit), dengan pesan ringkas. */
        data class LocalError(val message: String?) : TranslateResult()
    }

    /** Hasil unduh/hapus paket bahasa untuk pengumuman di pengaturan. */
    sealed class ModelResult {
        object Success : ModelResult()
        object SameLanguage : ModelResult()
        data class Error(val message: String?) : ModelResult()
    }

    private val clients = ConcurrentHashMap<String, Translator>()

    private fun clientFor(sourceLang: String, targetLang: String): Translator {
        val key = "$sourceLang>$targetLang"
        return clients.getOrPut(key) {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(sourceLang)
                .setTargetLanguage(targetLang)
                .build()
            Translation.getClient(options)
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
    }

    /** Kode bahasa yang modelnya SUDAH terunduh di perangkat ini. */
    private suspend fun downloadedLanguageCodes(): Set<String> {
        val models = RemoteModelManager.getInstance()
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .awaitResult()
        return models.map { it.language }.toSet()
    }

    /** True bila model bahasa sumber DAN tujuan pasangan ini sudah terunduh. */
    suspend fun isModelDownloaded(sourceLang: String, targetLang: String): Boolean {
        val source = normalizeLang(sourceLang, "id")
        val target = normalizeLang(targetLang, "en")
        if (source == target) return true
        return try {
            val downloaded = downloadedLanguageCodes()
            source in downloaded && target in downloaded
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Unduh model pasangan bahasa terpilih. HANYA dipanggil dari tombol
     * eksplisit di pengaturan — tidak pernah otomatis/diam-diam.
     */
    suspend fun downloadModel(sourceLang: String, targetLang: String): ModelResult =
        withContext(Dispatchers.IO) {
            val source = normalizeLang(sourceLang, "id")
            val target = normalizeLang(targetLang, "en")
            if (source == target) return@withContext ModelResult.SameLanguage
            try {
                val conditions = DownloadConditions.Builder().build()
                clientFor(source, target).downloadModelIfNeeded(conditions).awaitResult()
                ModelResult.Success
            } catch (e: Exception) {
                ModelResult.Error(e.message)
            }
        }

    /** Hapus model bahasa sumber dan tujuan pasangan terpilih dari perangkat. */
    suspend fun deleteModel(sourceLang: String, targetLang: String): ModelResult =
        withContext(Dispatchers.IO) {
            val source = normalizeLang(sourceLang, "id")
            val target = normalizeLang(targetLang, "en")
            if (source == target) return@withContext ModelResult.SameLanguage
            try {
                val manager = RemoteModelManager.getInstance()
                manager.deleteDownloadedModel(TranslateRemoteModel.Builder(source).build()).awaitResult()
                manager.deleteDownloadedModel(TranslateRemoteModel.Builder(target).build()).awaitResult()
                ModelResult.Success
            } catch (e: Exception) {
                ModelResult.Error(e.message)
            }
        }

    suspend fun translateDetailed(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslateResult = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext TranslateResult.LocalError(null)
        val source = normalizeLang(sourceLang, "id")
        val target = normalizeLang(targetLang, "en")
        if (source == target) return@withContext TranslateResult.SameLanguage
        if (!isModelDownloaded(source, target)) return@withContext TranslateResult.ModelNotDownloaded
        try {
            val out = clientFor(source, target).translate(text).awaitResult()
            if (out.isBlank()) TranslateResult.LocalError(null) else TranslateResult.Success(out)
        } catch (e: Exception) {
            // Jaring pengaman: bila pemeriksaan di atas terlewat dan ML Kit
            // sendiri yang menolak karena model belum ada, laporkan apa
            // adanya sebagai ModelNotDownloaded, bukan error generik.
            val msg = e.message ?: ""
            if (msg.contains("not downloaded", ignoreCase = true) ||
                msg.contains("no model", ignoreCase = true)
            ) {
                TranslateResult.ModelNotDownloaded
            } else {
                TranslateResult.LocalError(e.message)
            }
        }
    }

    /**
     * Pembungkus lama: teks hasil terjemahan atau null. Dipakai jalur
     * terjemahan hasil SUARA — perilaku luarnya tidak berubah (teks atau
     * null), hanya mesinnya kini lokal. Bila model belum diunduh hasilnya
     * null, sama seperti kegagalan biasa sebelumnya.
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
        clients.values.forEach { try { it.close() } catch (_: Exception) {} }
        clients.clear()
    }
}
