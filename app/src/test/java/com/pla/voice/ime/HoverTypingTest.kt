package com.pla.voice.ime

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * RONDE 21: bukti komputer untuk logika ketik jelajah (HoverTyping).
 *
 * Penjadwal palsu dengan jam virtual: tugas dijadwalkan pada waktu
 * virtual dan hanya berjalan saat jam dimajukan melewatinya, dan
 * hanya bila tidak dibatalkan — persis kontrak Handler Android yang
 * dipakai TwoFingerButton (postDelayed / removeCallbacks).
 */
class HoverTypingTest {

    private class FakeScheduler {
        var now = 0L
        class Task(val at: Long, val action: () -> Unit) {
            var cancelled = false
            var done = false
        }
        val tasks = mutableListOf<Task>()
        fun schedule(delayMs: Long, action: () -> Unit): Any {
            val t = Task(now + delayMs, action)
            tasks += t
            return t
        }
        fun cancel(token: Any) { (token as? Task)?.cancelled = true }
        fun advance(ms: Long) {
            now += ms
            while (true) {
                val due = tasks.filter { !it.cancelled && !it.done && it.at <= now }
                    .minByOrNull { it.at } ?: break
                due.done = true
                due.action()
            }
        }
    }

    private fun newHover(s: FakeScheduler, enabled: Boolean = true): HoverTyping {
        val h = HoverTyping(schedule = s::schedule, cancel = s::cancel)
        h.enabled = enabled
        return h
    }

    @Test
    fun angkatJariMengetikSekali() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(HoverTyping.LIFT_DELAY_MS - 1)
        assertEquals(0, commits)
        s.advance(1)
        assertEquals(1, commits)
        s.advance(5000)
        assertEquals(1, commits)
    }

    @Test
    fun geserKeTombolLainMembatalkanCommitSebelumnya() {
        val s = FakeScheduler()
        val h = newHover(s)
        var a = 0; var b = 0
        h.enter(1) { a++ }
        h.exit(1)
        s.advance(30) // masih dalam jeda geser
        h.enter(2) { b++ } // jari geser masuk tombol lain
        h.exit(2)
        s.advance(5000)
        assertEquals(0, a)
        assertEquals(1, b)
    }

    @Test
    fun exitBasiDariTombolLamaDiabaikan() {
        val s = FakeScheduler()
        val h = newHover(s)
        var a = 0; var b = 0
        h.enter(1) { a++ }
        h.enter(2) { b++ } // enter tombol baru tiba SEBELUM exit tombol lama
        h.exit(1)          // exit basi — harus diabaikan
        h.exit(2)
        s.advance(5000)
        assertEquals(0, a)
        assertEquals(1, b)
    }

    @Test
    fun matiTidakPernahCommit() {
        val s = FakeScheduler()
        val h = newHover(s, enabled = false)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(5000)
        assertEquals(0, commits)
    }

    @Test
    fun masukKeluarMasukTombolSamaCommitSekaliDiAngkatTerakhir() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(30)
        h.enter(1) { commits++ } // jari kembali ke tombol yang sama
        h.exit(1)
        s.advance(5000)
        assertEquals(1, commits)
    }

    @Test
    fun batalSaatTombolDilepasDariJendela() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)
        h.cancelIfActive(1)
        s.advance(5000)
        assertEquals(0, commits)
    }

    // RONDE 23: kunci sentuh langsung — di HP yang sentuhannya
    // diteruskan pembaca layar (kasus Samsung Lutfi), hover tidak
    // boleh ikut campur sama sekali.
    @Test
    fun sentuhLangsungMelumpuhkanHover() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.noteDirectTouch()
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(5000)
        assertEquals(0, commits)
    }

    @Test
    fun sentuhLangsungMembatalkanCommitHoverTertunda() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)               // commit hover terjadwal (jari diangkat)
        s.advance(30)           // belum waktunya
        h.noteDirectTouch()     // ternyata sentuhan langsung sampai juga
        s.advance(5000)
        assertEquals(0, commits) // tidak ada huruf ganda
    }

    @Test
    fun kunciDibukaHoverBekerjaLagi() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.noteDirectTouch()
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(5000)
        assertEquals(0, commits)
        h.resetDirectTouchLatch()   // sesi masukan baru
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(5000)
        assertEquals(1, commits)
    }

    @Test
    fun mematikanDiTengahGesturMembatalkan() {
        val s = FakeScheduler()
        val h = newHover(s)
        var commits = 0
        h.enter(1) { commits++ }
        h.exit(1)
        h.enabled = false
        s.advance(5000)
        assertEquals(0, commits)
    }

    @Test
    fun buktiSentuhLangsungDilaporkanSekaliSaja() {
        // RONDE 26: callback bukti permanen hanya sekali, supaya
        // service menyimpannya ke Prefs satu kali saja.
        val s = FakeScheduler()
        val h = newHover(s)
        var laporan = 0
        h.onDirectTouchProven = { laporan++ }
        h.noteDirectTouch()
        h.noteDirectTouch()
        h.noteDirectTouch()
        assertEquals(1, laporan)
    }

    @Test
    fun kunciDimatikanSentuhLangsungTidakMelumpuhkanHover() {
        // RONDE 26: mode Selalu aktif — sentuhan langsung yang lolos
        // tidak boleh mematikan ketik jelajah yang diminta pengguna.
        val s = FakeScheduler()
        val h = newHover(s)
        h.latchEnabled = false
        var commits = 0
        var laporan = 0
        h.onDirectTouchProven = { laporan++ }
        h.noteDirectTouch()
        h.enter(1) { commits++ }
        h.exit(1)
        s.advance(5000)
        assertEquals(1, commits)
        assertEquals(0, laporan)
    }
}
