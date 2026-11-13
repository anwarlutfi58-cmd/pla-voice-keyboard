package com.pla.voice

import android.app.Application
import com.pla.voice.data.VoiceDatabase

class PlaApplication : Application() {
    val database: VoiceDatabase by lazy { VoiceDatabase.create(this) }
}