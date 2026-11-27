package com.pla.voice.smart

object SymbolPages {

    // Halaman 1: simbol umum (seperti ?123 di keyboard HP)
    val page1 = listOf(
        listOf("1","2","3","4","5","6","7","8","9","0"),
        listOf("@","#","$","_","&","-","+","(",")","/"),
        listOf("*","\"","'",":",";","!","?")
    )

    // Halaman 2: simbol lanjutan ala komputer (ketuk =\< dari halaman 1)
    val page2 = listOf(
        listOf("~","`","|","•","√","π","÷","×","¶","∆"),
        listOf("£","¢","€","¥","^","°","=","{","}","\\"),
        listOf("%","©","®","™","✓","[","]")
    )

    // Halaman 3: simbol ekstra — makin lengkap makin bagus
    val page3 = listOf(
        listOf("§","µ","†","‡","‰","‹","›","«","»","…"),
        listOf("±","≤","≥","≠","≈","∞","∑","∏","∫","Ω"),
        listOf("←","↑","→","↓","♦","♣","♠","♥")
    )

    fun labelFor(nextPage: Int): String = when (nextPage) {
        2 -> "=\\<"
        3 -> "?123"
        else -> "ABC"
    }
}