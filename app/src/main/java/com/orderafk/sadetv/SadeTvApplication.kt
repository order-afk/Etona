package com.orderafk.sadetv

import android.app.Application
import com.orderafk.sadetv.data.DataContainer

/** Process-wide entry point; owns the lazily created data layer. */
class SadeTvApplication : Application() {
    val data: DataContainer by lazy { DataContainer(this) }
}
