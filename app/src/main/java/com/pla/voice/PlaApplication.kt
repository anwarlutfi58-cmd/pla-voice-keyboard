package com.pla.voice

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.pla.voice.data.VoiceDatabase
import kotlin.system.exitProcess

class PlaApplication : Application() {

    val database: VoiceDatabase by lazy { VoiceDatabase.create(this) }

    override fun onCreate() {
        super.onCreate()

        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            Log.e("PLA_CRASH", "Aplikasi Crash", e)
            try {
                Handler(Looper.getMainLooper()).post {
                    try {
                        Toast.makeText(this, "CRASH: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
            // PERBAIKAN: tanpa Thread.sleep di main thread (mencegah ANR).
            // Beri jeda singkat di thread ini saja agar Toast sempat muncul.
            try { Thread.sleep(1500) } catch (_: InterruptedException) {}
            android.os.Process.killProcess(android.os.Process.myPid())
            exitProcess(1)
        }
    }
}