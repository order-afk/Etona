package com.orderafk.sadetv.data.m3u

import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.EXTERNAL_CATEGORY_ID
import com.orderafk.sadetv.data.channels.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {
    private fun parse(text: String, max: Int = M3uParser.MAX_CHANNELS): List<Channel> =
        M3uParser.parse(text.reader().buffered(), max)

    @Test
    fun fullEntry_mapsAllAttributes() {
        val channel = parse(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="TRT1.tr" tvg-name="TRT1" tvg-logo="http://l/x.png" group-title="Ulusal",TRT 1 HD
            #EXTVLCOPT:http-user-agent=Mozilla/5.0 (X; a=b)
            #EXTVLCOPT:http-referrer=https://site.example/
            http://host/trt1.m3u8?token=a,b
            """.trimIndent(),
        ).single()

        assertEquals("TRT 1 HD", channel.name)
        assertEquals("TRT1.tr", channel.epgId)
        assertEquals("http://l/x.png", channel.logo)
        assertEquals("Ulusal", channel.group)
        assertEquals(EXTERNAL_CATEGORY_ID, channel.categoryId)
        assertEquals(
            StreamSource("http://host/trt1.m3u8?token=a,b", "Mozilla/5.0 (X; a=b)", "https://site.example/"),
            channel.streams.single(),
        )
    }

    @Test
    fun vlcOptions_doNotLeakIntoTheNextEntry() {
        val channels = parse(
            "#EXTINF:-1,A\n#EXTVLCOPT:http-user-agent=UA\nhttp://h/a\n#EXTINF:-1,B\nhttp://h/b\n",
        )
        assertEquals("UA", channels[0].streams.single().userAgent)
        assertNull(channels[1].streams.single().userAgent)
    }

    @Test
    fun commasQuotesAndMissingAttributes() {
        val names = parse(
            """
            #EXTINF:-1 group-title="Film, Dizi",Kanal, Bir
            http://h/1
            #EXTINF:-1 tvg-name="Only TvgName" tvg-logo="",
            http://h/2
            #EXTINF:-1 tvg-name="broken quote,Kanal Üç
            http://h/3
            #EXTINF:-1 tvg-id=bare.tr group-title=Haber,Kanal Dört
            http://h/4
            #EXTINF:0,Sade
            http://h/5
            """.trimIndent(),
        )
        assertEquals(
            listOf("Kanal, Bir", "Only TvgName", "Kanal Üç", "Kanal Dört", "Sade"),
            names.map { it.name },
        )
        assertEquals("Film, Dizi", names[0].group)
        assertNull(names[1].logo)
        assertEquals("bare.tr", names[3].epgId)
        assertEquals("Haber", names[3].group)
    }

    @Test
    fun bomCrlfAndBlankLines_areTolerated() {
        val channel = parse("\uFEFF#EXTM3U\r\n\r\n#EXTINF:-1,Şov\r\n\r\n#EXTGRP:x\r\nhttps://h/s\r\n").single()
        assertEquals("Şov", channel.name)
        assertEquals("https://h/s", channel.streams.single().url)
    }

    @Test
    fun malformedEntries_areSkippedWithoutAffectingOthers() {
        val channels = parse(
            """
            http://h/no-extinf
            #EXTINF:-1,No url
            #EXTINF:-1,Unsupported
            rtmp://h/live
            #EXTINF:-1
            http://h/nameless
            #EXTINF:-1,Good
            http://h/good
            #EXTINF:-1,Dangling
            """.trimIndent(),
        )
        assertEquals(listOf("Good"), channels.map { it.name })
    }

    @Test
    fun repeatedEntries_becomeFallbackStreamsWithUniqueIds() {
        val channels = parse(
            """
            #EXTINF:-1 tvg-id="a",Kanal A
            http://h/1
            #EXTINF:-1 tvg-id="a",KANAL A
            http://h/2
            #EXTINF:-1 tvg-id="a",Kanal A
            http://h/1
            #EXTINF:-1 tvg-id="b",Kanal A
            http://h/3
            """.trimIndent(),
        )
        assertEquals(2, channels.size)
        assertEquals(listOf("http://h/1", "http://h/2"), channels[0].streams.map { it.url })
        assertEquals(2, channels.map { it.id }.toSet().size)
    }

    @Test
    fun nonPlaylists_yieldNothing() {
        assertTrue(parse("").isEmpty())
        assertTrue(parse("<html><body>404</body></html>").isEmpty())
        assertTrue(parse("#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nhttp://h/seg.ts").isEmpty())
    }

    @Test
    fun channelCount_isCapped() {
        val text = (1..50).joinToString("\n") { "#EXTINF:-1,K$it\nhttp://h/$it" }
        assertEquals(10, parse(text, max = 10).size)
    }
}
