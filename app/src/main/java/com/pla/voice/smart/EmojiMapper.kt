package com.pla.voice.smart

object EmojiMapper {

    /** Frasa multi-kata: selalu diganti inline. */
    private val phrases: Map<String, String> = mapOf(
        "tertawa terbahak-bahak" to "😂",
        "tertawa terpingkal-pingkal" to "😂",
        "tertawa keras" to "😂",
        "menangis tersedu-sedu" to "😭",
        "sedih sekali" to "😭",
        "marah sekali" to "🤬",
        "sangat marah" to "🤬",
        "sangat senang" to "😆",
        "senang sekali" to "😆",
        "sangat sedih" to "😭",
        "sangat bahagia" to "🥳",
        "jatuh cinta" to "😍",
        "tepuk tangan" to "👏",
        "acungkan jempol" to "👍",
        "angkat jempol" to "👍",
        "sangat bagus" to "💯",
        "sangat keren" to "🔥",
        "baik sekali" to "👍",
        "terima kasih banyak" to "🙏",
        "selamat pagi" to "🌅",
        "selamat malam" to "🌙"
    )

    /** Emosi kuat: diganti hanya jika jadi kata terakhir atau berdiri sendiri. */
    private val strongEmotions: Map<String, String> = mapOf(
        "tertawa" to "😄",
        "ketawa" to "😄",
        "ngakak" to "😂",
        "menangis" to "😢",
        "nangis" to "😢",
        "marah" to "😠",
        "kesal" to "😤",
        "kaget" to "😲",
        "terkejut" to "😲",
        "malu" to "😳",
        "ngantuk" to "😴",
        "mengantuk" to "😴",
        "capek" to "😩",
        "lelah" to "😩",
        "letih" to "😩",
        "sedih" to "😢",
        "senang" to "😊",
        "bahagia" to "😊",
        "gembira" to "😊",
        "bingung" to "😕"
    )

    /** Kata lemah: hanya diganti kalau seluruh ucapan = kata ini. */
    private val standalone: Map<String, String> = mapOf(
        "suka" to "👍",
        "bagus" to "👍",
        "mantap" to "👍",
        "keren" to "🔥",
        "oke" to "👌",
        "ok" to "👌",
        "cinta" to "❤️",
        "sayang" to "❤️",
        "hore" to "🥳",
        "horee" to "🥳"
    )

    fun apply(input: String): String {
        var result = input.trim()
        if (result.isEmpty()) return result

        // 1) Standalone check dulu (paling ketat)
        standalone[result.lowercase()]?.let { return it }

        // 2) Frasa multi-kata (longest-first agar tidak salah potong)
        val sortedPhrases = phrases.entries.sortedByDescending { it.key.length }
        for ((phrase, emoji) in sortedPhrases) {
            val regex = Regex("\\b${Regex.escape(phrase)}\\b", RegexOption.IGNORE_CASE)
            result = regex.replace(result, emoji)
        }

        // 3) Emosi kuat hanya jika jadi kata terakhir
        val trailingRegex = Regex("(\\S+)([\\s.,!?]*)$")
        val match = trailingRegex.find(result)
        if (match != null) {
            val lastWord = match.groupValues[1].lowercase()
            val tail = match.groupValues[2]
            val emoji = strongEmotions[lastWord]
            if (emoji != null) {
                val prefix = result.substring(0, match.range.first)
                // tail dibuang karena emoji sudah mewakili tanda baca
                result = prefix + emoji
            }
        }

        return result.trim()
    }
}