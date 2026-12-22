package com.orderafk.sadetv.ui.tv

import com.orderafk.sadetv.ui.ChannelUi
import com.orderafk.sadetv.ui.searchChannels
import com.orderafk.sadetv.ui.tv.SearchKey.Backspace
import com.orderafk.sadetv.ui.tv.SearchKey.Clear
import com.orderafk.sadetv.ui.tv.SearchKey.Space
import com.orderafk.sadetv.ui.tv.SearchKey.Symbol
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchKeypadTest {
    @Test
    fun keypad_isSixColumnsOfLettersThenDigits_andARowOfWideKeys() {
        assertEquals(7, KEYPAD_ROWS.size)
        assertEquals(List(6) { 6 }, KEYPAD_ROWS.dropLast(1).map { it.size })
        assertEquals(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789",
            KEYPAD_ROWS.flatten().filterIsInstance<Symbol>().joinToString("") { it.char.toString() },
        )
        assertEquals(listOf(Space, Backspace, Clear), KEYPAD_ROWS.last())
    }

    @Test
    fun symbolsAreAppended_andBackspaceTakesTheLastOne() {
        assertEquals("TRT 1", type("TRT", Space, "1"))
        assertEquals("TR", type("TRT", Backspace))
        assertEquals("TRT", type("TRT", Space, Backspace))
        assertEquals("", type("T", Backspace, Backspace))
    }

    @Test
    fun clearEmptiesTheQuery() {
        assertEquals("", type("TRT", Space, "1", Clear))
        assertEquals("A", type("TRT", Clear, "A"))
    }

    @Test
    fun spaceIsIgnoredWhereNobodyCouldSeeIt() {
        assertEquals("", type(Space))
        assertEquals("A B", type("A", Space, Space, "B"))
    }

    @Test
    fun queryStopsGrowingAtTheLimit() {
        assertEquals("A".repeat(MAX_QUERY_LENGTH), type("A".repeat(MAX_QUERY_LENGTH + 5)))
        assertEquals("A".repeat(MAX_QUERY_LENGTH - 1), type("A".repeat(MAX_QUERY_LENGTH + 5), Backspace))
    }

    @Test
    fun resultsFollowEveryKey() {
        val channels = listOf("TRT 1", "TRT Çocuk", "Minika Çocuk", "Sözcü TV")
            .map { ChannelUi(it, it, null, null, null, isFavorite = false) }
        fun results(vararg keys: Any) = searchChannels(channels, type(*keys)).map { it.name }

        assertEquals(listOf("TRT 1", "TRT Çocuk"), results("TR"))
        assertEquals(listOf("TRT Çocuk"), results("TRTC"))
        assertEquals(listOf("TRT 1", "TRT Çocuk"), results("TRTC", Backspace))
        assertEquals(listOf("Sözcü TV"), results("TRTC", Clear, "SO"))
        assertEquals(channels.map { it.name }, results("TRTC", Clear))
    }

    /** Presses the keys one after the other; a string stands for its symbols. */
    private fun type(vararg keys: Any): String = keys
        .flatMap { if (it is String) it.map(::Symbol) else listOf(it as SearchKey) }
        .fold("", String::after)
}
