package com.pla.voice

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.pla.voice.data.VoiceDatabase
import java.io.PrintWriter
import java.io.StringWriter

class PlaApplication : Application() {
    val database: VoiceDatabase by lazy {
        VoiceDatabase.create(this)
    }

    override fun onCreate() {
        super.onCreate()
        
        // Menangkap semua error yang tidak tertangani
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            Log.e("PLA_CRASH", "Aplikasi Crash", e)
            
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            val stackTrace = sw.toString()
            
            // Tampilkan di layar (Toast)
            Handler(Looper.getMainLooper()).post {
                try {
                    Toast.makeText(this, "CRASH: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    // Tahan proses selama 3 detik agar Toast terbaca sebelum aplikasi mati
                    Thread.sleep(3000)
                } catch (ex: Exception) {
                }
            }
            
            // Matikan aplikasi
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(1)
        }
    }
}