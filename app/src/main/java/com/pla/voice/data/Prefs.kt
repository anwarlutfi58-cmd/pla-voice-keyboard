package com.pla.voice.data

import android.content.Context

class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("pla_voicekb_prefs", Context.MODE_PRIVATE)

    var showNumberRow: Boolean
        get() = sp.getBoolean("num_row", false)
        set(v) = sp.edit().putBoolean("num_row", v).apply()

    var keyboardHeightDp: Int
        get() = sp.getInt("kb_h_dp", 380)
        set(v) = sp.edit().putInt("kb_h_dp", v.coerceIn(280, 520)).apply()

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

    var vibrate: Boolean
        get() = sp.getBoolean("vibrate", true)
        set(v) = sp.edit().putBoolean("vibrate", v).apply()

    var uppercase: Boolean
        get() = sp.getBoolean("uppercase", false)
        set(v) = sp.edit().putBoolean("uppercase", v).apply()
}