package com.pla.voice.smart

/**
 * DATA EJAAN (ronde 18 — tempat rujukan tersendiri, terpisah dari
 * singkatan). Berkas ini HANYA berisi SALAH EJA -> EJAAN BENAR:
 * kata yang ditulis menyatu padahal terpisah (dimana -> di mana),
 * variasi bunyi percakapan yang dibakukan (karna -> karena), dan
 * salah eja umum bahasa Indonesia baku (aktifitas -> aktivitas,
 * ijin -> izin, propinsi -> provinsi).
 *
 * Singkatan BUKAN di sini — itu wilayah [AbbreviationData].
 * Menambah pasangan ejaan baru = menambah satu baris di peta ini.
 */
object SpellingData {

    val map: Map<String, String> = mapOf(
        // --- RONDE 19b: ejaan salam Islami yang sering kurang huruf ---
        "asalamualaikum" to "Assalamualaikum",
        "assalamualikum" to "Assalamualaikum",
        "waalaikumsallam" to "Waalaikumsalam",
        "alhamdulilah" to "Alhamdulillah",
        "insyaallah" to "Insya Allah",
        "masyaallah" to "Masya Allah",
        "amiin" to "aamiin",
        // --- RONDE 19b: salah eja percakapan tambahan ---
        "gatau" to "enggak tahu",
        "smoga" to "semoga",
        "pake" to "pakai",
        "liat" to "lihat",
        "denger" to "dengar",
        "kasi" to "kasih",
        // --- menyatu yang seharusnya terpisah (di/ke + kata tempat) ---
        "dimana" to "di mana",
        "kemana" to "ke mana",
        "darimana" to "dari mana",
        "disini" to "di sini",
        "disitu" to "di situ",
        "kesini" to "ke sini",
        "kesitu" to "ke situ",
        "kesana" to "ke sana",
        "disana" to "di sana",
        "samasekali" to "sama sekali",
        "terimakasih" to "terima kasih",
        "trimakasih" to "terima kasih",
        "orangtua" to "orang tua",
        // --- variasi percakapan yang dibakukan ---
        "karna" to "karena",
        "krna" to "karena",
        "bener" to "benar",
        "belom" to "belum",
        "masi" to "masih",
        "tapii" to "tapi",
        "engga" to "enggak",
        "ngga" to "enggak",
        "nggak" to "enggak",
        "gada" to "enggak ada",
        "gapapa" to "enggak apa-apa",
        "kalo" to "kalau",
        "makasi" to "makasih",
        "bagimana" to "bagaimana",
        "dri" to "dari",
        "apaan" to "apaan",
        // --- salah eja umum bahasa baku ---
        "aktifitas" to "aktivitas",
        "apotik" to "apotek",
        "atmosfir" to "atmosfer",
        "azas" to "asas",
        "detil" to "detail",
        "diagnosa" to "diagnosis",
        "ekstrim" to "ekstrem",
        "faham" to "paham",
        "fikir" to "pikir",
        "ijin" to "izin",
        "jaman" to "zaman",
        "jadual" to "jadwal",
        "karir" to "karier",
        "komplek" to "kompleks",
        "kwalitas" to "kualitas",
        "kwitansi" to "kuitansi",
        "lembab" to "lembap",
        "merubah" to "mengubah",
        "nafas" to "napas",
        "nasehat" to "nasihat",
        "negri" to "negeri",
        "obyek" to "objek",
        "praktek" to "praktik",
        "propinsi" to "provinsi",
        "resiko" to "risiko",
        "sistim" to "sistem",
        "subyek" to "subjek",
        "telor" to "telur",
        "tehnik" to "teknik",
        "trampil" to "terampil",
        "ustad" to "ustaz"
    )
}
