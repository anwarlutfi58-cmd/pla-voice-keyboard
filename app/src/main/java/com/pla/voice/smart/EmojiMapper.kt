package com.pla.voice.smart

object EmojiMapper {

    private val phrases: Map<String, String> = mapOf(
        "tertawa terbahak-bahak" to "😂",
        "tertawa terbahak bahak" to "😂",
        "tertawa terpingkal-pingkal" to "😂",
        "tertawa terpingkal pingkal" to "😂",
        "tertawa keras" to "😂",
        "menangis tersedu-sedu" to "😭",
        "menangis tersedu sedu" to "😭",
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
        "terima kasih banyak" to "🙏"
    )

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

        // Normalisasi: buang tanda hubung agar "terbahak-bahak" == "terbahak bahak"
        val normalized = result.lowercase().replace("-", " ")
        standalone[normalized]?.let { return it }

        val sorted = phrases.entries.sortedByDescending { it.key.length }
        for ((phrase, emoji) in sorted) {
            val re = Regex("\\b${Regex.escape(phrase)}\\b", RegexOption.IGNORE_CASE)
            result = re.replace(result, emoji)
        }

        val trailing = Regex("(\\S+)([\\s.,!?]*)$")
        val m = trailing.find(result)
        if (m != null) {
            val lastWord = m.groupValues[1].lowercase()
            strongEmotions[lastWord]?.let { emoji ->
                result = result.substring(0, m.range.first) + emoji
            }
        }
        return result.trim()
    }
}