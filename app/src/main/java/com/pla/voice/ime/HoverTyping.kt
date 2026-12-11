package com.pla.voice.ime

/**
 * RONDE 21: mesin keputusan KETIK JELAJAH ala Gboard untuk pemakai
 * pembaca layar (TalkBack/CSR dengan jelajah sentuh / explore by
 * touch).
 *
 * Latar (investigasi laporan "keyboard masih dua ketukan" di HP
 * dengan pembaca layar aktif): bila jelajah sentuh aktif, sentuhan
 * mentah TIDAK PERNAH sampai ke jendela keyboard — sentuhan pertama
 * hanya memfokuskan + membacakan tombol lewat aksesibilitas, dan
 * ketukan kedua baru menghasilkan ACTION_CLICK. Jadi bagi pemakai
 * pembaca layar seperti itu, tombol SELALU terasa dua ketukan, dan
 * pengaturan ketuk-dua di aplikasi tidak mengubah apa pun.
 *
 * Gboard lolos dari masalah ini dengan ketik jelajah: jari digeser
 * di atas tombol (tombol yang dilewati dibacakan), dan huruf terketik
 * saat jari DIANGKAT dari tombol terakhir. Android menyampaikan
 * gerakan itu ke aplikasi sebagai event HOVER: HOVER_ENTER saat jari
 * masuk wilayah tombol, HOVER_EXIT saat jari keluar — baik karena
 * GESER ke tombol lain maupun karena DIANGKAT.
 *
 * Kelas ini murni Kotlin (tanpa Android) supaya logikanya bisa
 * dibuktikan dengan unit test JVM. TwoFingerButton hanya meneruskan
 * event hover ke sini; penjadwal disuntikkan dari Handler Android.
 *
 * Aturan keputusan:
 * - enter(id): batalkan commit tertunda milik tombol sebelumnya;
 *   tombol ini menjadi tombol aktif dan callback commit-nya disimpan.
 * - exit(id tombol aktif): jadwalkan commit sesudah [liftDelayMs].
 *   Bila dalam jeda itu ada enter tombol lain (jari GESER), commit
 *   dibatalkan oleh enter tersebut — yang terketik hanya tombol
 *   terakhir saat jari benar-benar diangkat.
 * - exit(id bukan tombol aktif): abaikan (exit basi sesudah pilihan
 *   sudah pindah — urutan exit/enter antar-framework bisa terbalik).
 * - Bila [enabled] mati, tidak ada commit apa pun, selamanya.
 *
 * RONDE 23 (laporan Lutfi: mengetik di Samsung-nya terasa delay
 * sesudah ronde 21): deteksi jelajah sentuh saja TIDAK cukup untuk
 * menyalakan ketik jelajah. Pembaca layar seperti CSR bisa saja
 * melaporkan jelajah sentuh aktif TAPI tetap meneruskan sentuhan
 * mentah ke keyboard — di HP seperti itu jalur sentuh langsung
 * sudah bekerja (huruf terketik saat jari MENYENTUH), dan hover
 * yang ikut campur hanya menambah pekerjaan per ketukan (permintaan
 * fokus aksesibilitas tiap hover masuk + commit tertunda 90 ms),
 * terasa sebagai delay. Karena itu ada KUNCI SENTUH LANGSUNG:
 * begitu satu ACTION_DOWN sungguhan terbukti sampai ke tombol
 * ([noteDirectTouch]), ketik jelajah menjadi lumpuh total —
 * enter/exit tidak melakukan apa pun. Di HP yang sentuhannya
 * benar-benar dicegat pembaca layar (kasus Singgih), ACTION_DOWN
 * tidak pernah sampai, kunci tidak pernah terkunci, dan ketik
 * jelajah bekerja seperti ronde 21.
 *
 * RONDE 26 (laporan Lutfi: masih belum cepat, huruf sebelumnya
 * masih "terbayang"): kunci ronde 23 dibuka lagi tiap sesi
 * masukan baru, dan banyak aplikasi memulai ulang masukan
 * berkali-kali — jendela campur-tangan hover terbuka terus.
 * Sekarang bukti sentuh langsung disimpan permanen
 * ([onDirectTouchProven] -> Prefs.directTouchProven) dan keputusan
 * menyala/tidaknya ketik jelajah diambil ExploreTypingPolicy;
 * kunci di kelas ini tinggal lapis kedua dalam proses yang sama.
 * [resetDirectTouchLatch] hanya dipakai bila pengguna memaksa
 * ketik jelajah Selalu aktif di pengaturan.
 */
