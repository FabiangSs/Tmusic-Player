package com.fabiangs.mpvworkstation

import android.app.Application
import com.fabiangs.mpvworkstation.playback.PlaybackEngine

class WorkstationApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // One shared libmpv instance for the whole process (UI, service, terminal).
        PlaybackEngine.initialize(this)
    }
}
