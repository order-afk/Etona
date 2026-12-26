package com.orderafk.sadetv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelSearchTest {
    private val channels = listOf(
        "TRT 1", "ATV", "Show TV", "Kanal D", "NOW", "TV8", "Kanal 7", "360 TV", "NTV", "TRT Haber",
        "Habertürk", "Sözcü TV", "A Haber", "TV100", "TRT Çocuk", "Minika Çocuk", "MİNİKA GO", "Işık TV",
        "Ülke TV", "Doğa & Yaşam",
    ).map(::channel)

    @Test
    fun turkishLettersMatchTheirPlainForm_bothWays() {
        assertEquals(listOf("Sözcü TV"), search("sozcu"))
        assertEquals(listOf("Sözcü TV"), search("SÖZCÜ"))
        assertEquals(listOf("TRT Çocuk", "Minika Çocuk"), search("cocuk"))
        assertEquals(listOf("Ülke TV"), search("ulke"))
        assertEquals(listOf("Doğa & Yaşam"), search("doga"))
        assertEquals(listOf("Doğa & Yaşam"), search("yasam"))
        assertEquals("a Turkish letter finds a plain name too", listOf("NOW"), search("nöw"))
    }

    @Test
    fun allFourTurkishIsAreTheSameLetter() {
        for (query in listOf("minika", "MINIKA", "MİNİKA", "mınıka")) {
            assertEquals(query, listOf("Minika Çocuk", "MİNİKA GO"), search(query))
        }
        for (query in listOf("isik", "ISIK", "İŞİK", "ışık")) {
            assertEquals(query, listOf("Işık TV"), search(query))
        }
    }

    @Test
    fun lettersWithSeparateAccentsMatchToo() {
        // External playlists may spell "ö" as "o" followed by a combining mark.
        assertEquals("sozcu", searchKey("So\u0308zcu\u0308"))
        assertEquals("i", searchKey("I\u0307"))
    }

    @Test
    fun digits() {
        assertEquals(listOf("360 TV"), search("360"))
        assertEquals(listOf("360 TV"), search("36"))
        assertEquals(listOf("Kanal 7"), search("7"))
        assertEquals(listOf("TRT 1", "TV100"), search("1"))
    }

    @Test
    fun namesThatStartWithTheQueryComeFirst_eachGroupInListOrder() {
        assertEquals(listOf("Habertürk", "TRT Haber", "A Haber"), search("haber"))
        assertEquals(listOf("TV8", "TV100", "ATV", "Show TV", "360 TV"), search("tv").take(5))
    }

    @Test
    fun spacesAndPunctuationNeedNotBeTyped() {
        assertEquals(listOf("TRT 1"), search("trt1"))
        assertEquals(listOf("TV8"), search("tv 8"))
        assertEquals(listOf("Doğa & Yaşam"), search("doga yasam"))
    }

    @Test
    fun aliases_matchLikeNamesButComeAfterThem() {
        val channels = listOf(
            channel("NOW").copy(aliases("FOX TV", "Fox Türkiye")),
            channel("A Fox"),
            channel("Fox Spor"),
            channel("Habertürk").copy(aliases("HT")),
        )
        fun search(query: String) = searchChannels(channels, query).map { it.name }
        assertEquals(listOf("Fox Spor", "A Fox", "NOW"), search("fox"))
        assertEquals(listOf("NOW"), search("FOX-turkiye"))
        assertEquals(listOf("NOW"), search("foxtv"))
        assertEquals("an alias never joins with the next one", emptyList<String>(), search("tvfox"))
        assertEquals("found once, by its name", listOf("NOW"), search("now"))
    }

    @Test
    fun blankQueryFindsEverything_unknownNameNothing() {
        assertEquals(channels.map { it.name }, search(""))
        assertEquals(channels.map { it.name }, search("  "))
        assertEquals(emptyList<String>(), search("xyz"))
    }

    private fun search(query: String) = searchChannels(channels, query).map { it.name }

    private fun aliases(vararg names: String) = names.map(::searchKey)

    private fun ChannelUi.copy(aliasKeys: List<String>) = copy(id = id, aliasKeys = aliasKeys)

    private fun channel(name: String) = ChannelUi(name, name, null, null, null, isFavorite = false)
}
