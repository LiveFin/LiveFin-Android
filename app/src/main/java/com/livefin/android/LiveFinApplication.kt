package com.livefin.android

import android.app.Application
import com.livefin.android.data.state.AppState

class LiveFinApplication : Application() {
    lateinit var appState: AppState
        private set

    override fun onCreate() {
        super.onCreate()
        appState = AppState(applicationContext)
    }
}
