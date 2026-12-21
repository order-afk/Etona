package com.orderafk.sadetv.data

import com.orderafk.sadetv.data.channels.Channel
import com.orderafk.sadetv.data.channels.ConfigSource
import com.orderafk.sadetv.data.channels.EXTERNAL_CATEGORY_ID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DataContainerTest {
    @Test
    fun firstOfflineLaunch_loadsThePackagedAsset() = runBlocking {
        val container = DataContainer(RuntimeEnvironment.getApplication())
        val loaded = container.channels.loadLocal()
        assertEquals(ConfigSource.BUNDLED, loaded.source)
        assertEquals(27, loaded.config.channels.size)

        val external = Channel("harici:x|", "X", EXTERNAL_CATEGORY_ID)
        val merged = container.mergeExternal(loaded.config, listOf(external))
        assertEquals("Harici", merged.categories.last().name)
    }
}