class HoverTyping(
    private val schedule: (delayMs: Long, action: () -> Unit) -> Any,
    private val cancel: (token: Any) -> Unit,
    private val liftDelayMs: Long = LIFT_DELAY_MS
) {
    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) reset()
        }

    private var activeId: Int = NO_ID
    private var activeCommit: (() -> Unit)? = null
    private var pendingToken: Any? = null

    /**
     * RONDE 23: true bila sentuhan langsung terbukti sampai ke
     * tombol pada sesi masukan ini — ketik jelajah lumpuh total
     * selama kunci ini terkunci (lihat catatan kelas).
     */
    var directTouchSeen: Boolean = false
        private set

    /**
     * RONDE 26: dipanggil sekali saat kunci pertama kali terkunci,
     * supaya bukti sentuh langsung bisa disimpan PERMANEN oleh
     * service (Prefs.directTouchProven). Tanpa ini kunci hanya hidup
     * selama proses dan dibuka lagi tiap sesi masukan — jendela
     * campur-tangan hover yang membuat huruf sebelumnya masih
     * "terbayang" saat mengetik (laporan Lutfi, 12 Des 2026).
     */
    var onDirectTouchProven: (() -> Unit)? = null

    /**
     * RONDE 26: bila pengguna memaksa ketik jelajah Selalu aktif di
     * pengaturan, kunci dimatikan — sentuhan langsung yang sesekali
     * lolos tidak boleh mematikan hover yang memang diminta pengguna.
     */
    var latchEnabled: Boolean = true

    /**
     * Catat bahwa ACTION_DOWN sungguhan sampai ke sebuah tombol:
     * jalur sentuh langsung bekerja, jadi hover tidak boleh ikut
     * campur lagi. Commit hover yang sedang tertunda dibatalkan
     * agar tidak ada huruf ganda 90 ms kemudian.
     */
    fun noteDirectTouch() {
        if (!latchEnabled || directTouchSeen) return
        directTouchSeen = true
        reset()
        onDirectTouchProven?.invoke()
    }

    /** Buka kunci sentuh langsung (sesi masukan baru / keadaan jelajah sentuh berubah). */
    fun resetDirectTouchLatch() {
        directTouchSeen = false
        reset()
    }

    /** Hover masuk tombol [id]; [commit] dijalankan bila jari diangkat dari tombol ini. */
    fun enter(id: Int, commit: () -> Unit) {
        if (!enabled || directTouchSeen) return
        cancelPending()
        activeId = id
        activeCommit = commit
    }

    /** Hover keluar tombol [id] — geser atau angkat; keputusan diambil sesudah jeda geser. */
    fun exit(id: Int) {
        if (!enabled || directTouchSeen) return
        if (id != activeId) return
        val commit = activeCommit ?: return
        cancelPending()
        pendingToken = schedule(liftDelayMs) {
            pendingToken = null
            // Commit HANYA bila tombol aktif tidak berubah selama
            // jeda: artinya jari benar-benar diangkat di sini, bukan
            // geser ke tombol lain (enter tombol lain sudah
            // membatalkan token ini dan mengganti tombol aktif).
            if (enabled && !directTouchSeen && activeId == id) {
                activeId = NO_ID
                activeCommit = null
                commit()
            }
        }
    }

    /** Batalkan keadaan hover tombol [id] bila ia yang sedang aktif (mis. tombol dilepas dari jendela). */
    fun cancelIfActive(id: Int) {
        if (activeId == id) reset()
    }

    /** Lupakan semua keadaan hover tanpa commit. */
    fun reset() {
        cancelPending()
        activeId = NO_ID
        activeCommit = null
    }

    private fun cancelPending() {
        pendingToken?.let { cancel(it) }
        pendingToken = null
    }

    companion object {
        /**
         * Jeda bedakan GESER vs ANGKAT: enter tombol berikutnya saat
         * geser tiba dalam hitungan milidetik sesudah exit tombol
         * sebelumnya; 90 ms cukup longgar untuk itu, dan cukup
         * singkat agar huruf terasa terketik seketika saat diangkat.
         */
        const val LIFT_DELAY_MS = 90L
        private const val NO_ID = -1
    }
}
