package chat.schildi.revenge.actions

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechInputTest {
    @Test
    fun ordinaryEnglishIsUnchanged() {
        val text = "See you at 13:00 on Jan 4."
        assertEquals(SpeechInput(text, "english", 2950), speechInput(text))
    }

    @Test
    fun mixedCalendarTextSkipsKanjiAndExpandsRanges() {
        val speech = speechInput("Skip 13:00 出社 on Dec 29–Jan 1 and Jan 4. Jan 11 is normal.")
        assertEquals("english", speech.language)
        assertEquals(
            "Skip one PM on December twenty-ninth through January first and January fourth. " +
                "January eleventh is normal.",
            speech.text,
        )
    }

    @Test
    fun noJapaneseOnlyPlayback() {
        for (text in listOf("明日は出社します。", "出社", "「アプリ」", "ﾁｪｯｸ！", "𠮷野家")) {
            assertEquals(false, hasReadableSpeech(text))
            assertEquals("", speechInput(text).text)
        }
    }

    @Test
    fun englishWordsStaySeparateAndPunctuationSurvives() {
        assertEquals("before after.", speechInput("before出社after.").text)
        assertEquals("All done.", speechInput("All done (終わり).").text)
        assertEquals("at 1:00 PM or 12:00:00", speechInput("出社 at 1:00 PM or 12:00:00").text)
        assertEquals("First.\n Last.", speechInput("First.\n「こんにちは」Last.").text)
    }
}
