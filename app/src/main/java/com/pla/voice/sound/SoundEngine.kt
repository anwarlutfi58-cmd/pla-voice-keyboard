package com.pla.voice.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import com.pla.voice.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Mesin bunyi ketik. Semua contoh suara berupa berkas WAV bawaan di
 * res/raw (satu berkas per gaya, nama berkas = ID gaya — kecuali gaya
 * "default" yang berkasnya klik_default.wav karena AAPT melarang nama
 * sumber daya "default" — durasi 1 detik).
 *
 * PERBAIKAN RONDE 3 (bunyi tetap tidak keluar di perangkat nyata walau
 * saklar menyala). Kelemahan rantai lama yang terbukti dari kode:
 * 1. Hanya SATU contoh (gaya aktif) yang dimuat; contoh lain dibuang
 *    (unload) setiap ganti gaya. Bila pemuatan contoh aktif gagal di
 *    perangkat (listener status != 0), loadedId menjadi -1 dan play()
 *    mengembalikan false, sehingga tombol jatuh ke
 *    AudioManager.playSoundEffect(FX_KEY_CLICK) — bunyi sistem yang
 *    digerbang setelan "suara sentuh" HP. Bila setelan itu mati (umum
 *    terjadi), hasilnya DIAM TOTAL dan tidak ada pemulihan apa pun:
 *    pemuatan hanya dicoba lagi bila input view kebetulan dibuat ulang.
 * 2. play() tidak memeriksa hasil streamId dan tidak punya pemulihan:
 *    sekali contoh hilang, semua ketukan berikutnya diam.
 *
 * Rantai baru:
 * - SoundPool dibuat SEKALI (init) dan menetap selama proses hidup;
 *   tidak dibuat ulang per panel dan tidak dibongkar saat ganti gaya.
 * - SEMUA gaya dimuat di muka saat init dan tidak pernah di-unload;
 *   ganti gaya hanya mengganti contoh aktif.
 * - play() memeriksa streamId. Bila contoh aktif belum siap, ketukan
 *   disimpan dan diputar begitu contoh selesai dimuat. Bila contoh
 *   gagal/hilang, play() MEMICU PEMUATAN ULANG dan menyimpan ketukan
 *   itu (pemulihan nyata), bukan diam. Hasil play() berupa PlayResult
 *   supaya pemanggil hanya memakai fallback bunyi sistem bila mesin
 *   bunyi benar-benar tidak ada (pool null).
 * - playTest() memakai jalur yang PERSIS sama (init -> contoh gaya
 *   aktif -> play) untuk tombol "Uji Bunyi Ketik" di pengaturan, dengan
 *   callback hasil akhir (berhasil/gagal) dari listener pemuatan.
 */
object SoundEngine {

    data class SoundStyle(val id: String, val label: String)

