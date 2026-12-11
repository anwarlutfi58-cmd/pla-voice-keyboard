package com.pla.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.pla.voice.data.Prefs
import com.pla.voice.databinding.ActivityMainBinding
import com.pla.voice.databinding.SettingsAksesibilitasBinding
import com.pla.voice.databinding.SettingsHomeBinding
import com.pla.voice.databinding.SettingsPengetikanBinding
import com.pla.voice.databinding.SettingsSuaraBinding
import com.pla.voice.databinding.SettingsSuaraTeksBinding
import com.pla.voice.databinding.SettingsTampilanBinding
import com.pla.voice.databinding.SettingsTerjemahanBinding
import com.pla.voice.databinding.SettingsUnduhanBinding
import com.pla.voice.smart.WordBank
import com.pla.voice.sound.SoundEngine
import com.pla.voice.translate.TranslationManager
import com.pla.voice.ui.HistoryActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * RONDE 8: Pengaturan ditata ulang gaya WhatsApp/Facebook atas perintah
 * Lutfi — halaman utama kini DAFTAR MENU saja (Suara, Tampilan,
 * Pengetikan, Suara ke Teks, Terjemahan, Unduhan, Aksesibilitas), dan
 * setiap menu membuka halaman khususnya sendiri. Membuka Pengaturan
 * selalu mulai dari daftar menu; tombol Kembali dari halaman mana pun
 * pulang ke daftar menu dulu.
 *
 * Semua kontrol dari 6 kartu lama dipindah UTUH ke halaman masing-masing:
 * ID, kunci preferensi, pendengar, dan perilaku persis sama — termasuk
 * kedua tombol uji dan pengumumannya. Yang berubah hanya tempatnya.
 * Tombol unduh/hapus paket bahasa pindah ke halaman Unduhan dan kini
 * menyesuaikan keadaan unduhan pasangan terpilih.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var home: SettingsHomeBinding
    private lateinit var pgSuara: SettingsSuaraBinding
    private lateinit var pgTampilan: SettingsTampilanBinding
    private lateinit var pgPengetikan: SettingsPengetikanBinding
    private lateinit var pgSuaraTeks: SettingsSuaraTeksBinding
    private lateinit var pgTerjemahan: SettingsTerjemahanBinding
    private lateinit var pgUnduhan: SettingsUnduhanBinding
    private lateinit var pgAkses: SettingsAksesibilitasBinding
    private lateinit var prefs: Prefs

    /** Halaman yang sedang tampil; null = daftar menu (home). */
    private var currentPage: View? = null

    /** Penjaga agar sinkronisasi pemilih bahasa antar halaman tidak berputar. */
    private var syncingLang = false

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

        inflateSettingsPages()
        setupNavigation()

        b.btnOpenImeSettings.setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        b.btnPickIme.setOnClickListener { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        b.btnRequestMic.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        b.btnFinishSetup.setOnClickListener { prefs.isSetupComplete = true; refreshSetupUI() }
        home.btnBackSetup.setOnClickListener { prefs.isSetupComplete = false; refreshSetupUI() }
        home.btnOpenHistory.setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }

        // Kembali dari halaman menu mana pun pulang ke daftar menu dulu;
        // dari daftar menu / panduan awal, Kembali berperilaku bawaan.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (b.viewSettings.visibility == View.VISIBLE && currentPage != null) {
                    showPage(null, home.tvPageTitle)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setupPreferences()
        setupBackgroundMenu()
        setupTestButtons()
        setupModelButtons()
        refreshSetupUI()
    }

    /** Inflate semua layar pengaturan ke wadah; yang tampil awal hanya daftar menu. */
    private fun inflateSettingsPages() {
        val container = b.viewSettings
        home = SettingsHomeBinding.inflate(layoutInflater, container, false)
        pgSuara = SettingsSuaraBinding.inflate(layoutInflater, container, false)
        pgTampilan = SettingsTampilanBinding.inflate(layoutInflater, container, false)
        pgPengetikan = SettingsPengetikanBinding.inflate(layoutInflater, container, false)
        pgSuaraTeks = SettingsSuaraTeksBinding.inflate(layoutInflater, container, false)
        pgTerjemahan = SettingsTerjemahanBinding.inflate(layoutInflater, container, false)
        pgUnduhan = SettingsUnduhanBinding.inflate(layoutInflater, container, false)
        pgAkses = SettingsAksesibilitasBinding.inflate(layoutInflater, container, false)
        container.addView(home.root)
        listOf(pgSuara.root, pgTampilan.root, pgPengetikan.root, pgSuaraTeks.root,
            pgTerjemahan.root, pgUnduhan.root, pgAkses.root).forEach {
            it.visibility = View.GONE
            container.addView(it)
        }
    }

    private fun setupNavigation() {
        home.menuSuara.setOnClickListener { showPage(pgSuara.root, pgSuara.tvPageTitle) }
        home.menuTampilan.setOnClickListener { showPage(pgTampilan.root, pgTampilan.tvPageTitle) }
        home.menuPengetikan.setOnClickListener { showPage(pgPengetikan.root, pgPengetikan.tvPageTitle) }
        home.menuSuaraTeks.setOnClickListener { showPage(pgSuaraTeks.root, pgSuaraTeks.tvPageTitle) }
        home.menuTerjemahan.setOnClickListener { showPage(pgTerjemahan.root, pgTerjemahan.tvPageTitle) }
        home.menuUnduhan.setOnClickListener { showPage(pgUnduhan.root, pgUnduhan.tvPageTitle) }
        home.menuAksesibilitas.setOnClickListener { showPage(pgAkses.root, pgAkses.tvPageTitle) }
    }

    /**
     * Tampilkan satu halaman (null = daftar menu) dan pindahkan fokus
     * TalkBack ke judul halaman itu, supaya pengguna pembaca layar
     * langsung tahu berada di menu apa.
     */
    private fun showPage(page: View?, title: TextView) {
        val target = page ?: home.root
        listOf(home.root, pgSuara.root, pgTampilan.root, pgPengetikan.root,
            pgSuaraTeks.root, pgTerjemahan.root, pgUnduhan.root, pgAkses.root)
            .forEach { it.visibility = if (it === target) View.VISIBLE else View.GONE }
        currentPage = page
        if (page === pgUnduhan.root) refreshDownloadPage()
        if (page === pgTerjemahan.root) syncLangSpinnerSelections()
        title.post {
            title.requestFocus()
            title.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    /**
     * Dua tombol uji mandiri (ronde 3). Keduanya memakai jalur yang
     * PERSIS sama seperti keyboard dan membaca Prefs segar saat diklik
     * (sumber kebenaran tunggal), lalu mengumumkan hasil/penyebab gagal
     * lewat TalkBack — supaya pengguna bisa membuktikan jalur bunyi dan
     * jalur terjemahan di luar IME dan melaporkan hasilnya dengan tepat.
     */
    private fun setupTestButtons() {
        pgSuara.btnTestSound.setOnClickListener {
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
        pgTerjemahan.btnTestTranslate.setOnClickListener {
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
     * RONDE 5 + 8: unduh/hapus paket bahasa ML Kit, kini di halaman
     * Unduhan. Unduhan HANYA terjadi dari ketukan eksplisit tombol ini
     * (syarat Lutfi: pengguna sendiri yang mendownload). Semua hasil
     * diumumkan di layar pengaturan ini, lalu keadaan halaman disegarkan
     * (tombol menyesuaikan keadaan + daftar model dibangun ulang).
     */
    private fun setupModelButtons() {
        pgUnduhan.btnDownloadLangPack.setOnClickListener {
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
                refreshDownloadPage()
            }
        }
        pgUnduhan.btnDeleteLangPack.setOnClickListener {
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
                refreshDownloadPage()
            }
        }
    }

    private fun announceTest(message: String) {
        b.root.announceForAccessibility(message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    // ==================== HALAMAN UNDUHAN ====================

    private fun langName(code: String): String =
        TranslationManager.languages.firstOrNull { it.first == code }?.second ?: code

    /**
     * Kode bahasa yang modelnya BENAR-BENAR terunduh di perangkat ini,
     * dibaca langsung dari daftar model ML Kit (RemoteModelManager) —
     * bukan dari catatan manual aplikasi.
     */
    private suspend fun fetchDownloadedCodes(): Set<String> = withContext(Dispatchers.IO) {
        try {
            Tasks.await(
                RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel::class.java)
            ).map { it.language }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    /** Segarkan seluruh keadaan halaman Unduhan dari keadaan perangkat terkini. */
    private fun refreshDownloadPage() {
        syncLangSpinnerSelections()
        lifecycleScope.launch {
            val downloaded = fetchDownloadedCodes()
            updatePairButtons(downloaded)
            buildDownloadedList(downloaded)
        }
    }

    /**
     * Tombol menyesuaikan keadaan (perintah Lutfi): pasangan terpilih
     * belum terunduh -> hanya tombol Unduh yang tampil; sudah terunduh ->
     * tombol Unduh hilang, hanya tombol Hapus yang tampil.
     */
    private fun updatePairButtons(downloaded: Set<String>) {
        val src = prefs.sourceLang
        val tgt = prefs.targetLang
        val isDownloaded = src in downloaded && tgt in downloaded
        pgUnduhan.btnDownloadLangPack.visibility = if (isDownloaded) View.GONE else View.VISIBLE
        pgUnduhan.btnDeleteLangPack.visibility = if (isDownloaded) View.VISIBLE else View.GONE
        pgUnduhan.tvPairStatus.text = getString(
            if (isDownloaded) R.string.dl_pair_downloaded else R.string.dl_pair_not_downloaded,
            langName(src), langName(tgt)
        )
    }

    /** Daftar "Model yang Sudah Diunduh": satu baris per bahasa, masing-masing dengan tombol hapus sendiri. */
    private fun buildDownloadedList(downloaded: Set<String>) {
        val container = pgUnduhan.llDownloadedModels
        container.removeAllViews()
        pgUnduhan.tvDownloadedEmpty.visibility = if (downloaded.isEmpty()) View.VISIBLE else View.GONE
        val nameColor = ContextCompat.getColor(this, R.color.text_primary)
        val keyColor = ContextCompat.getColor(this, R.color.bg_key)
        for (code in downloaded.sortedBy { langName(it) }) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 8)
            }
            val label = TextView(this).apply {
                text = "${langName(code)} ($code)"
                setTextColor(nameColor)
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val del = Button(this).apply {
                text = getString(R.string.dl_delete_one)
                contentDescription = getString(R.string.cd_dl_delete_one, langName(code))
                setBackgroundColor(keyColor)
                setTextColor(nameColor)
                setOnClickListener { deleteSingleModel(code) }
            }
            row.addView(label)
            row.addView(del)
            container.addView(row)
        }
    }

    /** Hapus SATU model bahasa dari daftar yang sudah diunduh. */
    private fun deleteSingleModel(code: String) {
        lifecycleScope.launch {
            var error: String? = null
            val ok = withContext(Dispatchers.IO) {
                try {
                    Tasks.await(
                        RemoteModelManager.getInstance()
                            .deleteDownloadedModel(TranslateRemoteModel.Builder(code).build())
                    )
                    true
                } catch (e: Exception) {
                    error = e.message
                    false
                }
            }
            announceTest(
                if (ok) getString(R.string.model_delete_ok)
                else getString(R.string.model_delete_fail, error ?: "-")
            )
            refreshDownloadPage()
        }
    }

    // ==================== LATAR & BELAJAR ====================

    private fun setupBackgroundMenu() {
        pgTampilan.btnPickBackground.setOnClickListener {
            pickBackgroundLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        pgTampilan.btnDefaultBackground.setOnClickListener {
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
        pgTampilan.swMatchPhotoColors.isChecked = prefs.matchPhotoColors
        pgTampilan.swMatchPhotoColors.setOnCheckedChangeListener { _, v -> prefs.matchPhotoColors = v; sendRefreshBroadcast() }
        pgPengetikan.btnClearLearned.setOnClickListener {
            WordBank.resetLearned()
            Toast.makeText(this, R.string.learned_cleared, Toast.LENGTH_SHORT).show()
            b.root.announceForAccessibility(getString(R.string.learned_cleared))
        }
    }

    private fun refreshBackgroundStatus() {
        val path = prefs.keyboardBackgroundPath
        val ok = path != null && File(path).exists()
        pgTampilan.tvBackgroundStatus.text = getString(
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
        pgTampilan.btnHeightSmall.setBackgroundColor(if (prefs.heightPreset == "small") active else normal)
        pgTampilan.btnHeightMedium.setBackgroundColor(if (prefs.heightPreset == "medium") active else normal)
        pgTampilan.btnHeightLarge.setBackgroundColor(if (prefs.heightPreset == "large") active else normal)
    }

    private fun sendRefreshBroadcast() {
        sendBroadcast(Intent("com.pla.voice.SETTINGS_CHANGED").setPackage(packageName))
    }

    /** Samakan posisi keempat pemilih bahasa (Terjemahan + Unduhan) dengan preferensi saat ini. */
    private fun syncLangSpinnerSelections() {
        val langs = TranslationManager.languages
        val s = langs.indexOfFirst { it.first == prefs.sourceLang }.coerceAtLeast(0)
        val t = langs.indexOfFirst { it.first == prefs.targetLang }.coerceAtLeast(0)
        syncingLang = true
        pgTerjemahan.spSourceLang.setSelection(s)
        pgTerjemahan.spTargetLang.setSelection(t)
        pgUnduhan.spDlSourceLang.setSelection(s)
        pgUnduhan.spDlTargetLang.setSelection(t)
        syncingLang = false
    }

    private fun setupPreferences() {
        val colorOptions = listOf("Abu Gelap", "Abu Terang", "Biru", "Hijau", "Merah", "Ungu", "Oranye")
        val colorIds = listOf(R.color.palette_1, R.color.palette_2, R.color.palette_3, R.color.palette_4, R.color.palette_5, R.color.palette_6, R.color.palette_7)
        pgTampilan.spKeyColor.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, colorOptions)
        pgTampilan.spKeyColor.setSelection(colorIds.indexOf(prefs.keyColorResId).coerceAtLeast(0))
        pgTampilan.spKeyColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.keyColorResId = colorIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 6: pemilih tema warna keyboard (preset latar + tombol +
        // teks). "bawaan" = tampilan lama persis; nilai tersimpan lama
        // di luar daftar diperlakukan sebagai bawaan oleh KeyThemes.
        pgTampilan.spKeyTheme.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, com.pla.voice.data.KeyThemes.pickerLabels)
        pgTampilan.spKeyTheme.setSelection(com.pla.voice.data.KeyThemes.pickerIds.indexOf(prefs.keyTheme).coerceAtLeast(0))
        pgTampilan.spKeyTheme.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.keyTheme = com.pla.voice.data.KeyThemes.pickerIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 7: warna PER TOMBOL — saklar pengaktif (bawaan mati,
        // tampilan tidak berubah bagi yang tidak mengaktifkan) dan
        // pemilih corak pembagian warnanya. Keduanya memicu pembangunan
        // ulang keyboard lewat siaran yang sama seperti pengaturan lain.
        pgTampilan.swPerKeyColors.isChecked = prefs.perKeyColors
        pgTampilan.swPerKeyColors.setOnCheckedChangeListener { _, v -> prefs.perKeyColors = v; sendRefreshBroadcast() }
        pgTampilan.spPerKeyPattern.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, com.pla.voice.data.KeyColors.patternLabels)
        pgTampilan.spPerKeyPattern.setSelection(com.pla.voice.data.KeyColors.patternIds.indexOf(prefs.perKeyPattern).coerceAtLeast(0))
        pgTampilan.spPerKeyPattern.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.perKeyPattern = com.pla.voice.data.KeyColors.patternIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        pgTampilan.btnHeightSmall.setOnClickListener { prefs.heightPreset = "small"; refreshHeightButtons(); sendRefreshBroadcast() }
        pgTampilan.btnHeightMedium.setOnClickListener { prefs.heightPreset = "medium"; refreshHeightButtons(); sendRefreshBroadcast() }
        pgTampilan.btnHeightLarge.setOnClickListener { prefs.heightPreset = "large"; refreshHeightButtons(); sendRefreshBroadcast() }

        pgTampilan.swNumberRow.isChecked = prefs.showNumberRow
        pgTampilan.swNumberRow.setOnCheckedChangeListener { _, v -> prefs.showNumberRow = v; sendRefreshBroadcast() }
        pgTampilan.swShowTabBar.isChecked = prefs.showTabBar
        pgTampilan.swShowTabBar.setOnCheckedChangeListener { _, v -> prefs.showTabBar = v; sendRefreshBroadcast() }
        pgTampilan.swShowEnter.isChecked = prefs.showEnterBtn
        pgTampilan.swShowEnter.setOnCheckedChangeListener { _, v -> prefs.showEnterBtn = v; sendRefreshBroadcast() }
        pgTampilan.swShowCommaDot.isChecked = prefs.showCommaDot
        pgTampilan.swShowCommaDot.setOnCheckedChangeListener { _, v -> prefs.showCommaDot = v; sendRefreshBroadcast() }

        pgSuara.swSound.isChecked = prefs.soundEnabled
        pgSuara.swSound.setOnCheckedChangeListener { _, v -> prefs.soundEnabled = v; sendRefreshBroadcast() }
        pgSuara.sbSoundVolume.progress = prefs.soundVolume
        pgSuara.sbSoundVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(p0: SeekBar?, progress: Int, p1: Boolean) { prefs.soundVolume = progress }
            override fun onStartTrackingTouch(p0: SeekBar?) {}
            override fun onStopTrackingTouch(p0: SeekBar?) { sendRefreshBroadcast() }
        })

        val soundLabels = SoundEngine.styles.map { it.label }
        val soundIds = SoundEngine.styles.map { it.id }
        pgSuara.spSoundStyle.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, soundLabels)
        pgSuara.spSoundStyle.setSelection(soundIds.indexOf(prefs.soundStyle).coerceAtLeast(0))
        pgSuara.spSoundStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                val id = soundIds[pos]
                prefs.soundStyle = id
                SoundEngine.loadStyle(this@MainActivity, id)
                sendRefreshBroadcast()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        pgSuara.swVibrate.isChecked = prefs.vibrate
        pgSuara.swVibrate.setOnCheckedChangeListener { _, v -> prefs.vibrate = v; sendRefreshBroadcast() }
        val vibOptions = listOf(getString(R.string.vib_short), getString(R.string.vib_medium), getString(R.string.vib_long))
        val vibValues = listOf(10, 25, 50)
        pgSuara.spVibrateDuration.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vibOptions)
        pgSuara.spVibrateDuration.setSelection(vibValues.indexOf(prefs.vibrateDurationMs).coerceAtLeast(0))
        pgSuara.spVibrateDuration.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.vibrateDurationMs = vibValues[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 17: pemilih Gaya Getaran (10 pola halus) + tombol ujinya.
        val vibStyleLabels = com.pla.voice.data.VibrationStyles.styles.map { it.label }
        val vibStyleIds = com.pla.voice.data.VibrationStyles.styles.map { it.id }
        pgSuara.spVibrateStyle.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vibStyleLabels)
        pgSuara.spVibrateStyle.setSelection(vibStyleIds.indexOf(prefs.vibrateStyle).coerceAtLeast(0))
        pgSuara.spVibrateStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.vibrateStyle = vibStyleIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        pgSuara.btnTestVibrate.setOnClickListener {
            try {
                val vib = getSystemService(android.os.Vibrator::class.java)
                if (vib != null && vib.hasVibrator()) {
                    if (android.os.Build.VERSION.SDK_INT >= 26) vib.vibrate(com.pla.voice.data.VibrationStyles.effect(prefs.vibrateStyle, prefs.vibrateDurationMs))
                    else @Suppress("DEPRECATION") vib.vibrate(com.pla.voice.data.VibrationStyles.legacyPattern(prefs.vibrateStyle, prefs.vibrateDurationMs), -1)
                }
            } catch (_: Exception) {}
        }

        // RONDE 26: pilihan ketik jelajah (hover geser-angkat) —
        // Otomatis (bawaan; mati permanen sesudah sentuh langsung
        // terbukti, supaya mengetik cepat tanpa bayangan huruf
        // sebelumnya) / Selalu aktif / Mati.
        val exploreOptions = listOf(getString(R.string.explore_typing_auto), getString(R.string.explore_typing_always), getString(R.string.explore_typing_off))
        pgAkses.spExploreTyping.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, exploreOptions)
        pgAkses.spExploreTyping.setSelection(prefs.exploreTypingMode.coerceIn(0, 2))
        pgAkses.spExploreTyping.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.exploreTypingMode = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 20: Mode Ketuk Dua Kali menjadi PEMILIH CAKUPAN —
        // Mati (semua satu sentuhan, bawaan baru) / Hanya tombol di
        // atas / Semua tombol. Menggantikan saklar ronde 9.
        val scopeOptions = listOf(getString(R.string.double_tap_scope_off), getString(R.string.double_tap_scope_top), getString(R.string.double_tap_scope_all))
        pgAkses.spDoubleTapScope.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, scopeOptions)
        pgAkses.spDoubleTapScope.setSelection(prefs.doubleTapScope.coerceIn(0, 2))
        pgAkses.spDoubleTapScope.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.doubleTapScope = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 14: saklar Baca Karakter Kata Sandi (bawaan MENYALA).
        // Nilainya dibaca langsung oleh service keyboard pada setiap
        // pencetan di kolom sandi, jadi tidak perlu broadcast bangun
        // ulang — perubahan langsung berlaku.
        pgAkses.swReadPasswordChars.isChecked = prefs.readPasswordChars
        pgAkses.swReadPasswordChars.setOnCheckedChangeListener { _, v -> prefs.readPasswordChars = v }

        val touchOptions = listOf(getString(R.string.touch_sens_slow), getString(R.string.touch_sens_normal), getString(R.string.touch_sens_fast))
        pgAkses.spTouchSensitivity.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, touchOptions)
        pgAkses.spTouchSensitivity.setSelection(prefs.touchSensitivity.coerceIn(0, 2))
        pgAkses.spTouchSensitivity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.touchSensitivity = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        val sensOptions = listOf("Rendah (tahan jeda)", "Sedang (standar)", "Tinggi (cepat putus)")
        pgSuaraTeks.spSensitivity.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, sensOptions)
        pgSuaraTeks.spSensitivity.setSelection(prefs.micSensitivity.coerceIn(0, 2))
        pgSuaraTeks.spSensitivity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.micSensitivity = pos; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 12: pilihan keempat "Semua" — nilai yang sama ("all")
        // yang bisa dipilih dari pemilih cakupan di panel suara.
        // RONDE 25 (perintah Lutfi, 12 Des 2026): cakupan hapus
        // dipisah dua. spDeleteMode hanya mengatur tombol ⌫ saat
        // mengetik (prefs.deleteMode); spVoiceDeleteMode khusus
        // panel suara (prefs.voiceDeleteMode). Mengganti yang satu
        // tidak mengubah yang lain.
        val delOptions = listOf(getString(R.string.delete_mode_char), getString(R.string.delete_mode_word), getString(R.string.delete_mode_paragraph), getString(R.string.delete_mode_all))
        pgAkses.spDeleteMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, delOptions)
        pgAkses.spDeleteMode.setSelection(when (prefs.deleteMode) { "word" -> 1; "paragraph" -> 2; "all" -> 3; else -> 0 })
        pgAkses.spDeleteMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.deleteMode = when (pos) { 1 -> "word"; 2 -> "paragraph"; 3 -> "all"; else -> "char" }; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        pgAkses.spVoiceDeleteMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, delOptions)
        pgAkses.spVoiceDeleteMode.setSelection(when (prefs.voiceDeleteMode) { "word" -> 1; "paragraph" -> 2; "all" -> 3; else -> 0 })
        pgAkses.spVoiceDeleteMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.voiceDeleteMode = when (pos) { 1 -> "word"; 2 -> "paragraph"; 3 -> "all"; else -> "char" }; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        pgSuaraTeks.swAutoEmoji.isChecked = prefs.autoEmoji
        pgSuaraTeks.swAutoEmoji.setOnCheckedChangeListener { _, v -> prefs.autoEmoji = v }
        pgSuaraTeks.swAutoPunct.isChecked = prefs.autoPunct
        pgSuaraTeks.swAutoPunct.setOnCheckedChangeListener { _, v -> prefs.autoPunct = v }
        pgTerjemahan.swTranslate.isChecked = prefs.translate
        pgTerjemahan.swTranslate.setOnCheckedChangeListener { _, v -> prefs.translate = v }

        pgPengetikan.swSpaceFix.isChecked = prefs.spaceAutoFix
        pgPengetikan.swSpaceFix.setOnCheckedChangeListener { _, v -> prefs.spaceAutoFix = v; sendRefreshBroadcast() }

        // RONDE 18: Tanda Baca Otomatis + modenya (Per Kalimat / Per Paragraf).
        pgPengetikan.swAutoBang.isChecked = prefs.autoBangReq
        pgPengetikan.swAutoBang.setOnCheckedChangeListener { _, v -> prefs.autoBangReq = v; sendRefreshBroadcast() }
        pgPengetikan.swAutoPunct.isChecked = prefs.autoPunctTyping
        pgPengetikan.swAutoPunct.setOnCheckedChangeListener { _, v -> prefs.autoPunctTyping = v; sendRefreshBroadcast() }
        val apModeLabels = listOf("Per Kalimat", "Per Paragraf")
        val apModeIds = listOf("kalimat", "paragraf")
        pgPengetikan.spAutoPunctMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, apModeLabels)
        pgPengetikan.spAutoPunctMode.setSelection(apModeIds.indexOf(prefs.autoPunctMode).coerceAtLeast(0))
        pgPengetikan.spAutoPunctMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.autoPunctMode = apModeIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // RONDE 4: terjemahan ketikan hanya dari saklar khususnya ini
        // (bawaan mati), tidak lagi ikut saklar terjemahan suara.
        pgTerjemahan.swTranslateTyping.isChecked = prefs.translateTyping
        pgTerjemahan.swTranslateTyping.setOnCheckedChangeListener { _, v -> prefs.translateTyping = v; sendRefreshBroadcast() }

        // RONDE 17: pemilih Mode Terjemahan Ketikan — Per Kata / Per Paragraf.
        val trModeLabels = listOf("Per Kata", "Per Paragraf")
        val trModeIds = listOf("kata", "paragraf")
        pgTerjemahan.spTranslateMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, trModeLabels)
        pgTerjemahan.spTranslateMode.setSelection(trModeIds.indexOf(prefs.translateMode).coerceAtLeast(0))
        pgTerjemahan.spTranslateMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) { prefs.translateMode = trModeIds[pos]; sendRefreshBroadcast() }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // BARU: auto-kembali ke ABC setelah ketik simbol
        pgTampilan.swAutoReturnAbc.isChecked = prefs.autoReturnAbc
        pgTampilan.swAutoReturnAbc.setOnCheckedChangeListener { _, v -> prefs.autoReturnAbc = v; sendRefreshBroadcast() }

        // Pilihan bahasa sumber & tujuan: SELURUH bahasa ML Kit (ronde 5).
        // Pemilih yang sama tampil di menu Terjemahan DAN menu Unduhan —
        // keduanya membaca/menulis preferensi yang sama (satu sumber
        // kebenaran) dan saling disamakan posisinya.
        val langs = TranslationManager.languages
        // Nilai lama yang tidak didukung ML Kit dikembalikan dengan aman
        // ke bawaan (id->en) agar pemilih dan mesin selalu sepakat.
        if (langs.none { it.first == prefs.sourceLang }) prefs.sourceLang = "id"
        if (langs.none { it.first == prefs.targetLang }) prefs.targetLang = "en"
        val labels = langs.map { "${it.second} (${it.first})" }

        pgTerjemahan.spSourceLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        pgTerjemahan.spTargetLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        pgUnduhan.spDlSourceLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        pgUnduhan.spDlTargetLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)

        pgTerjemahan.spSourceLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                if (syncingLang) return
                prefs.sourceLang = langs[pos].first; syncLangSpinnerSelections(); sendRefreshBroadcast()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        pgTerjemahan.spTargetLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                if (syncingLang) return
                prefs.targetLang = langs[pos].first; syncLangSpinnerSelections()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        pgUnduhan.spDlSourceLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                if (syncingLang) return
                prefs.sourceLang = langs[pos].first; syncLangSpinnerSelections(); sendRefreshBroadcast()
                refreshDownloadPage()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        pgUnduhan.spDlTargetLang.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, p2: Long) {
                if (syncingLang) return
                prefs.targetLang = langs[pos].first; syncLangSpinnerSelections()
                refreshDownloadPage()
            }
            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }
        syncLangSpinnerSelections()
    }

    override fun onResume() { super.onResume(); refreshSetupUI() }
}
