package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.ime.VoiceImeService
import com.pla.voice.translate.TranslationManager
import com.pla.voice.ui.HistoryActivity

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) refreshMicStatus() else refreshMicStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            if (Build.VERSION.SDK_INT >= 23 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        b.btnOpenHistory.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        setupTranslateUI()
        refreshMicStatus()
    }

    private fun refreshMicStatus() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        b.tvMicStatus.text = getString(
            if (granted) R.string.step_2_granted else R.string.step_2_denied
        )
    }

    private fun setupTranslateUI() {
        val prefs = getSharedPreferences(VoiceImeService.PREFS, MODE_PRIVATE)
        val enabled = prefs.getBoolean(VoiceImeService.KEY_TRANSLATE_ENABLED, false)
        b.swTranslate.isChecked = enabled

        val langs = TranslationManager.supportedLanguages
        val labels = langs.map { "${it.second} (${it.first})" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        b.spTargetLang.adapter = adapter

        val savedTarget = prefs.getString(VoiceImeService.KEY_TARGET_LANG, "en") ?: "en"
        val savedIndex = langs.indexOfFirst { it.first == savedTarget }.coerceAtLeast(0)
        b.spTargetLang.setSelection(savedIndex)

        b.swTranslate.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(VoiceImeService.KEY_TRANSLATE_ENABLED, isChecked).apply()
        }
        b.spTargetLang.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: android.view.View?,
                position: Int, id: Long
            ) {
                val code = langs[position].first
                prefs.edit().putString(VoiceImeService.KEY_TARGET_LANG, code).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })
    }
}