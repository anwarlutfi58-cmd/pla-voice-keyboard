package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.ui.HistoryActivity

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshMicStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            b = ActivityMainBinding.inflate(layoutInflater)
            setContentView(b.root)

            b.btnOpenImeSettings.setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
            b.btnPickIme.setOnClickListener {
                val imm = getSystemService(InputMethodManager::class.java)
                imm?.showInputMethodPicker()
            }
            b.btnRequestMic.setOnClickListener {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            b.btnOpenHistory.setOnClickListener {
                startActivity(Intent(this, HistoryActivity::class.java))
            }

            refreshMicStatus()
            
        } catch (e: Throwable) {
            // Jika terjadi error (misal layout rusak), tampilkan di layar
            val tv = TextView(this)
            tv.text = "TERJADI ERROR:\n\n${e.message}\n\n${e.stackTraceToString()}"
            tv.setTextColor(Color.RED)
            tv.setBackgroundColor(Color.WHITE)
            tv.setPadding(32, 32, 32, 32)
            tv.textSize = 14f
            setContentView(tv)
        }
    }

    private fun refreshMicStatus() {
        try {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            b.tvMicStatus.text = getString(
                if (granted) R.string.step_2_granted else R.string.step_2_denied
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}