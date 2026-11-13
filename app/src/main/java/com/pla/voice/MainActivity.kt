package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pla.voice.data.Prefs
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.translate.TranslationManager
import com.pla.voice.ui.HistoryActivity

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshSetupUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = Prefs(this)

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

        setupPreferences()
        refreshSetupUI()
    }

    private fun refreshSetupUI() {
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        
        if (granted) {
            b.layoutSetup.visibility = View.GONE
        } else {
            b.layoutSetup.visibility = View.VISIBLE
            b.tvMicStatus.text = getString(R.string.step_2_denied)
        }
    }

    private fun sendRefreshBroadcast() {
        val intent = Intent("com.pla.voice.SETTINGS_CHANGED")
        sendBroadcast(intent)
    }

    private fun setupPreferences() {
        b.swTwoFingerMode.isChecked = prefs.twoFingerMode
        b.swTwoFingerMode.setOnCheckedChangeListener { _, isChecked -> prefs.twoFingerMode = isChecked; sendRefreshBroadcast() }

        b.swShowTabBar.isChecked = prefs.showTabBar
        b.swShowTabBar.setOnCheckedChangeListener { _, isChecked -> prefs.showTabBar = isChecked; sendRefreshBroadcast() }

        b.swNumberRow.isChecked = prefs.showNumberRow
        b.swNumberRow.setOnCheckedChangeListener { _, isChecked -> prefs.showNumberRow = isChecked; sendRefreshBroadcast() }

        b.swShowEnter.isChecked = prefs.showEnterBtn
        b.swShowEnter.setOnCheckedChangeListener { _, isChecked -> prefs.showEnterBtn = isChecked; sendRefreshBroadcast() }

        b.swShowCommaDot.isChecked = prefs.showCommaDot
        b.swShowCommaDot.setOnCheckedChangeListener { _, isChecked -> prefs.showCommaDot = isChecked; sendRefreshBroadcast() }

        b.swHideMic.isChecked = prefs.hideMicTab
        b.swHideMic.setOnCheckedChangeListener { _, isChecked -> prefs.hideMicTab = isChecked; sendRefreshBroadcast() }

        b.swHideEmoji.isChecked = prefs.hideEmojiTab
        b.swHideEmoji.setOnCheckedChangeListener { _, isChecked -> prefs.hideEmojiTab = isChecked; sendRefreshBroadcast() }

        b.swVibrate.isChecked = prefs.vibrate
        b.swVibrate.setOnCheckedChangeListener { _, isChecked -> prefs.vibrate = isChecked }

        b.swAutoEmoji.isChecked = prefs.autoEmoji
        b.swAutoEmoji.setOnCheckedChangeListener { _, isChecked -> prefs.autoEmoji = isChecked }

        b.swAutoPunct.isChecked = prefs.autoPunct
        b.swAutoPunct.setOnCheckedChangeListener { _, isChecked -> prefs.autoPunct = isChecked }

        b.swTranslate.isChecked = prefs.translate
        b.swTranslate.setOnCheckedChangeListener { _, isChecked -> prefs.translate = isChecked }

        b.btnHeightSmall.setOnClickListener { prefs.keyboardHeightDp = 320; sendRefreshBroadcast() }
        b.btnHeightMedium.setOnClickListener { prefs.keyboardHeightDp = 380; sendRefreshBroadcast() }
        b.btnHeightLarge.setOnClickListener { prefs.keyboardHeightDp = 460; sendRefreshBroadcast() }

        b.btnTextSizeSmall.setOnClickListener { prefs.textSizeSp = 14; sendRefreshBroadcast() }
        b.btnTextSizeMedium.setOnClickListener { prefs.textSizeSp = 16; sendRefreshBroadcast() }
        b.btnTextSizeLarge.setOnClickListener { prefs.textSizeSp = 20; sendRefreshBroadcast() }

        val langs = TranslationManager.languages
        val labels = langs.map { "${it.second} (${it.first})" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        b.spTargetLang.adapter = adapter
        
        val savedTarget = prefs.targetLang
        val savedIndex = langs.indexOfFirst { it.first == savedTarget }.coerceAtLeast(0)
        b.spTargetLang.setSelection(savedIndex)

        b.spTargetLang.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                prefs.targetLang = langs[position].first
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }
    
    override fun onResume() {
        super.onResume()
        refreshSetupUI()
    }
}