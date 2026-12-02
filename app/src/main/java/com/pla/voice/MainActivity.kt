package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.pla.voice.data.Prefs
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.smart.WordBank
import com.pla.voice.sound.SoundEngine
import com.pla.voice.translate.TranslationManager
import com.pla.voice.ui.HistoryActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: Prefs

    private val micLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshSetupUI() }

    // Pemilih foto sistem untuk latar keyboard: tanpa izin penyimpanan luas,
    // dan membatalkan pilihan tidak mengubah apa pun.
    private val pickBackgroundLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) saveBackgroundPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = Prefs(this)
        WordBank.init(this)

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
        setupBackgroundMenu()
        setupTestButtons()
        setupModelButtons()
        refreshSetupUI()
    }

    /**
     * Dua tombol uji mandiri (ronde 3). Keduanya memakai jalur yang
     * PERSIS sama seperti keyboard dan membaca Prefs segar saat diklik
     * (sumber kebenaran tunggal), lalu mengumumkan hasil/penyebab gagal
     * lewat TalkBack — supaya pengguna bisa membuktikan jalur bunyi dan
     * jalur terjemahan di luar IME dan melaporkan hasilnya dengan tepat.
     */
    private fun setupTestButtons() {
        b.btnTestSound.setOnClickListener {
            val p = Prefs(this)
            when {
                !p.soundEnabled -> announceTest(getString(R.string.test_sound_off))
                p.soundVolume <= 0 -> announceTest(getString(R.string.test_sound_vol0))
                else -> SoundEngine.playTest(this, p.soundStyle, p.soundVolume / 100f) { ok ->
                    runOnUiThread {
                        announceTest(getString(if (ok) R.string.test_sound_ok else R.string.test_sound_fail))
                    }
                }
            }
        }
        b.btnTestTranslate.setOnClickListener {
            val p = Prefs(this)
            if (p.sourceLang == p.targetLang) {
                announceTest(getString(R.string.test_translate_same))
                return@setOnClickListener
            }
            lifecycleScope.launch {
                val msg = when (val r = TranslationManager.translateDetailed("halo, apa kabar", p.sourceLang, p.targetLang)) {
                    is TranslationManager.TranslateResult.Success -> getString(R.string.test_translate_ok, r.text.trim())
                    is TranslationManager.TranslateResult.SameLanguage -> getString(R.string.test_translate_same)
                    is TranslationManager.TranslateResult.ModelNotDownloaded -> getString(R.string.test_translate_not_downloaded)
                    is TranslationManager.TranslateResult.LocalError -> getString(R.string.test_translate_local_error, r.message ?: "-")
                }
                announceTest(msg)
            }
        }
    }

    /**
     * RONDE 5: unduh/hapus paket bahasa ML Kit. Unduhan HANYA terjadi
     * dari ketukan eksplisit tombol ini (syarat Lutfi: pengguna sendiri
     * yang mendownload). Semua hasil diumumkan di layar pengaturan ini.
     */
    private fun setupModelButtons() {
        b.btnDownloadLangPack.setOnClickListener {
            val p = Prefs(this)
            if (p.sourceLang == p.targetLang) {
                announceTest(getString(R.string.test_translate_same))
                return@setOnClickListener
            }
            announceTest(getString(R.string.model_download_start))
            lifecycleScope.launch {
                val msg = when (val r = TranslationManager.downloadModel(p.sourceLang, p.targetLang)) {
                    is TranslationManager.ModelResult.Success -> getString(R.string.model_download_ok)
                    is TranslationManager.ModelResult.SameLanguage -> getString(R.string.test_translate_same)
                    is TranslationManager.ModelResult.Error -> getString(R.string.model_download_fail, r.message ?: "-")
                }
                announceTest(msg)
            }
        }
        b.btnDeleteLangPack.setOnClickListener {
            val p = Prefs(this)
            if (p.sourceLang == p.targetLang) {
                announceTest(getString(R.string.test_translate_same))
                return@setOnClickListener
            }
            lifecycleScope.launch {
                val msg = when (val r = TranslationManager.deleteModel(p.sourceLang, p.targetLang)) {
                    is TranslationManager.ModelResult.Success -> getString(R.string.model_delete_ok)
                    is TranslationManager.ModelResult.SameLanguage -> getString(R.string.test_translate_same)
                    is TranslationManager.ModelResult.Error -> getString(R.string.model_delete_fail, r.message ?: "-")
                }
                announceTest(msg)
            }
        }
    }

    private fun announceTest(message: String) {
        b.root.announceForAccessibility(message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun setupBackgroundMenu() {
        b.btnPickBackground.setOnClickListener {
            pickBackgroundLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        b.btnDefaultBackground.setOnClickListener {
            try { prefs.keyboardBackgroundPath?.let { File(it).delete() } } catch (_: Exception) {}
            prefs.keyboardBackgroundPath = null
            refreshBackgroundStatus()
            b.root.announceForAccessibility(getString(R.string.bg_cleared))
            Toast.makeText(this, R.string.bg_cleared, Toast.LENGTH_SHORT).show()
            sendRefreshBroadcast()
        }
        // TAMBAHAN RONDE 7: warna menyesuaikan foto latar (bawaan mati).
        // Mengaktifkan/mematikan memicu pembangunan ulang keyboard;
        // warna turunan dihitung service dari foto yang terpasang.
        b.swMatchPhotoColors.isChecked = prefs.matchPhotoColors
        b.swMatchPhotoColors.setOnCheckedChangeListener { _, v -> prefs.matchPhotoColors = v; sendRefreshBroadcast() }
        b.btnClearLearned.setOnClickListener {
            WordBank.resetLearned()
            Toast.makeText(this, R.string.learned_cleared, Toast.LENGTH_SHORT).show()
            b.root.announceForAccessibility(getString(R.string.learned_cleared))
        }
    }

    private fun refreshBackgroundStatus() {
        val path = prefs.keyboardBackgroundPath
        val ok = path != null && File(path).exists()
        b.tvBackgroundStatus.text = getString(
            if (ok) R.string.settings_background_photo else R.string.settings_background_none
        )
    }

    /** Salin foto pilihan ke penyimpanan privat aplikasi dengan downsample aman. */
    private fun saveBackgroundPhoto(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            var savedPath: String? = null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while ((bounds.outWidth / sample) > 1440 || (bounds.outHeight / sample) > 1440) sample *= 2
                val bmp = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp != null) {
                    val dir = File(filesDir, "background").apply { mkdirs() }
                    val outFile = File(dir, "keyboard_bg.jpg")
                    FileOutputStream(outFile).use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    savedPath = outFile.absolutePath
                }
            } catch (_: Exception) {}
            withContext(Dispatchers.Main) {
                if (savedPath != null) {
                    prefs.keyboardBackgroundPath = savedPath
                    refreshBackgroundStatus()
                    b.root.announceForAccessibility(getString(R.string.bg_applied))
                    Toast.makeText(this@MainActivity, R.string.bg_applied, Toast.LENGTH_SHORT).show()
                    sendRefreshBroadcast()
                } else {
                    Toast.makeText(this@MainActivity, R.string.bg_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun refreshSetupUI() {
        val isSetupDone = prefs.isSetupComplete
        b.viewSetup.visibility = if (isSetupDone) View.GONE else View.VISIBLE
        b.viewSettings.visibility = if (isSetupDone) View.VISIBLE else View.GONE
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        b.tvMicStatus.text = getString(if (granted) R.string.step_2_granted else R.string.step_2_denied)
        refreshHeightButtons()
        refreshBackgroundStatus()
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

        // RONDE 6: pemilih tema warna keyboard (preset latar + tombol +
        // teks). "bawaan" = tampilan lama persis; nilai tersimpan lama
        // di luar daftar diperlakukan sebagai bawaan oleh KeyThemes.
        b.spKeyTheme.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, com.pla.voice.data.KeyThemes.pickerLabels)
        b.spKeyTheme.setSelection(com.pla.voice.data.KeyThemes.pickerIds.indexOf(prefs.keyTheme).coerceAtLeast(0))
        b.spKeyTheme.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.keyTheme = com.pla.voice.data.KeyThemes.pickerIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 7: warna PER TOMBOL — saklar pengaktif (bawaan mati,
        // tampilan tidak berubah bagi yang tidak mengaktifkan) dan
        // pemilih corak pembagian warnanya. Keduanya memicu pembangunan
        // ulang keyboard lewat siaran yang sama seperti pengaturan lain.
        b.swPerKeyColors.isChecked = prefs.perKeyColors
        b.swPerKeyColors.setOnCheckedChangeListener { _, v -> prefs.perKeyColors = v; sendRefreshBroadcast() }
        b.spPerKeyPattern.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, com.pla.voice.data.KeyColors.patternLabels)
        b.spPerKeyPattern.setSelection(com.pla.voice.data.KeyColors.patternIds.indexOf(prefs.perKeyPattern).coerceAtLeast(0))
        b.spPerKeyPattern.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.perKeyPattern = com.pla.voice.data.KeyColors.patternIds[pos]; sendRefreshBroadcast() }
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

        // RONDE 4: terjemahan ketikan hanya dari saklar khususnya ini
        // (bawaan mati), tidak lagi ikut saklar terjemahan suara.
        b.swTranslateTyping.isChecked = prefs.translateTyping
        b.swTranslateTyping.setOnCheckedChangeListener { _, v -> prefs.translateTyping = v; sendRefreshBroadcast() }

        // BARU: auto-kembali ke ABC setelah ketik simbol
        b.swAutoReturnAbc.isChecked = prefs.autoReturnAbc
        b.swAutoReturnAbc.setOnCheckedChangeListener { _, v -> prefs.autoReturnAbc = v; sendRefreshBroadcast() }

        // Pilihan bahasa sumber & tujuan: SELURUH bahasa ML Kit (ronde 5).
        val langs = TranslationManager.languages
        // Nilai lama yang tidak didukung ML Kit dikembalikan dengan aman
        // ke bawaan (id->en) agar pemilih dan mesin selalu sepakat.
        if (langs.none { it.first == prefs.sourceLang }) prefs.sourceLang = "id"
        if (langs.none { it.first == prefs.targetLang }) prefs.targetLang = "en"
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