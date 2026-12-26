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
    fun bundledAsset_isAUsableChannelList() {
        // Unit tests run with the module directory as working directory.
        val config = ChannelConfigParser.parse(File("src/main/assets/default_channels.json").readText())

        assertEquals(listOf("ulusal", "haber", "spor", "belgesel", "cocuk"), config.categories.map { it.id })
        assertEquals("No empty tab", config.categories.map { it.id }.toSet(), config.channels.map { it.categoryId }.toSet())
        assertTrue("${config.channels.size} channels", config.channels.size >= 40)
        assertEquals(config.channels.sortedBy { it.order }, config.channels)
        // Run scripts/sync-channels.sh if this fails; it copies the published list.
        assertEquals(emptyList<String>(), config.channels.filter { it.playableStreams.isEmpty() }.map { it.name })
        assertTrue(!config.epgUrl.isNullOrBlank() && config.activeEpgIds().size >= 30)
        assertEquals("What a TV shows on its very first start", "TRT 1", config.channels.first { it.isDefaultFavorite }.name)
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
    fun aliases_areOptional() {
        val channels = ChannelConfigParser.parse(
            """{"categories":[{"id":"c","name":"C"}],"channels":[
              {"id":"a","name":"NOW","categoryId":"c","order":1,"aliases":["FOX","Fox TV"]},
              {"id":"b","name":"B","categoryId":"c","order":2},
              {"id":"d","name":"D","categoryId":"c","order":3,"aliases":null}]}""",
        ).channels
        assertEquals(listOf(listOf("FOX", "Fox TV"), emptyList(), emptyList()), channels.map { it.aliases })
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
