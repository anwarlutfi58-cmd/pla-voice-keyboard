package com.pla.voice.smart

/**
 * RONDE 10 (perintah Lutfi): panel tanda baca disusun menjadi DUA
 * halaman di samping halaman huruf (tiga mode berputar: Huruf ->
 * Tanda Baca 1 -> Tanda Baca 2 -> Huruf), dengan set tanda baca
 * selengkap keyboard komputer — menulis di HP pun tanda bacanya
 * lengkap seperti di komputer.
 *
 * Halaman 1 = seluruh tanda baca inti keyboard komputer.
 * Halaman 2 = sisanya yang lebih jarang (mata uang, matematika,
 * tipografi, panah). Semua simbol yang sudah ada di versi lama
 * dipertahankan; satu-satunya yang tidak dibawa adalah empat
 * lambang kartu (♦ ♣ ♠ ♥) — bukan tanda baca dan tidak ada di
 * keyboard komputer.
 *
 * Baris ke-4 tiap halaman TIDAK didaftarkan di sini sebagai baris
 * biasa: baris itu menempati posisi tombol SHIFT di halaman huruf,
 * dan di halaman tanda baca posisi itu menjadi tombol pengalih
 * halaman (pola Gboard), diikuti simbol-simbol baris ke-4 lalu
 * tombol hapus — lihat VoiceImeService.createSymbolRow4().
 */
object SymbolPages {

    // RONDE 17 (permintaan Lutfi): susunan DITATA ULANG mengikuti
    // Google Keyboard (Gboard), bukan susunan keyboard komputer lagi.
    // Keluhan Lutfi: deretan tepat di bawah baris angka seharusnya
    // diawali tanda yang paling sering dipakai — kurung ( ), tanda
    // tambah +, tanda kurang -, dan kawanannya — seperti di Gboard.
    //
    // Halaman 1 (pola "?123" Gboard): angka di baris teratas, lalu
    // baris ( ) - + = @ # $ %, lalu * / \ | " ' : ; ! ?, dan baris
    // ke-4 (sesudah tombol pengalih di posisi bekas SHIFT) berisi
    // , . < > [ ] { } ^ ~ ` •.
    val page1 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("(", ")", "-", "+", "=", "@", "#", "$", "%", "&"),
        listOf("*", "/", "\\", "|", "\"", "'", ":", ";", "!", "?")
    )

    // Baris ke-4 halaman 1 (setelah tombol pengalih, sebelum hapus).
    val page1Row4 = listOf(",", ".", "<", ">", "[", "]", "{", "}", "^", "~", "`", "_")

    // Halaman 2 (pola "=\\<" Gboard): sisa tanda — mata uang,
    // matematika, tipografi, panah. TIDAK ada tanda lama yang
    // dikorbankan: seluruh set halaman 2 lama tetap ada, hanya
    // ditata ulang mengikuti urutan halaman 1 baru.
    val page2 = listOf(
        listOf("€", "£", "¥", "¢", "§", "©", "®", "™", "°", "•", "·", "«"),
        listOf("»", "¡", "¿", "÷", "×", "±", "½", "¼", "¾", "√", "π", "¶"),
        listOf("∆", "µ", "†", "‡", "‰", "‹", "›", "✓", "≤", "≥", "–", "—")
    )

    // Baris ke-4 halaman 2 (setelah tombol pengalih, sebelum hapus).
    val page2Row4 = listOf("≠", "≈", "∞", "∑", "∏", "∫", "Ω", "←", "↑", "→", "↓", "…")

    /**
     * Label tombol pengalih di posisi shift pada halaman [page].
     * RONDE 17 (pola Gboard): dari halaman 1 tertulis "=\\<" menuju
     * halaman 2; dari halaman 2 tertulis "?123" KEMBALI ke halaman 1
     * (bukan langsung ke huruf) — tombol pengalih memang untuk
     * berpindah ANTAR halaman tanda baca, supaya banyak tanda bisa
     * tertampung tanpa ada yang dikorbankan. Kembali ke huruf tetap
     * bisa lewat tombol mode di baris bawah.
     */
    fun switchLabel(page: Int): String = when (page) {
        1 -> "=\\<"
        else -> "?123"
    }

    /**
     * Nama tanda dalam bahasa Indonesia untuk deskripsi TalkBack
     * setiap tombol simbol. Angka tidak didaftarkan (pembaca layar
     * sudah membacanya sebagai angka dengan benar).
     */
    private val names = mapOf(
        "!" to "tanda seru",
        "@" to "tanda at",
        "#" to "tanda pagar",
        "$" to "tanda dolar",
        "%" to "tanda persen",
        "^" to "tanda sisipan",
        "&" to "tanda ampersand",
        "*" to "tanda bintang",
        "(" to "kurung buka",
        ")" to "kurung tutup",
        "-" to "tanda kurang",
        "=" to "tanda sama dengan",
        "_" to "garis bawah",
        "+" to "tanda tambah",
        "[" to "kurung siku buka",
        "]" to "kurung siku tutup",
        "{" to "kurung kurawal buka",
        "}" to "kurung kurawal tutup",
        ";" to "titik koma",
        ":" to "titik dua",
        "'" to "tanda petik tunggal",
        "\"" to "tanda petik ganda",
        "," to "koma",
        "." to "titik",
        "<" to "tanda lebih kecil",
        ">" to "tanda lebih besar",
        "/" to "garis miring",
        "?" to "tanda tanya",
        "\\" to "garis miring terbalik",
        "|" to "garis tegak",
        "`" to "tanda kutip terbalik",
        "~" to "tanda gelombang",
        "€" to "tanda euro",
        "£" to "tanda pound",
        "¥" to "tanda yen",
        "¢" to "tanda sen",
        "§" to "tanda pasal",
        "©" to "tanda hak cipta",
        "®" to "tanda merek terdaftar",
        "™" to "tanda merek dagang",
        "°" to "tanda derajat",
        "•" to "tanda titik tengah besar",
        "·" to "tanda titik tengah",
        "«" to "tanda petik sudut buka",
        "»" to "tanda petik sudut tutup",
        "¡" to "tanda seru terbalik",
        "¿" to "tanda tanya terbalik",
        "÷" to "tanda bagi",
        "×" to "tanda kali",
        "±" to "tanda tambah kurang",
        "½" to "satu per dua",
        "¼" to "satu per empat",
        "¾" to "tiga per empat",
        "–" to "tanda pisah pendek",
        "—" to "tanda pisah panjang",
        "…" to "tanda titik tiga",
        "√" to "tanda akar",
        "π" to "huruf pi",
        "¶" to "tanda paragraf",
        "∆" to "tanda delta",
        "µ" to "tanda mikro",
        "†" to "tanda belati",
        "‡" to "tanda belati ganda",
        "‰" to "tanda per mil",
        "‹" to "tanda petik sudut tunggal buka",
        "›" to "tanda petik sudut tunggal tutup",
        "✓" to "tanda centang",
        "≤" to "tanda kurang dari atau sama dengan",
        "≥" to "tanda lebih dari atau sama dengan",
        "≠" to "tanda tidak sama dengan",
        "≈" to "tanda hampir sama dengan",
        "∞" to "tanda tak terhingga",
        "∑" to "tanda sigma",
        "∏" to "tanda pi kapital",
        "∫" to "tanda integral",
        "Ω" to "huruf omega",
        "←" to "panah kiri",
        "↑" to "panah atas",
        "→" to "panah kanan",
        "↓" to "panah bawah"
    )

    fun nameFor(symbol: String): String = names[symbol] ?: symbol
}
