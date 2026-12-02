package com.pla.voice.ime

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.pla.voice.data.StickerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * RONDE 11: pengiriman stiker sebagai GAMBAR.
 *
 * Stiker dirender di perangkat dari karakter emoji menjadi PNG
 * 512x512 berlatar transparan, disimpan di cache pribadi aplikasi
 * (cacheDir/stickers) — tanpa aset luar dan tanpa unduhan. Berkas
 * dibagikan ke aplikasi tujuan lewat FileProvider aplikasi sendiri
 * dan dikirim dengan commitContent (InputConnectionCompat) beserta
 * izin baca URI sesaat untuk aplikasi tujuan.
 *
 * PERILAKU CADANGAN: bila aplikasi tujuan tidak menyatakan menerima
 * gambar dari keyboard (daftar MIME EditorInfo tidak memuat
 * image/png atau pola image wildcard), atau commitContent ditolak, stiker
 * dimasukkan sebagai karakter emoji biasa (teks) — tidak pernah
 * gagal diam.
 */
object StickerSender {

    enum class Result { IMAGE, TEXT }

    private const val SIZE = 512

    suspend fun send(
        context: Context,
        ic: InputConnection,
        editorInfo: EditorInfo?,
        sticker: StickerRepository.Sticker
    ): Result {
        if (editorInfo != null && supportsImage(editorInfo)) {
            val file = withContext(Dispatchers.Default) { renderIfNeeded(context, sticker) }
            if (file != null) {
                val sent = try {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                    val info = InputContentInfoCompat(
                        uri,
                        ClipDescription("Stiker ${sticker.name}", arrayOf("image/png")),
                        null
                    )
                    InputConnectionCompat.commitContent(
                        ic, editorInfo, info,
                        InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null
                    )
                } catch (_: Exception) {
                    false
                }
                if (sent) return Result.IMAGE
            }
        }
        // Cadangan: sisipkan karakter emoji sebagai teks.
        ic.commitText(sticker.emoji, 1)
        return Result.TEXT
    }

    private fun supportsImage(editorInfo: EditorInfo): Boolean =
        EditorInfoCompat.getContentMimeTypes(editorInfo).any {
            it.equals("image/png", ignoreCase = true) ||
                it.equals("image/*", ignoreCase = true) ||
                it.equals("*/*", ignoreCase = true)
        }

    /** Render PNG stiker ke cache pribadi aplikasi bila belum ada. Berjalan di thread latar. */
    private fun renderIfNeeded(context: Context, sticker: StickerRepository.Sticker): File? {
        return try {
            val dir = File(context.cacheDir, "stickers").apply { mkdirs() }
            val file = File(dir, sticker.id + ".png")
            if (file.exists() && file.length() > 0) return file
            val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 400f
                    textAlign = Paint.Align.CENTER
                }
                val fm = paint.fontMetrics
                val y = SIZE / 2f - (fm.ascent + fm.descent) / 2f
                canvas.drawText(sticker.emoji, SIZE / 2f, y, paint)
                FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            } finally {
                bmp.recycle()
            }
            if (file.length() > 0) file else null
        } catch (_: Exception) {
            null
        }
    }
}