    val styles = listOf(
        SoundStyle("default", "Default Android"),
        SoundStyle("mechanical", "Mekanik (Laptop)"),
        SoundStyle("soft", "Halus (Gboard)"),
        SoundStyle("wood", "Kayu (Mesin Tik)"),
        SoundStyle("water_drop", "Tetesan Air 💧"),
        SoundStyle("water_flow", "Air Mengalir 🌊"),
        SoundStyle("bubble", "Gelembung 🫧"),
        // RONDE 6: gaya tambahan atas permintaan Lutfi ("kurang banyak")
        // + gaya Ombak khusus: desis noise tersaring yang mengembang
        // lalu surut seperti debur ombak — berbeda dari water_flow yang
        // alirannya rata. ID lama tidak berubah; preferensi tersimpan
        // pengguna tetap sah.
        SoundStyle("ombak", "Ombak 🌊"),
        SoundStyle("typewriter", "Mesin Tik"),
        SoundStyle("bamboo", "Bambu"),
        SoundStyle("rain", "Hujan 🌧"),
        SoundStyle("pop", "Pop"),
        SoundStyle("paper", "Kertas"),
        SoundStyle("marble", "Kelereng"),
        // RONDE 17: 16 gaya NYATA tambahan (permintaan Lutfi: lebih
        // banyak, semuanya seperti bunyi benda aslinya — bukan gimik).
        // Semuanya bunyi ketikan/peralatan tulis sungguhan: keluarga
        // saklar keyboard mekanik, thock/creamy, membran, laptop,
        // sampai pulpen, pensil, dan pegas jadul. Berkasnya disintesis
        // mengikuti ciri fisik bunyi aslinya (klik saklar, resonansi
        // badan, bunyi pegas) dan diverifikasi spektrumnya satu-satu.
        SoundStyle("saklar_biru", "Saklar Biru (Klik Nyaring)"),
        SoundStyle("saklar_cokelat", "Saklar Cokelat (Sentuh Lembut)"),
        SoundStyle("saklar_merah", "Saklar Merah (Linear Halus)"),
        SoundStyle("saklar_hitam", "Saklar Hitam (Berat Dalam)"),
        SoundStyle("saklar_kuning", "Saklar Kuning (Cepat Ringan)"),
        SoundStyle("thock", "Thock Dalam"),
        SoundStyle("creamy", "Creamy Lembut"),
        SoundStyle("membran", "Membran Karet"),
        SoundStyle("laptop", "Laptop Tipis"),
        SoundStyle("kaca", "Ketuk Layar Kaca"),
        SoundStyle("pulpen", "Klik Pulpen"),
        SoundStyle("pensil", "Pensil di Kertas"),
        SoundStyle("kalkulator", "Tombol Kalkulator"),
        SoundStyle("tik_listrik", "Mesin Tik Listrik"),
        SoundStyle("model_m", "Pegas Jadul (Buckling Spring)"),
        SoundStyle("spasi", "Tombol Spasi Lebar"),
        // RONDE 18: bunyi DUNIA NYATA (permintaan Lutfi: harus seperti
        // aslinya, mis. pedang harus seperti pedang samurai sungguhan).
        // Tiap berkas disintesis dari ciri fisik bunyi aslinya:
        // pedang = desis ayunan + denting logam; koin = denting dua
        // nada memantul; ritsleting = klik gigi-gigi berurutan; dst.
        SoundStyle("pedang", "Pedang Samurai"),
        SoundStyle("kunci", "Kunci Berdenting"),
        SoundStyle("koin", "Koin Jatuh"),
        SoundStyle("ritsleting", "Ritsleting"),
        SoundStyle("lonceng", "Lonceng Kecil"),
        SoundStyle("palu_kayu", "Palu Kayu"),
        SoundStyle("rantai", "Rantai Besi"),
        SoundStyle("sobek_kertas", "Sobek Kertas"),
        // KELUARGA STEREO POSISI TOMBOL (permintaan Lutfi, menggantikan
        // stereo geser memantul yang terasa seperti 3D dan tidak
        // natural): arah bunyi mengikuti POSISI tombol yang ditekan —
        // tombol di kiri papan (a, huruf besar) berbunyi di kuping
        // kiri, makin ke kanan makin ke tengah, dan tombol paling
        // kanan (p, l, hapus, enter) mentok di kuping kanan, persis
        // bunyi papan ketik sungguhan. Terasa jelas saat memakai
        // handset. Lutfi juga meminta pilihannya JANGAN hanya satu —
        // keluarga ini berisi beberapa bunyi berbeda.
        SoundStyle("stereo_geser", "Stereo Posisi Tombol — Saklar Biru (Handset)"),
        SoundStyle("stereo_mekanik", "Stereo Posisi Tombol — Mekanik (Handset)"),
        SoundStyle("stereo_kayu", "Stereo Posisi Tombol — Kayu Mesin Tik (Handset)"),
        SoundStyle("stereo_halus", "Stereo Posisi Tombol — Halus (Handset)"),
        SoundStyle("stereo_thock", "Stereo Posisi Tombol — Thock (Handset)"),
        SoundStyle("stereo_pop", "Stereo Posisi Tombol — Pop (Handset)"),
        // RONDE 18: keluarga stereo posisi bertambah bunyi dunia nyata.
        SoundStyle("stereo_pedang", "Stereo Posisi Tombol — Pedang Samurai (Handset)"),
        SoundStyle("stereo_kunci", "Stereo Posisi Tombol — Kunci Berdenting (Handset)"),
        SoundStyle("stereo_koin", "Stereo Posisi Tombol — Koin Jatuh (Handset)"),
        SoundStyle("stereo_ritsleting", "Stereo Posisi Tombol — Ritsleting (Handset)"),
        SoundStyle("stereo_lonceng", "Stereo Posisi Tombol — Lonceng Kecil (Handset)"),
        SoundStyle("stereo_palu", "Stereo Posisi Tombol — Palu Kayu (Handset)"),
        SoundStyle("stereo_rantai", "Stereo Posisi Tombol — Rantai Besi (Handset)"),
        SoundStyle("stereo_sobek", "Stereo Posisi Tombol — Sobek Kertas (Handset)")
    )

