package com.pla.voice.smart

/**
 * Panel tanda baca keyboard. RONDE 22: halaman 1 dan 2 meniru
 * Gboard 100% (sumber: tangkapan layar Gboard asli dari HP Lutfi,
 * dibaca tombol demi tombol — lihat catatan di page1/page2 di
 * bawah). Halaman 3 adalah halaman lanjutan kita sendiri yang
 * menampung semua tanda lain agar tidak ada tanda dari versi
 * sebelumnya yang hilang.
 *
 * Sejak RONDE 20 baris ke-3 tiap halaman dibangun berapit:
 * tombol pengalih halaman di kiri (posisi SHIFT) dan tombol hapus
 * di kanan mengapit simbol-simbol baris ke-3 — persis rangka
 * Gboard — lihat VoiceImeService.createSymbolRow3(). Sejak
 * RONDE 22 hanya halaman lanjutan yang masih punya baris simbol
 * ke-4; di halaman 1-2 koma/titik (dan </>  di halaman 2) tinggal
 * di baris bawah, persis Gboard.
 */
object SymbolPages {

    // RONDE 22 (perintah Lutfi: susunan harus 100% meniru Gboard;
    // sumbernya tangkapan layar Gboard asli Bahasa Indonesia dari
    // HP Lutfi sendiri, dibaca tombol demi tombol):
    //
    // Halaman 1 = halaman "?123" Gboard, persis:
    //   baris 1: 1 2 3 4 5 6 7 8 9 0
    //   baris 2: @ # $ _ & - + ( ) /
    //     (sesudah $ itu GARIS BAWAH, bukan persen — kesalahan ronde
    //     19/20; "/" tombol terakhir, tepat di atas Hapus)
    //   baris 3: [pengalih =\&lt;] * " ' : ; ! ? [Hapus]
    //   baris bawah: [ABC] , [spasi] . [Enter] — koma dan titik
    //     tinggal di baris bawah (lihat createBottomRow), TIDAK ada
    //     baris simbol ke-4 lagi di halaman ini.
    val page1 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
        listOf("*", "\"", "'", ":", ";", "!", "?")
    )

    // Halaman 2 = halaman "=\<" Gboard, persis:
    //   baris 1: ~ ` | • √ π ÷ × § ∆
    //     (SIMBOL, bukan angka lagi; yang dipakai § tanda pasal,
    //     bukan ¶ tanda paragraf)
    //   baris 2: £ ¢ € ¥ ^ ° = { } \
    //     (backslash tombol terakhir, tepat di atas Hapus)
    //   baris 3: [pengalih ?123] % © ® ™ ✓ [ ] [Hapus]
    //     (persen tinggal DI SINI; pengalih halaman ini bertuliskan
    //     ?123 dan kembali ke halaman 1, persis Gboard)
    //   baris bawah: [ABC] < [spasi] > [Enter] — posisi koma diganti
    //     < dan posisi titik diganti > (lihat createBottomRow).
    val page2 = listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "∆"),
        listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
        listOf("%", "©", "®", "™", "✓", "[", "]")
    )

    // Halaman 3 = halaman LANJUTAN kita sendiri (Gboard contoh Lutfi
    // hanya punya dua halaman): sisa tanda — pecahan, tipografi,
    // matematika lanjutan, panah — DITAMBAH tanda-tanda yang tergeser
    // dari halaman 1-2 oleh penataan ronde 22 (¶ ¡ ¿ ±, kini di baris
    // ke-4). TIDAK ada tanda dari versi-versi sebelumnya yang
    // dikorbankan; seluruh set lama tetap lengkap. Halaman ini
    // dicapai lewat putaran tombol mode di baris bawah
    // (Huruf -> 1 -> 2 -> 3 -> Huruf), bukan lewat tombol pengalih.
    val page3 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("½", "¼", "¾", "µ", "†", "‡", "‰", "‹", "›", "≤", "≥", "–"),
        listOf("—", "≠", "≈", "∞", "∑", "∏", "∫", "Ω", "←", "↑", "→", "↓")
    )

    // Baris ke-4 halaman 3 (baris simbol biasa): empat tanda pertama
    // adalah pengungsi ronde 22 dari halaman 2 lama.
    val page3Row4 = listOf("¶", "¡", "¿", "±", "…", "·", "«", "»")

    /**
     * Label tombol pengalih di posisi shift pada halaman [page].
     * RONDE 22 (persis Gboard contoh Lutfi): halaman 1 bertuliskan
     * "=\\<" (maju ke halaman 2); halaman 2 bertuliskan "?123"
     * (kembali ke halaman 1); halaman lanjutan 3 juga "?123"
     * (kembali ke halaman 1). Kembali ke huruf lewat tombol mode
     * di baris bawah.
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
