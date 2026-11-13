package com.pla.voice.smart

data class ProcessedText(
    val text: String,
    val isQuestion: Boolean
)

object SmartTextProcessor {

    private val questionWords = setOf(
        "apa", "apakah", "siapa", "siapakah",
        "kapan", "kapankah", "dimana", "di mana", "kemana", "ke mana",
        "mengapa", "kenapa", "bagaimana", "gimana",
        "berapa", "berapakah", "yang mana", "mana",
        "what", "who", "when", "where", "why", "how", "which", "whose"
    )

    private val tailTags = listOf("kan", "ya", "kah", "dong", "sih")

    private val exclamationStarters = setOf(
        "wow", "astaga", "waduh", "hore", "horee", "asik", "asyik"
    )

    fun process(raw: String, emojiEnabled: Boolean = true): ProcessedText {
        var text = raw.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return ProcessedText("", false)

        if (emojiEnabled) text = EmojiMapper.apply(text)

        val lower = text.lowercase()
        val words = lower.split(' ')
        val firstWord = words.firstOrNull().orEmpty()
        val lastWord = words.lastOrNull().orEmpty()

        val isQuestion = isQuestion(lower, firstWord, lastWord)

        // Jika hasil akhir berupa emoji/non-alfanumerik → tidak perlu tanda baca
        val lastChar = text.last()
        if (!lastChar.isLetterOrDigit()) {
            return ProcessedText(text, isQuestion)
        }

        // Jika sudah ada tanda baca akhir, biarkan
        if (lastChar in ".,!?;:") {
            return ProcessedText(text, isQuestion)
        }

        val endsWithExclamation = firstWord in exclamationStarters ||
                tailTags.any { lower.endsWith(" $it") || firstWord == it }

        val finalText = when {
            isQuestion -> "$text?"
            endsWithExclamation -> "$text!"
            else -> "$text."
        }
        return ProcessedText(finalText, isQuestion)
    }

    private fun isQuestion(lower: String, firstWord: String, lastWord: String): Boolean {
        if (firstWord in questionWords) return true
        if (lastWord in tailTags) return true

        // Cek frasa dua kata di awal
        questionWords.forEach { qw ->
            if (qw.contains(' ') && lower.startsWith("$qw ")) return true
        }

        // Cek kata kunci tanya muncul di tengah/akhir kalimat
        return questionWords.any { qw ->
            val regex = Regex("\\b${Regex.escape(qw)}\\b")
            regex.containsMatchIn(lower)
        }
    }
}