package chat.schildi.revenge.actions

internal data class SpeechInput(val text: String, val language: String, val maxFrames: Int)

// Han is shared with Chinese. A kanji-only label has no reliable language tag.
private const val JAPANESE = """[\p{IsHan}\p{IsHiragana}\p{IsKatakana}々〆〇〻ー゙゚゛゜ｰﾞﾟ]"""
private val japaneseRun = Regex("$JAPANESE+")
private val spokenCharacter = Regex("""(?!$JAPANESE)[\p{L}\p{Nd}]""")
private val emptyBrackets = Regex("""\([ \t]*\)|\[[ \t]*]|「[ \t]*」|『[ \t]*』|（[ \t]*）|【[ \t]*】""")
private val horizontalSpace = Regex("""[ \t　]+""")
private val beforePunctuation = Regex(""" +([,.!?;:])""")
private val japanesePunctuation = Regex("[「」『』【】（）・、。！？｡｢｣､･]+")

internal fun hasReadableSpeech(text: String): Boolean = spokenCharacter.containsMatchIn(text)

private val months = "January February March April May June July August September October November December".split(" ")
private val dayNames = ("first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth " +
    "thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth twentieth " +
    "twenty-first twenty-second twenty-third twenty-fourth twenty-fifth twenty-sixth twenty-seventh " +
    "twenty-eighth twenty-ninth thirtieth thirty-first").split(" ")
private val hours = "twelve one two three four five six seven eight nine ten eleven".split(" ")
private val wholeHour = Regex("""(?<![\w:])([01]?\d|2[0-3]):00(?![\w:]|\s*[ap]\.?(?:m|M)\b)""", RegexOption.IGNORE_CASE)
private val monthPattern = months.joinToString("|") { it.take(3) + "(?:" + it.drop(3) + ")?" }
private val datePattern = """\b($monthPattern)\.?\s+(0?[1-9]|[12]\d|3[01])\b"""
private val dateRange = Regex("""($datePattern)\s*[–—-]\s*($datePattern)""")
private val date = Regex(datePattern)

// Keep the original message intact. Replacing a run with a space keeps adjacent
// English words separate. Only mixed messages need calendar expansion here.
internal fun speechInput(body: String): SpeechInput {
    val text = body.trim()
    if (!japaneseRun.containsMatchIn(text)) return SpeechInput(text, "english", 2950)
    val cleaned = text.replace(japaneseRun, " ")
        .replace(emptyBrackets, " ")
        .replace(japanesePunctuation, " ")
        .replace(horizontalSpace, " ")
        .replace(beforePunctuation) { it.groupValues[1] }
        .trim()
    if (!hasReadableSpeech(cleaned)) return SpeechInput("", "english", 0)
    val expandedTime = wholeHour.replace(cleaned) {
        val hour = it.groupValues[1].toInt()
        hours[hour % 12] + if (hour < 12) " AM" else " PM"
    }
    val ranges = dateRange.replace(expandedTime) { it.groupValues[1] + " through " + it.groupValues[4] }
    val spoken = date.replace(ranges) {
        val month = months.first { name -> name.startsWith(it.groupValues[1]) }
        month + " " + dayNames[it.groupValues[2].toInt() - 1]
    }
    val frames = (spoken.length.coerceAtMost(740) * 4).coerceIn(150, 2950)
    return SpeechInput(spoken, "english", frames)
}
