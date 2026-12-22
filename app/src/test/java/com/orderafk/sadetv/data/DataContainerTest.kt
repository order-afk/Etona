package com.orderafk.sadetv.data

import com.orderafk.sadetv.data.channels.ConfigSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DataContainerTest {
    @Test
    fun firstOfflineLaunch_loadsThePackagedAsset() = runBlocking {
        val loaded = DataContainer(RuntimeEnvironment.getApplication()).channels.loadLocal()
        assertEquals(ConfigSource.BUNDLED, loaded.source)
        assertTrue("Watchable before the first download", loaded.config.channels.all { it.playableStreams.isNotEmpty() })
    }
}
