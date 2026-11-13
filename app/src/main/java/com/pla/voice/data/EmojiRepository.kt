package com.pla.voice.data

object EmojiRepository {

    val faces = listOf(
        "😀","😃","😄","😁","😆","😅","😂","🤣","😊","😇",
        "🙂","🙃","😉","😌","😍","🥰","😘","😗","😙","😚",
        "😋","😛","😝","😜","🤪","🤨","🧐","🤓","😎","🤩",
        "🥳","😏","😒","😞","😔","😟","😕","🙁","☹️","😣",
        "😖","😫","😩","🥺","😢","😭","😤","😠","😡","🤬",
        "🤯","😳","🥵","🥶","😱","😨","😰","😥","😓","🤗",
        "🤔","🤭","🤫","🤥","😶","😐","😑","😬","🙄","😯",
        "😦","😧","😮","😲","🥱","😴","🤤","😪","😵","🤐"
    )

    val hands = listOf(
        "👍","👎","👌","✌️","🤞","🤟","🤘","🤙","👈","👉",
        "👆","👇","☝️","👋","🤚","🖐️","🖖","👏","🙌","🤲",
        "🙏","💪","👀","👁️","👄","👅","👂","👃"
    )

    val hearts = listOf(
        "❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔",
        "❣️","💕","💞","💓","💗","💖","💘","💝"
    )

    val symbols = listOf(
        "✅","❌","⭐","🌟","✨","🔥","⚡","💯","🎉","🎊",
        "🎁","🎈","🎂","🎵","🎶","🔔","💡","📌","📍","🚀"
    )

    val all: List<String> = faces + hands + hearts + symbols

    fun describe(emoji: String): String = descriptors[emoji] ?: "Emoji $emoji"

    private val descriptors: Map<String, String> = mapOf(
        "😀" to "Wajah gembira",
        "😂" to "Wajah tertawa terbahak",
        "🤣" to "Tertawa berguling",
        "😊" to "Tersenyum manis",
        "😍" to "Mata hati",
        "🥰" to "Wajah penuh cinta",
        "😘" to "Ciuman",
        "😭" to "Menangis keras",
        "😢" to "Menangis",
        "😡" to "Marah",
        "🤬" to "Sangat marah",
        "😱" to "Ketakutan",
        "😴" to "Mengantuk",
        "👍" to "Jempol ke atas",
        "👎" to "Jempol ke bawah",
        "👏" to "Tepuk tangan",
        "🙏" to "Melipat tangan",
        "💪" to "Otot kuat",
        "❤️" to "Hati merah",
        "💔" to "Hati patah",
        "🔥" to "Api",
        "💯" to "Seratus",
        "🎉" to "Pesta"
    )
}