    enum class PlayResult { PLAYED, QUEUED, FAILED }

    private var soundPool: SoundPool? = null
    private var appContext: Context? = null

    // sampleId per gaya; -1 = belum/gagal dimuat.
    private val sampleIds = ConcurrentHashMap<String, Int>()
    private val readyStyles = ConcurrentHashMap.newKeySet<String>()
    private val failedStyles = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var currentStyle: String = ""
        private set

    @Volatile
    private var initialized = false

    // Ketukan yang datang saat contoh belum siap: disimpan (volume +
    // waktu) dan diputar begitu contoh selesai dimuat, bila masih segar.
    @Volatile
    private var pendingVolume: Float = -1f
    private var pendingPan: Float = 0f
    @Volatile
    private var pendingAtMs: Long = 0L

    // Callback satu kali untuk tombol uji bunyi di pengaturan.
    @Volatile
    private var testCallback: ((Boolean) -> Unit)? = null
    @Volatile
    private var testStyle: String? = null

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()
        soundPool = pool
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            onSampleLoaded(sampleId, status)
        }
        initialized = true
        // Muat SEMUA gaya di muka supaya contoh selalu siap dan ganti
        // gaya tidak pernah membongkar contoh lain.
        for (style in styles) loadSample(style.id)
    }

    private fun onSampleLoaded(sampleId: Int, status: Int) {
        val styleId = sampleIds.entries.firstOrNull { it.value == sampleId }?.key ?: return
        val pool = soundPool ?: return
        if (status != 0) {
            // Contoh gagal dimuat: tandai gagal. play() berikutnya akan
            // memicu pemuatan ulang (pemulihan), bukan diam permanen.
            sampleIds[styleId] = -1
            failedStyles.add(styleId)
            readyStyles.remove(styleId)
            if (testStyle == styleId) {
                testStyle = null
                val cb = testCallback; testCallback = null
                cb?.invoke(false)
            }
            return
        }
        failedStyles.remove(styleId)
        readyStyles.add(styleId)
        // Putar ketukan yang menunggu contoh gaya aktif ini.
        if (styleId == currentStyle) {
            val vol = pendingVolume
            if (vol > 0f && SystemClock.uptimeMillis() - pendingAtMs <= 500L) {
                pendingVolume = -1f
                val (lv, rv) = panVolumes(vol, styleId, pendingPan)
                pendingPan = 0f
                try { pool.play(sampleId, lv, rv, 1, 0, 1f) } catch (_: Exception) {}
            }
        }
        if (testStyle == styleId) {
            testStyle = null
            val cb = testCallback; testCallback = null
            cb?.invoke(true)
        }
    }

    /**
     * ID sumber daya raw untuk gaya ini. Nama berkas mengikuti ID gaya,
     * kecuali "default": AAPT menolak nama sumber daya "default" (kata
     * kunci Java), jadi berkasnya bernama klik_default.wav. Dirujuk
     * langsung lewat R.raw supaya terperiksa saat kompilasi, untuk SEMUA
     * jalur (service, pengaturan, dan perubahan gaya).
     */
    private fun rawResId(styleId: String): Int = when (styleId) {
        "default" -> R.raw.klik_default
        "mechanical" -> R.raw.mechanical
        "soft" -> R.raw.soft
        "wood" -> R.raw.wood
        "water_drop" -> R.raw.water_drop
        "water_flow" -> R.raw.water_flow
        "bubble" -> R.raw.bubble
        "ombak" -> R.raw.ombak
        "typewriter" -> R.raw.typewriter
        "bamboo" -> R.raw.bamboo
        "rain" -> R.raw.rain
        "pop" -> R.raw.pop
        "paper" -> R.raw.paper
        "marble" -> R.raw.marble
        "saklar_biru" -> R.raw.saklar_biru
        "saklar_cokelat" -> R.raw.saklar_cokelat
        "saklar_merah" -> R.raw.saklar_merah
        "saklar_hitam" -> R.raw.saklar_hitam
        "saklar_kuning" -> R.raw.saklar_kuning
        "thock" -> R.raw.thock
        "creamy" -> R.raw.creamy
        "membran" -> R.raw.membran
        "laptop" -> R.raw.laptop
        "kaca" -> R.raw.kaca
        "pulpen" -> R.raw.pulpen
        "pensil" -> R.raw.pensil
        "kalkulator" -> R.raw.kalkulator
        "tik_listrik" -> R.raw.tik_listrik
        "model_m" -> R.raw.model_m
        "spasi" -> R.raw.spasi
        "stereo_geser" -> R.raw.saklar_biru
        "stereo_mekanik" -> R.raw.mechanical
        "stereo_kayu" -> R.raw.wood
        "stereo_halus" -> R.raw.soft
        "stereo_thock" -> R.raw.thock
        "stereo_pop" -> R.raw.pop
        "pedang" -> R.raw.pedang
        "kunci" -> R.raw.kunci
        "koin" -> R.raw.koin
        "ritsleting" -> R.raw.ritsleting
        "lonceng" -> R.raw.lonceng
        "palu_kayu" -> R.raw.palu_kayu
        "rantai" -> R.raw.rantai
        "sobek_kertas" -> R.raw.sobek_kertas
        "stereo_pedang" -> R.raw.pedang
        "stereo_kunci" -> R.raw.kunci
        "stereo_koin" -> R.raw.koin
        "stereo_ritsleting" -> R.raw.ritsleting
        "stereo_lonceng" -> R.raw.lonceng
        "stereo_palu" -> R.raw.palu_kayu
        "stereo_rantai" -> R.raw.rantai
        "stereo_sobek" -> R.raw.sobek_kertas
        else -> R.raw.klik_default
    }

    /** Muat (atau muat ulang) contoh satu gaya. Mengembalikan sampleId > 0 bila permintaan muat diterima. */
    private fun loadSample(styleId: String): Int {
        val pool = soundPool ?: return -1
        val ctx = appContext ?: return -1
        val existing = sampleIds[styleId] ?: -1
        if (existing > 0) return existing
        val id = try {
            pool.load(ctx, rawResId(styleId), 1)
        } catch (_: Exception) { 0 }
        // SoundPool.load() mengembalikan 0 bila GAGAL: perlakukan sebagai
        // -1 (belum termuat) agar pemuatan bisa dicoba lagi, bukan macet.
        sampleIds[styleId] = if (id != 0) id else -1
        if (id == 0) failedStyles.add(styleId)
        return sampleIds[styleId] ?: -1
    }

    /** Tetapkan gaya aktif. Contoh semua gaya sudah dimuat di muka, jadi ini hanya mengganti pilihan. */
    fun loadStyle(context: Context, styleId: String) {
        if (!initialized) init(context)
        currentStyle = styleId
        // Pastikan contoh gaya aktif benar-benar sedang dimuat (memulihkan
        // diri bila pemuatan awal gagal).
        if ((sampleIds[styleId] ?: -1) <= 0) loadSample(styleId)
        pendingVolume = -1f
    }

    /**
     * Putar bunyi gaya aktif.
     * - PLAYED: contoh diputar sekarang (streamId valid).
     * - QUEUED: contoh belum siap/sedang dimuat ulang; ketukan disimpan
     *   dan akan diputar begitu contoh siap. Pemanggil TIDAK memakai
     *   fallback bunyi sistem (menghindari bunyi ganda dan FX_KEY_CLICK
     *   yang bisa mati karena setelan "suara sentuh" sistem).
     * - FAILED: SoundPool tidak ada sama sekali; pemanggil boleh memakai
     *   fallback bunyi sistem.
     */
    /** ID gaya yang termasuk keluarga stereo posisi tombol. */
    private val stereoStyleIds = setOf("stereo_geser", "stereo_mekanik", "stereo_kayu", "stereo_halus", "stereo_thock", "stereo_pop",
        "stereo_pedang", "stereo_kunci", "stereo_koin", "stereo_ritsleting", "stereo_lonceng", "stereo_palu", "stereo_rantai", "stereo_sobek")

    fun isStereoStyle(styleId: String): Boolean = styleId in stereoStyleIds

    /**
     * (volume kiri, volume kanan) untuk satu ketukan. [pan] adalah
     * posisi tombol di papan: -1 = paling kiri, 0 = tengah, +1 =
     * paling kanan (dihitung tombol dari letaknya sendiri). Gaya
     * non-stereo mengabaikan pan dan tetap mono seimbang seperti
     * sebelumnya.
     */
    private fun panVolumes(volume01: Float, styleId: String, pan: Float): Pair<Float, Float> {
        if (styleId !in stereoStyleIds) return volume01 to volume01
        val p = pan.coerceIn(-1f, 1f)
        val left = if (p < 0f) volume01 else volume01 * (1f - p)
        val right = if (p > 0f) volume01 else volume01 * (1f + p)
        return left to right
    }

    fun play(volume01: Float): PlayResult = play(volume01, 0f)

    /**
     * Putar bunyi gaya aktif; [pan] posisi tombol (-1 kiri .. +1
     * kanan) hanya berpengaruh pada keluarga stereo.
     */
    fun play(volume01: Float, pan: Float): PlayResult {
        if (volume01 <= 0f) return PlayResult.FAILED
        val pool = soundPool ?: return PlayResult.FAILED
        val styleId = currentStyle.ifEmpty { "default" }
        val id = sampleIds[styleId] ?: -1
        if (id > 0 && styleId in readyStyles) {
            val (lv, rv) = panVolumes(volume01, styleId, pan)
            val streamId = try { pool.play(id, lv, rv, 1, 0, 1f) } catch (_: Exception) { 0 }
            if (streamId != 0) return PlayResult.PLAYED
            // streamId 0 = putar ditolak: pulihkan dengan memuat ulang
            // contoh dan menyimpan ketukan ini untuk diputar saat siap.
            readyStyles.remove(styleId)
            sampleIds[styleId] = -1
            loadSample(styleId)
            pendingVolume = volume01
            pendingPan = pan
            pendingAtMs = SystemClock.uptimeMillis()
            return PlayResult.QUEUED
        }
        // Contoh belum siap atau pernah gagal: picu (ulang) pemuatan dan
        // simpan ketukan ini — pemulihan nyata, bukan diam.
        if (id <= 0) loadSample(styleId)
        pendingVolume = volume01
        pendingPan = pan
        pendingAtMs = SystemClock.uptimeMillis()
        return PlayResult.QUEUED
    }

    /**
     * Jalur uji untuk tombol "Uji Bunyi Ketik" di pengaturan: memakai
     * rantai yang PERSIS sama seperti tombol keyboard (init -> contoh
     * gaya aktif -> play). [onResult] dipanggil tepat satu kali:
     * true bila bunyi benar-benar diputar (sekarang atau begitu contoh
     * selesai dimuat), false bila jalur bunyi gagal total.
     */
    fun playTest(context: Context, styleId: String, volume01: Float, onResult: (Boolean) -> Unit) {
        if (!initialized) init(context)
        if (volume01 <= 0f) { onResult(false); return }
        loadStyle(context, styleId)
        if (isStereoStyle(styleId)) {
            // Uji stereo posisi: bunyikan lima ketukan pada posisi
            // kiri penuh, kiri tengah, tengah, kanan tengah, kanan
            // penuh — persis perjalanan jari dari a sampai p —
            // supaya Lutfi mendengar bunyinya benar-benar berpindah
            // mengikuti posisi, bukan efek 3D yang memantul acak.
            val pans = floatArrayOf(-1f, -0.5f, 0f, 0.5f, 1f)
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            var played = false
            for (i in pans.indices) {
                handler.postDelayed({
                    if (play(volume01, pans[i]) == PlayResult.PLAYED) played = true
                    if (i == pans.lastIndex) onResult(played)
                }, i * 160L)
            }
            return
        }
        when (play(volume01)) {
            PlayResult.PLAYED -> onResult(true)
            PlayResult.FAILED -> onResult(false)
            PlayResult.QUEUED -> {
                // Tunggu hasil pemuatan contoh gaya ini dari listener.
                testStyle = styleId
                testCallback = onResult
                // Balapan: contoh bisa saja selesai dimuat di antara
                // play() dan pendaftaran callback ini. Periksa ulang —
                // bila sudah siap, putar sekarang dan laporkan berhasil.
                if (styleId in readyStyles) {
                    testStyle = null
                    testCallback = null
                    val vol = pendingVolume
                    pendingVolume = -1f
                    val id = sampleIds[styleId] ?: -1
                    val pool = soundPool
                    val ok = if (pool != null && id > 0) {
                        try { pool.play(id, volume01, volume01, 1, 0, 1f) != 0 } catch (_: Exception) { false }
                    } else vol > 0f // ketukan menunggu sudah diputar listener
                    onResult(ok)
                }
            }
        }
    }

    fun isCustomStyle(styleId: String): Boolean = styleId != "default"

    @Synchronized
    fun release() {
        try { soundPool?.release() } catch (_: Exception) {}
        soundPool = null
        appContext = null
        sampleIds.clear()
        readyStyles.clear()
        failedStyles.clear()
        currentStyle = ""
        pendingVolume = -1f
        testCallback = null
        testStyle = null
        initialized = false
    }
}
