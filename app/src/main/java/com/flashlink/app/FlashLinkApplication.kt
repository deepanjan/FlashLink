package com.flashlink.app

import android.app.Application
import com.flashlink.app.data.AppRepository

class FlashLinkApplication : Application() {
    val repository: AppRepository by lazy { AppRepository(this) }
}
