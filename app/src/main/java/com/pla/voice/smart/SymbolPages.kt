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
 * Sejak RONDE 20 baris ke-3 tiap halaman dibangun berapit:
 * tombol pengalih halaman di kiri (posisi SHIFT) dan tombol hapus
 * di kanan mengapit simbol-simbol baris ke-3 — persis rangka
 * Gboard — lihat VoiceImeService.createSymbolRow3(). Baris ke-4
 * adalah baris simbol biasa di bawahnya.
 */
object SymbolPages {

    // RONDE 19 (koreksi Lutfi: halaman 1 ronde 17 masih berantakan,
    // belum seperti Google — ia mau yang PERSIS seperti Gboard):
    // susunan kini meniru Gboard apa adanya.
    //
    // Halaman 1 = halaman "?123" Gboard, persis:
    //   baris 1: 1 2 3 4 5 6 7 8 9 0
    //   baris 2: @ # $ % & - + ( )
    //   baris 3: * " ' : ; ! ?
    //   baris 4 (sesudah tombol pengalih): , .
    // (Di Gboard tombol pengalih dan hapus mengapit baris 3; di
    // keyboard ini keduanya duduk di baris 4 menurut rangka panel
    // ronde 15 — simbol-simbolnya dan urutannya yang persis Gboard.)
    val page1 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
        listOf("*", "\"", "'", ":", ";", "!", "?")
    )

    // Baris ke-4 halaman 1 (baris simbol biasa di bawah baris 3).
    val page1Row4 = listOf(",", ".")

    // Halaman 2 = halaman "=\\<" Gboard, menurut urutan Gboard:
    // ~ ` | • √ π ÷ × ¶ ∆ £ ¢ € ¥ ^ ° = { } \ © ® ™ ✓ [ ] < >
    // ditambah tanda lanjutan yang paling sering dicari: / _ § ¡ ¿ ±
    val page2 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆", "£", "¢"),
        listOf("€", "¥", "^", "°", "=", "{", "}", "\\", "©", "®", "™", "✓")
    )

    // Baris ke-4 halaman 2 (baris simbol biasa). "/" TIDAK di sini
    // lagi sejak ronde 20 — ia pindah ke baris 2 halaman 1, tepat
    // di atas hapus, seperti Gboard; tidak ada simbol yang hilang.
    val page2Row4 = listOf("[", "]", "<", ">", "_", "§", "¡", "¿", "±")

    // Halaman 3 (Gboard pun punya halaman ketiga): sisa tanda —
    // pecahan, tipografi, matematika lanjutan, panah. TIDAK ada
    // tanda dari versi-versi sebelumnya yang dikorbankan; seluruh
    // set lama tetap lengkap di tiga halaman ini.
    val page3 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("½", "¼", "¾", "µ", "†", "‡", "‰", "‹", "›", "≤", "≥", "–"),
        listOf("—", "≠", "≈", "∞", "∑", "∏", "∫", "Ω", "←", "↑", "→", "↓")
    )

    // Baris ke-4 halaman 3 (baris simbol biasa).
    val page3Row4 = listOf("…", "·", "«", "»")

    /**
     * Label tombol pengalih di posisi shift pada halaman [page].
     * RONDE 19 (pola Gboard): halaman 1 dan 2 bertuliskan "=\\<"
     * (maju ke halaman berikutnya); halaman 3 bertuliskan "?123"
     * (kembali ke halaman 1). Kembali ke huruf lewat tombol mode
     * di baris bawah.
     */
    fun switchLabel(page: Int): String = when (page) {
        3 -> "?123"
        else -> "=\\<"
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
