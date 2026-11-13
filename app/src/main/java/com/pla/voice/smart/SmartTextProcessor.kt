package com.pla.voice.smart

data class ProcessedText(
    val text: String,
    val isQuestion: Boolean
)

object SmartTextProcessor {

    private val questionWords = setOf(
        "apa","apakah","siapa","siapakah",
        "kapan","kapankah","dimana","di mana","kemana","ke mana",
        "mengapa","kenapa","bagaimana","gimana",
        "berapa","berapakah","yang mana","mana",
        "what","who","when","where","why","how","which","whose"
    )

    private val tailTags = listOf("kan","ya","kah","dong","sih")

    private val exclamationStarters = setOf(
        "wow","astaga","waduh","hore","horee","asik","asyik"
    )

    fun process(
        raw: String,
        emojiEnabled: Boolean = true,
        punctEnabled: Boolean = true
    ): ProcessedText {
        var text = raw.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return ProcessedText("", false)

        if (emojiEnabled) text = EmojiMapper.apply(text)
        if (text.isEmpty()) return ProcessedText("", false)

        val lower = text.lowercase()
        val words = lower.split(' ')
        val firstWord = words.firstOrNull().orEmpty()
        val lastWord = words.lastOrNull().orEmpty()

        val isQuestion = isQuestion(lower, firstWord, lastWord)

        if (!punctEnabled) return ProcessedText(text, isQuestion)

        val lastChar = text.last()
        if (!lastChar.isLetterOrDigit()) return ProcessedText(text, isQuestion)
        if (lastChar in ".,!?;:") return ProcessedText(text, isQuestion)

        val excited = firstWord in exclamationStarters ||
                tailTags.any { lower.endsWith(" $it") || firstWord == it }

        val finalText = when {
            isQuestion -> "$text?"
            excited -> "$text!"
            else -> "$text."
        }
        return ProcessedText(finalText, isQuestion)
    }

    private fun isQuestion(lower: String, firstWord: String, lastWord: String): Boolean {
        if (firstWord in questionWords) return true
        if (lastWord in tailTags) return true
        questionWords.forEach { qw ->
            if (qw.contains(' ') && lower.startsWith("$qw ")) return true
        }
        return questionWords.any { qw ->
            Regex("\\b${Regex.escape(qw)}\\b").containsMatchIn(lower)
        }
    }
}