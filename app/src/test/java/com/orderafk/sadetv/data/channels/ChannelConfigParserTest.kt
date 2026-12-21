package com.orderafk.sadetv.data.channels

import java.io.File
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelConfigParserTest {

    @Test
    fun bundledAsset_hasTheSpecifiedChannelsInOrder() {
        // Unit tests run with the module directory as working directory.
        val text = File("src/main/assets/default_channels.json").readText()
        val config = ChannelConfigParser.parse(text)

        val expected = mapOf(
            "ulusal" to listOf(
                "TRT 1", "ATV", "Show TV", "Kanal D", "Star TV", "NOW", "TV8", "Kanal 7",
                "360 TV", "Beyaz TV", "Teve2",
            ),
            "haber" to listOf(
                "NTV", "TRT Haber", "CNN Türk", "Habertürk", "Halk TV", "Sözcü TV", "A Haber", "TV100",
            ),
            "belgesel" to listOf("TLC", "DMAX", "TRT Belgesel", "TRT 2", "TRT Müzik"),
            "cocuk" to listOf("TRT Çocuk", "Minika Çocuk", "MinikaGO"),
        )
        assertEquals(expected.keys.toList(), config.categories.map { it.id })
        assertEquals(expected, config.channels.groupBy({ it.categoryId }, { it.name }))
        assertEquals((1..27).toList(), config.channels.map { it.order })
        assertEquals(27, config.activeEpgIds().size)

        val firstFavorite = config.channels.first { it.isDefaultFavorite }
        assertEquals("TRT 1", firstFavorite.name)
        assertEquals(1, firstFavorite.order)
        assertTrue(config.channels.all { it.streams.isNotEmpty() })
    }

    @Test
    fun streams_keepOrderAndHeadersAndSkipPlaceholders() {
        val channel = ChannelConfigParser.parse(
            """{"version":3,"futureField":{"a":1},"categories":[{"id":"c","name":"C"}],"channels":[
              {"id":"x","name":"X","categoryId":"c","streams":[
                {"url":""},
                {"url":"http://a/1.m3u8","userAgent":"UA","referer":"http://r/"},
                {"url":"https://b/2.m3u8"}]}]}""",
        ).channels.single()

        assertEquals(
            listOf(
                StreamSource("http://a/1.m3u8", "UA", "http://r/"),
                StreamSource("https://b/2.m3u8"),
            ),
            channel.playableStreams,
        )
    }

    @Test
    fun duplicatesAndOrphansAreDropped_andOrderIsApplied() {
        val config = ChannelConfigParser.parse(
            """{"categories":[{"id":"c","name":"C"},{"id":"harici","name":"Reserved"},{"id":"favoriler","name":"Reserved"}],"channels":[
              {"id":"b","name":"B","categoryId":"c","order":2},
              {"id":"a","name":"A","categoryId":"c","order":1},
              {"id":"a","name":"A again","categoryId":"c","order":3},
              {"id":"o","name":"Orphan","categoryId":"nope"},
              {"id":"h","name":"Reserved","categoryId":"harici"},
              {"id":"f","name":"Reserved","categoryId":"favoriler"}]}""",
        )
        assertEquals(listOf("A", "B"), config.channels.map { it.name })
        assertEquals(listOf("c"), config.categories.map { it.id })
    }

    @Test
    fun configWithoutUsableChannels_isRejected() {
        assertThrows(SerializationException::class.java) {
            ChannelConfigParser.parse("""{"categories":[{"id":"c","name":"C"}],"channels":[]}""")
        }
    }

    @Test
    fun externalChannels_areIsolatedInTheirOwnLastCategory() {
        val base = ChannelConfig(
            categories = listOf(ChannelCategory("c", "C", 1)),
            channels = listOf(Channel("a", "A", "c")),
        )
        assertSame(base, base.withExternalChannels(emptyList(), "Harici"))

        val external = Channel("harici:a|", "A", EXTERNAL_CATEGORY_ID, epgId = "a.tr")
        val merged = base.withExternalChannels(listOf(external), "Harici")
        assertEquals(listOf("C", "Harici"), merged.categories.map { it.name })
        assertEquals(base.channels, merged.channels.filter { it.categoryId != EXTERNAL_CATEGORY_ID })
        assertEquals(setOf("a.tr"), merged.activeEpgIds())
    }
}
