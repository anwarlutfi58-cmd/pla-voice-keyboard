package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pla.voice.data.Prefs
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.sound.SoundEngine
import com.pla.voice.translate.TranslationManager
import com.pla.voice.ui.HistoryActivity

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val micLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshSetupUI() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = Prefs(this)

        SoundEngine.init(this)
        SoundEngine.loadStyle(this, prefs.soundStyle)

        b.btnOpenImeSettings.setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        b.btnPickIme.setOnClickListener { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        b.btnRequestMic.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        b.btnFinishSetup.setOnClickListener { prefs.isSetupComplete = true; refreshSetupUI() }
        b.btnBackSetup.setOnClickListener { prefs.isSetupComplete = false; refreshSetupUI() }
        b.btnOpenHistory.setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }

        setupPreferences()
        refreshSetupUI()
    }

    private fun refreshSetupUI() {
        val isSetupDone = prefs.isSetupComplete
        b.viewSetup.visibility = if (isSetupDone) View.GONE else View.VISIBLE
        b.viewSettings.visibility = if (isSetupDone) View.VISIBLE else View.GONE
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        b.tvMicStatus.text = getString(if (granted) R.string.step_2_granted else R.string.step_2_denied)
        refreshHeightButtons()
    }

    private fun refreshHeightButtons() {
        val active = ContextCompat.getColor(this, R.color.green_primary)
        val normal = ContextCompat.getColor(this, R.color.bg_key)
        b.btnHeightSmall.setBackgroundColor(if (prefs.heightPreset == "small") active else normal)
        b.btnHeightMedium.setBackgroundColor(if (prefs.heightPreset == "medium") active else normal)
        b.btnHeightLarge.setBackgroundColor(if (prefs.heightPreset == "large") active else normal)
    }

    private fun sendRefreshBroadcast() {
        sendBroadcast(Intent("com.pla.voice.SETTINGS_CHANGED").setPackage(packageName))
    }

    private fun setupPreferences() {
        val colorOptions = listOf("Abu Gelap", "Abu Terang", "Biru", "Hijau", "Merah", "Ungu", "Oranye")
        val colorIds = listOf(R.color.palette_1, R.color.palette_2, R.color.palette_3, R.color.palette_4, R.color.palette_5, R.color.palette_6, R.color.palette_7)
        b.spKeyColor.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, colorOptions)
        b.spKeyColor.setSelection(colorIds.indexOf(prefs.keyColorResId).coerceAtLeast(0))
        b.spKeyColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.keyColorResId = colorIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        b.btnHeightSmall.setOnClickListener { prefs.heightPreset = "small"; refreshHeightButtons(); sendRefreshBroadcast() }
        b.btnHeightMedium.setOnClickListener { prefs.heightPreset = "medium"; refreshHeightButtons(); sendRefreshBroadcast() }
        b.btnHeightLarge.setOnClickListener { prefs.heightPreset = "large"; refreshHeightButtons(); sendRefreshBroadcast() }

        b.swNumberRow.isChecked = prefs.showNumberRow
        b.swNumberRow.setOnCheckedChangeListener { _, v -> prefs.showNumberRow = v; sendRefreshBroadcast() }
        b.swShowTabBar.isChecked = prefs.showTabBar
        b.swShowTabBar.setOnCheckedChangeListener { _, v -> prefs.showTabBar = v; sendRefreshBroadcast() }
        b.swShowEnter.isChecked = prefs.showEnterBtn
        b.swShowEnter.setOnCheckedChangeListener { _, v -> prefs.showEnterBtn = v; sendRefreshBroadcast() }
        b.swShowCommaDot.isChecked = prefs.showCommaDot
        b.swShowCommaDot.setOnCheckedChangeListener { _, v -> prefs.showCommaDot = v; sendRefreshBroadcast() }

        b.swSound.isChecked = prefs.soundEnabled
        b.swSound.setOnCheckedChangeListener { _, v -> prefs.soundEnabled = v; sendRefreshBroadcast() }
        b.sbSoundVolume.progress = prefs.soundVolume
        b.sbSoundVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(p0: SeekBar?, progress: Int, p1: Boolean) { prefs.soundVolume = progress }
            override fun onStartTrackingTouch(p0: SeekBar?) {}
            override fun onStopTrackingTouch(p0: SeekBar?) { sendRefreshBroadcast() }
        })

        val soundLabels = SoundEngine.styles.map { it.label }
        val soundIds = SoundEngine.styles.map { it.id }
        b.spSoundStyle.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, soundLabels)
        b.spSoundStyle.setSelection(soundIds.indexOf(prefs.soundStyle).coerceAtLeast(0))
        b.spSoundStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                val id = soundIds[pos]
                prefs.soundStyle = id
                SoundEngine.loadStyle(this@MainActivity, id)
                sendRefreshBroadcast()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        b.swVibrate.isChecked = prefs.vibrate
        b.swVibrate.setOnCheckedChangeListener { _, v -> prefs.vibrate = v; sendRefreshBroadcast() }
        val vibOptions = listOf(getString(R.string.vib_short), getString(R.string.vib_medium), getString(R.string.vib_long))
        val vibValues = listOf(10, 25, 50)
        b.spVibrateDuration.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vibOptions)
        b.spVibrateDuration.setSelection(vibValues.indexOf(prefs.vibrateDurationMs).coerceAtLeast(0))
        b.spVibrateDuration.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.vibrateDurationMs = vibValues[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        b.swTwoFingerMode.isChecked = prefs.twoFingerMode
        b.swTwoFingerMode.setOnCheckedChangeListener { _, v -> prefs.twoFingerMode = v; sendRefreshBroadcast() }

        val touchOptions = listOf(getString(R.string.touch_sens_slow), getString(R.string.touch_sens_normal), getString(R.string.touch_sens_fast))
        b.spTouchSensitivity.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, touchOptions)
        b.spTouchSensitivity.setSelection(prefs.touchSensitivity.coerceIn(0, 2))
        b.spTouchSensitivity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.touchSensitivity = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        val sensOptions = listOf("Rendah (tahan jeda)", "Sedang (standar)", "Tinggi (cepat putus)")
        b.spSensitivity.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, sensOptions)
        b.spSensitivity.setSelection(prefs.micSensitivity.coerceIn(0, 2))
        b.spSensitivity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.micSensitivity = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        val delOptions = listOf(getString(R.string.delete_mode_char), getString(R.string.delete_mode_word), getString(R.string.delete_mode_paragraph))
        b.spDeleteMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, delOptions)
        b.spDeleteMode.setSelection(when (prefs.deleteMode) { "word" -> 1; "paragraph" -> 2; else -> 0 })
        b.spDeleteMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.deleteMode = when (pos) { 1 -> "word"; 2 -> "paragraph"; else -> "char" }; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        b.swAutoEmoji.isChecked = prefs.autoEmoji
        b.swAutoEmoji.setOnCheckedChangeListener { _, v -> prefs.autoEmoji = v }
        b.swAutoPunct.isChecked = prefs.autoPunct
        b.swAutoPunct.setOnCheckedChangeListener { _, v -> prefs.autoPunct = v }
        b.swTranslate.isChecked = prefs.translate
        b.swTranslate.setOnCheckedChangeListener { _, v -> prefs.translate = v }

        b.swSpaceFix.isChecked = prefs.spaceAutoFix
        b.swSpaceFix.setOnCheckedChangeListener { _, v -> prefs.spaceAutoFix = v; sendRefreshBroadcast() }

        b.swTranslateTyping.isChecked = prefs.translateTyping
        b.swTranslateTyping.setOnCheckedChangeListener { _, v -> prefs.translateTyping = v; sendRefreshBroadcast() }

        // BARU: auto-kembali ke ABC setelah ketik simbol
        b.swAutoReturnAbc.isChecked = prefs.autoReturnAbc
        b.swAutoReturnAbc.setOnCheckedChangeListener { _, v -> prefs.autoReturnAbc = v; sendRefreshBroadcast() }

        // BARU: pilihan bahasa sumber untuk terjemahan
        val langs = TranslationManager.languages
        val labels = langs.map { "${it.second} (${it.first})" }

        b.spSourceLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        b.spSourceLang.setSelection(langs.indexOfFirst { it.first == prefs.sourceLang }.coerceAtLeast(0))
        b.spSourceLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.sourceLang = langs[pos].first; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        b.spTargetLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        b.spTargetLang.setSelection(langs.indexOfFirst { it.first == prefs.targetLang }.coerceAtLeast(0))
        b.spTargetLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.targetLang = langs[pos].first }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
    }

    override fun onResume() { super.onResume(); refreshSetupUI() }
}