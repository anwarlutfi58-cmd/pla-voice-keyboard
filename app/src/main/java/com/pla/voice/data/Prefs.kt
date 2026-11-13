package com.pla.voice.data

import android.content.Context
import androidx.core.content.ContextCompat
import com.pla.voice.R

class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("pla_voicekb_prefs", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    var isSetupComplete: Boolean
        get() = sp.getBoolean("setup_complete", false)
        set(v) = sp.edit().putBoolean("setup_complete", v).apply()

    // TAMPILAN
    var keyColorResId: Int
        get() = sp.getInt("key_color", R.color.palette_1)
        set(v) = sp.edit().putInt("key_color", v).apply()
        
    var keyboardHeightDp: Int
        get() = sp.getInt("kb_h_dp", 380)
        set(v) = sp.edit().putInt("kb_h_dp", v.coerceIn(280, 520)).apply()

    var textSizeSp: Int
        get() = sp.getInt("text_size", 16)
        set(v) = sp.edit().putInt("text_size", v).apply()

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

    // SUARA & GETAR
    var soundEnabled: Boolean
        get() = sp.getBoolean("sound_enabled", true)
        set(v) = sp.edit().putBoolean("sound_enabled", v).apply()

    var soundVolume: Int // 0 - 100
        get() = sp.getInt("sound_volume", 50)
        set(v) = sp.edit().putInt("sound_volume", v.coerceIn(0, 100)).apply()

    var vibrate: Boolean
        get() = sp.getBoolean("vibrate", true)
        set(v) = sp.edit().putBoolean("vibrate", v).apply()

    var vibrateDurationMs: Int
        get() = sp.getInt("vibrate_duration", 15)
        set(v) = sp.edit().putInt("vibrate_duration", v).apply()

    // AKSESIBILITAS
    var twoFingerMode: Boolean
        get() = sp.getBoolean("two_finger_mode", false)
        set(v) = sp.edit().putBoolean("two_finger_mode", v).apply()

    var isHighSensitivity: Boolean
        get() = sp.getBoolean("high_sensitivity", true)
        set(v) = sp.edit().putBoolean("high_sensitivity", v).apply()

    var deleteMode: String
        get() = sp.getString("delete_mode", "char") ?: "char"
        set(v) = sp.edit().putString("delete_mode", v).apply()

    var hideMicTab: Boolean // Disembunyikan secara default untuk mencegah auto-focus CSR
        get() = sp.getBoolean("hide_mic_tab", false)
        set(v) = sp.edit().putBoolean("hide_mic_tab", v).apply()
        
    var hideEmojiTab: Boolean
        get() = sp.getBoolean("hide_emoji_tab", false)
        set(v) = sp.edit().putBoolean("hide_emoji_tab", v).apply()

    // CERDAS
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