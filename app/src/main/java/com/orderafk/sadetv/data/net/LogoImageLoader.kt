package com.orderafk.sadetv.data.net

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import java.io.File
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

internal const val LOGO_MEMORY_FRACTION = 0.10
internal const val LOGO_DISK_BYTES = 32L * 1024 * 1024

/** Channel logo loader with the 2 GB RAM limits of SPEC §3. */
fun createLogoImageLoader(context: Context, httpClient: () -> OkHttpClient): ImageLoader =
    ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = httpClient)) }
        .memoryCache {
            MemoryCache.Builder().maxSizePercent(context, LOGO_MEMORY_FRACTION).build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(context.cacheDir, "logos").toOkioPath())
                .maxSizeBytes(LOGO_DISK_BYTES)
                .build()
        }
        .build()
