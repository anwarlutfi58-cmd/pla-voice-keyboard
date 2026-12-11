package com.pla.voice.data

import android.content.Context
import androidx.core.content.ContextCompat
import com.pla.voice.R
import org.json.JSONArray

class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("pla_voicekb_prefs", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    var isSetupComplete: Boolean
        get() = sp.getBoolean("setup_complete", false)
        set(v) = sp.edit().putBoolean("setup_complete", v).apply()

    var keyColorResId: Int
        get() = sp.getInt("key_color", R.color.palette_1)
        set(v) = sp.edit().putInt("key_color", v).apply()

    /** Tema warna keyboard terpilih (ronde 6). Bawaan "bawaan" = tampilan lama persis. */
    var keyTheme: String
        get() = sp.getString("key_theme", "bawaan") ?: "bawaan"
        set(v) = sp.edit().putString("key_theme", v).apply()

    /** Warna per tombol (ronde 7). Bawaan MATI: tampilan keyboard persis seperti sebelumnya. */
    var perKeyColors: Boolean
        get() = sp.getBoolean("per_key_colors", false)
        set(v) = sp.edit().putBoolean("per_key_colors", v).apply()

    /** Corak warna per tombol terpilih (ronde 7): pelangi / selang_seling / per_baris / acak_tetap. */
    var perKeyPattern: String
        get() = sp.getString("per_key_pattern", "pelangi") ?: "pelangi"
        set(v) = sp.edit().putString("per_key_pattern", v).apply()

    /** Sesuaikan warna dengan foto latar (tambahan ronde 7). Bawaan MATI; tanpa foto terpasang tidak berpengaruh apa-apa. */
    var matchPhotoColors: Boolean
        get() = sp.getBoolean("match_photo_colors", false)
        set(v) = sp.edit().putBoolean("match_photo_colors", v).apply()

    /** Cap berkas foto (waktu ubah : ukuran) yang warna turunannya tersimpan di bawah; foto ganti = cap berubah = hitung ulang. */
    var photoDerivedStamp: String
        get() = sp.getString("photo_derived_stamp", "") ?: ""
        set(v) = sp.edit().putString("photo_derived_stamp", v).apply()

    /** Warna tombol seragam turunan foto (ARGB). Hanya dibaca bila cap berkas cocok. */
    var photoKeyColor: Int
        get() = sp.getInt("photo_key_color", 0)
        set(v) = sp.edit().putInt("photo_key_color", v).apply()

    /** Warna scrim/panel turunan foto (ARGB). Hanya dibaca bila cap berkas cocok. */
    var photoPanelColor: Int
        get() = sp.getInt("photo_panel_color", 0)
        set(v) = sp.edit().putInt("photo_panel_color", v).apply()

    /** Keluarga 10 warna turunan foto untuk mode warna per tombol, disimpan sebagai daftar ARGB dipisah koma. */
    var photoFamilyColors: List<Int>
        get() = (sp.getString("photo_family_colors", "") ?: "").split(",").mapNotNull { it.trim().toIntOrNull() }
        set(v) = sp.edit().putString("photo_family_colors", v.joinToString(",")).apply()

    var heightPreset: String
        get() {
            val saved = sp.getString("height_preset", null)
            if (saved != null) return saved
            return when (sp.getInt("kb_h_dp", 480)) {
                in Int.MIN_VALUE..420 -> "small"
                in 580..Int.MAX_VALUE -> "large"
                else -> "medium"
            }
        }
        set(v) = sp.edit().putString("height_preset", v).apply()

    fun keyboardHeightPx(): Int {
        val dm = appContext.resources.displayMetrics
        val screenH = dm.heightPixels
        val ratio = when (heightPreset) {
            "small" -> 0.38f
            "large" -> 0.52f
            else -> 0.45f
        }
        // Tab bar dihitung eksplisit: tingginya 44dp hanya ditambahkan bila
        // tab bar memang ditampilkan. Bila disembunyikan, ruang itu kembali
        // ke area tombol — total keyboard tidak berubah.
        val tabPx = if (showTabBar) (44 * dm.density).toInt() else 0
        val px = (screenH * ratio).toInt() + tabPx
        val minPx = (300 * dm.density).toInt()
        val maxPx = (480 * dm.density).toInt()
        return px.coerceIn(minPx, maxPx)
    }

    var touchSensitivity: Int
        get() = sp.getInt("touch_sensitivity", 1)
        set(v) = sp.edit().putInt("touch_sensitivity", v.coerceIn(0, 2)).apply()

    var spaceAutoFix: Boolean
        get() = sp.getBoolean("space_autofix", true)
        set(v) = sp.edit().putBoolean("space_autofix", v).apply()

    var doubleTapTop: Boolean
        get() = sp.getBoolean("double_tap_top", true)
        set(v) = sp.edit().putBoolean("double_tap_top", v).apply()

    var translateTyping: Boolean
        get() = sp.getBoolean("translate_typing", false)
        set(v) = sp.edit().putBoolean("translate_typing", v).apply()

    /** Path foto latar keyboard pilihan pengguna (di penyimpanan privat aplikasi). */
    var keyboardBackgroundPath: String?
        get() = sp.getString("kb_bg_path", null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().apply {
            if (v.isNullOrBlank()) remove("kb_bg_path") else putString("kb_bg_path", v)
        }.apply()

    var soundStyle: String
        get() = sp.getString("sound_style", "default") ?: "default"
        set(v) = sp.edit().putString("sound_style", v).apply()

    // BARU: auto-kembali ke ABC setelah ketik simbol
    var autoReturnAbc: Boolean
        get() = sp.getBoolean("auto_return_abc", true)
        set(v) = sp.edit().putBoolean("auto_return_abc", v).apply()

    fun recentEmojis(): List<String> {
        return try {
            val arr = JSONArray(sp.getString("recent_emojis", "[]") ?: "[]")
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) { emptyList() }
    }

    fun addRecentEmoji(emoji: String) {
        val list = recentEmojis().toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        val arr = JSONArray()
        list.take(24).forEach { arr.put(it) }
        sp.edit().putString("recent_emojis", arr.toString()).apply()
    }

    var textSizeSp: Int
        get() = sp.getInt("text_size", 18)
        set(v) = sp.edit().putInt("text_size", v.coerceIn(12, 30)).apply()

    var showNumberRow: Boolean
        get() = sp.getBoolean("num_row", false)
        set(v) = sp.edit().putBoolean("num_row", v).apply()

    var showTabBar: Boolean
        get() = sp.getBoolean("show_tab_bar", true)
        set(v) = sp.edit().putBoolean("show_tab_bar", v).apply()

    var showEnterBtn: Boolean
        get() = sp.getBoolean("show_enter", true)
        set(v) = sp.edit().putBoolean("show_enter", v).apply()

    var showCommaDot: Boolean
        get() = sp.getBoolean("show_comma_dot", true)
        set(v) = sp.edit().putBoolean("show_comma_dot", v).apply()

    var soundEnabled: Boolean
        get() = sp.getBoolean("sound_enabled", true)
        set(v) = sp.edit().putBoolean("sound_enabled", v).apply()

    var soundVolume: Int
        get() = sp.getInt("sound_volume", 50)
        set(v) = sp.edit().putInt("sound_volume", v.coerceIn(0, 100)).apply()

    var vibrate: Boolean
        get() = sp.getBoolean("vibrate", true)
        set(v) = sp.edit().putBoolean("vibrate", v).apply()

    var vibrateDurationMs: Int
        get() = sp.getInt("vibrate_duration", 25)
        set(v) = sp.edit().putInt("vibrate_duration", v.coerceIn(5, 200)).apply()

    /**
     * Gaya getaran (ronde 17). Bawaan "klasik" = getaran satu ketuk
     * seperti sebelumnya (lamanya dari vibrateDurationMs). Gaya lain
     * adalah pola halus dari VibrationStyles — tidak ada yang kasar.
     */
    var vibrateStyle: String
        get() = sp.getString("vibrate_style", "klasik") ?: "klasik"
        set(v) = sp.edit().putString("vibrate_style", v).apply()

    /**
     * Mode terjemahan ketikan (ronde 17, pilihan pengguna):
     * "kata" = setiap kata diterjemahkan begitu selesai (di spasi);
     * "paragraf" = teks diterjemahkan SATU PARAGRAF penuh sekaligus
     * saat paragraf selesai (tombol enter, atau paragraf berakhir
     * tanda titik/seru/tanya lalu pengguna berhenti mengetik).
     * Bawaan "paragraf".
     */
    /**
     * Tanda baca otomatis KETIKAN (ronde 18). Bawaan MATI.
     * SENGAJA pref terpisah dari autoPunct lama: yang lama itu
     * saklar tanda baca untuk DIKTE suara (SmartTextProcessor di
     * halaman Suara Teks) — konteks berbeda, saklar berbeda, supaya
     * keduanya tidak saling menyalakan tanpa sepengetahuan pengguna.
     */
    var autoPunctTyping: Boolean
        get() = sp.getBoolean("auto_punct_typing", false)
        set(v) = sp.edit().putBoolean("auto_punct_typing", v).apply()

    /** Mode tanda baca otomatis: "kalimat" (Per Kalimat) / "paragraf" (Per Paragraf). */
    /**
     * Tanda seru otomatis untuk perintah TikTok (ronde 19, play
     * ditambahkan ronde 27): mengetik "req ...", "request ..." atau
     * "play ..." di awal baris pada kolom komentar TikTok menjadi
     * "!req ..."/"!play ..." secara otomatis. Bawaan MATI.
     */
    var autoBangReq: Boolean
        get() = sp.getBoolean("auto_bang_req", false)
        set(v) = sp.edit().putBoolean("auto_bang_req", v).apply()

    var autoPunctMode: String
        get() = sp.getString("auto_punct_mode", "kalimat") ?: "kalimat"
        set(v) = sp.edit().putString("auto_punct_mode", v).apply()

    var translateMode: String
        get() = sp.getString("translate_mode", "paragraf") ?: "paragraf"
        set(v) = sp.edit().putString("translate_mode", v).apply()

    /**
     * Mode Ketuk Dua Kali (ronde 9, MENGGANTIKAN Mode 2 Jari).
     * Kunci BARU "double_tap_mode", bawaan MATI: nilai saklar dua jari
     * lama tidak pernah memaksa mode ini aktif — pengguna harus
     * menyalakannya sendiri dari halaman Aksesibilitas. Bila aktif,
     * semua tombol keyboard bekerja dengan ketuk dua kali (ketukan
     * pertama memilih, ketukan kedua mengaktifkan).
     */
    var doubleTapMode: Boolean
        get() = sp.getBoolean("double_tap_mode", false)
        set(v) = sp.edit().putBoolean("double_tap_mode", v).apply()

    /**
     * Cakupan Mode Ketuk Dua Kali (RONDE 20, perintah Lutfi):
     * tombol-tombol di atas (tab dan pengalih panel) memakai SATU
     * sentuhan seperti mengetik; ketuk dua kali hanya berlaku bila
     * pengguna menyalakannya di pengaturan, dengan dua pilihan
     * cakupan:
     *   0 = MATI — semua tombol satu sentuhan (bawaan baru);
     *   1 = HANYA TOMBOL DI ATAS — tab/pengalih panel ketuk dua
     *       kali, tombol ketik tetap satu sentuhan;
     *   2 = SEMUA TOMBOL — seluruh keyboard ketuk dua kali
     *       (perilaku Mode Ketuk Dua Kali ronde 9).
     * Migrasi: nilai lama doubleTapMode yang menyala terbaca
     * sebagai cakupan 2 sampai pengguna memilih sendiri.
     */
    var doubleTapScope: Int
        get() = if (sp.contains("double_tap_scope")) sp.getInt("double_tap_scope", 0)
                else if (doubleTapMode) 2 else 0
        set(v) = sp.edit().putInt("double_tap_scope", v.coerceIn(0, 2)).apply()

    /**
     * RONDE 26: bukti PERMANEN bahwa sentuhan langsung (ACTION_DOWN)
     * pernah sampai ke tombol keyboard di HP ini. Sekali terbukti,
     * ketik jelajah (hover) tidak pernah menyala lagi dalam mode
     * Otomatis — hover hanya untuk HP yang sentuhannya benar-benar
     * dicegat pembaca layar. Lihat ExploreTypingPolicy.
     */
    var directTouchProven: Boolean
        get() = sp.getBoolean("direct_touch_proven", false)
        set(v) = sp.edit().putBoolean("direct_touch_proven", v).apply()

    /**
     * RONDE 26: pilihan ketik jelajah di pengaturan Aksesibilitas:
     * 0 = Otomatis (bawaan; mati permanen sesudah sentuh langsung
     * terbukti), 1 = Selalu aktif, 2 = Mati.
     */
    var exploreTypingMode: Int
        get() = sp.getInt("explore_typing_mode", 0)
        set(v) = sp.edit().putInt("explore_typing_mode", v.coerceIn(0, 2)).apply()

    /**
     * Baca Karakter Kata Sandi (ronde 14, perintah Lutfi). Bawaan
     * MENYALA — inilah yang diminta Lutfi: pada kolom kata sandi/PIN,
     * setiap karakter yang dipencet dibacakan oleh keyboard-nya saat
     * dipencet, karena karakter itu langsung hilang tertutup masking
     * kolom tujuan dan ia perlu memastikan apa yang baru saja masuk.
     * Hanya berlaku di kolom kata sandi/PIN; di kolom biasa tidak ada
     * bacaan karakter apa pun. Bisa dimatikan dari halaman
     * Aksesibilitas bila tidak diinginkan.
     */
    var readPasswordChars: Boolean
        get() = sp.getBoolean("read_password_chars", true)
        set(v) = sp.edit().putBoolean("read_password_chars", v).apply()

    var micSensitivity: Int
        get() = sp.getInt("mic_sensitivity", 1)
        set(v) = sp.edit().putInt("mic_sensitivity", v.coerceIn(0, 2)).apply()

    /** Cakupan hapus saat MENGETIK (tombol ⌫): "char"/"word"/
     *  "paragraph"/"all". Diatur dari pengaturan Aksesibilitas
     *  ("Aksi Tombol Hapus (⌫) saat mengetik"). */
    var deleteMode: String
        get() = sp.getString("delete_mode", "char") ?: "char"
        set(v) = sp.edit().putString("delete_mode", v).apply()

    /**
     * RONDE 25 (perintah Lutfi, 12 Des 2026): cakupan hapus panel
     * suara-ke-teks, TERPISAH dari [deleteMode] — mengganti cakupan
     * di panel suara tidak mengubah hapus saat mengetik, dan
     * sebaliknya. Selama belum pernah diatur sendiri, nilainya
     * mengikuti [deleteMode] yang tersimpan (lihat [DeleteScopes])
     * supaya perilaku tidak berubah mendadak sesudah update.
     */
    var voiceDeleteMode: String
        get() = DeleteScopes.resolveVoiceDeleteMode(sp.getString("voice_delete_mode", null), deleteMode)
        set(v) = sp.edit().putString("voice_delete_mode", v).apply()

    var hideMicTab: Boolean
        get() = sp.getBoolean("hide_mic_tab", false)
        set(v) = sp.edit().putBoolean("hide_mic_tab", v).apply()

    var hideEmojiTab: Boolean
        get() = sp.getBoolean("hide_emoji_tab", false)
        set(v) = sp.edit().putBoolean("hide_emoji_tab", v).apply()

    var autoEmoji: Boolean
        get() = sp.getBoolean("auto_emoji", true)
        set(v) = sp.edit().putBoolean("auto_emoji", v).apply()

    var autoPunct: Boolean
        get() = sp.getBoolean("auto_punct", true)
        set(v) = sp.edit().putBoolean("auto_punct", v).apply()

    var translate: Boolean
        get() = sp.getBoolean("translate", false)
        set(v) = sp.edit().putBoolean("translate", v).apply()

    var sourceLang: String
        get() = sp.getString("src_lang", "id") ?: "id"
        set(v) = sp.edit().putString("src_lang", v).apply()

    var targetLang: String
        get() = sp.getString("tgt_lang", "en") ?: "en"
        set(v) = sp.edit().putString("tgt_lang", v).apply()

    var uppercase: Boolean
        get() = sp.getBoolean("uppercase", false)
        set(v) = sp.edit().putBoolean("uppercase", v).apply()

    fun getKeyColorInt(): Int = ContextCompat.getColor(appContext, keyColorResId)
}