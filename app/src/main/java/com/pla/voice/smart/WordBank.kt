package com.pla.voice.smart

import android.content.Context
import org.json.JSONObject

object WordBank {

    private const val MAX_WORDS = 4000
    private var freq = HashMap<String, Int>()
    private var loaded = false
    private lateinit var file: java.io.File

    // Kata dasar bahasa Indonesia supaya saran langsung berguna sejak awal
    private val baseWords = listOf(
        "aku","kamu","dia","saya","kita","kami","mereka","yang","dan","di","ke","dari",
        "untuk","dengan","tidak","bisa","sudah","belum","mau","akan","lagi","juga",
        "ada","apa","siapa","kapan","kenapa","bagaimana","berapa","kalau","tapi",
        "karena","jadi","atau","ini","itu","sana","sini","situ","sekarang","besok",
        "kemarin","nanti","tadi","pagi","siang","sore","malam","hari","bulan","tahun",
        "makan","minum","tidur","bangun","mandi","kerja","belajar","main","baca",
        "tulis","dengar","lihat","bilang","tanya","jawab","pikir","rasa","cinta",
        "sayang","suka","senang","sedih","marah","takut","berani","baik","buruk",
        "besar","kecil","panjang","pendek","tinggi","rendah","baru","lama","cepat",
        "lambat","mudah","susah","murah","mahal","banyak","sedikit","semua","satu",
        "dua","tiga","empat","lima","enam","tujuh","delapan","sembilan","sepuluh",
        "rumah","sekolah","kantor","pasar","jalan","mobil","motor","uang","barang",
        "nama","orang","teman","keluarga","ayah","ibu","anak","kakak","adik",
        "terima","kasih","maaf","tolong","silakan","permisi","halo","hai","iya",
        "oke","benar","salah","betul","pasti","mungkin","biasanya","selalu","sering",
        "jarang","pernah","sedang","masih","hanya","saja","dong","sih","deh","nih",
        "banget","sekali","sangat","lebih","paling","kurang","cukup","hampir",
        "makanan","minuman","nasi","ayam","ikan","sayur","buah","kopi","teh","air",
        "telepon","pesan","kabar","cerita","foto","video","lagu","film","buku",
        "Indonesia","Jakarta","Bandung","Surabaya","Medan","Semarang","Makassar",
        "minggu","senin","selasa","rabu","kamis","jumat","sabtu","januari","februari",
        "maret","april","mei","juni","juli","agustus","september","oktober","november","desember"
    )

    fun init(context: Context) {
        if (loaded) return
        file = java.io.File(context.applicationContext.filesDir, "wordbank.json")
        try {
            if (file.exists()) {
                val obj = JSONObject(file.readText())
                obj.keys().forEach { k -> freq[k] = obj.optInt(k, 1) }
            }
        } catch (_: Exception) {}
        for (w in baseWords) if (!freq.containsKey(w)) freq[w] = 1
        loaded = true
    }

    /** Catat kata yang baru diketik/diucapkan agar jadi kebiasaan pengguna. */
    fun learn(text: String) {
        if (!loaded) return
        Regex("[A-Za-z]{2,}").findAll(text.lowercase()).forEach { m ->
            val w = m.value
            freq[w] = (freq[w] ?: 0) + 1
        }
        if (freq.size > MAX_WORDS) {
            freq = HashMap(freq.entries.sortedByDescending { it.value }.take(MAX_WORDS).associate { it.key to it.value })
        }
        save()
    }

    private fun save() {
        try {
            val obj = JSONObject()
            freq.forEach { (k, v) -> obj.put(k, v) }
            file.writeText(obj.toString())
        } catch (_: Exception) {}
    }

    /** Saran berdasarkan awalan yang sedang diketik, diurutkan dari kebiasaan. */
    fun suggest(prefix: String, limit: Int = 15): List<String> {
        if (!loaded || prefix.length < 1) return emptyList()
        val p = prefix.lowercase()
        return freq.entries
            .filter { it.key.startsWith(p) && it.key != p }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length })
            .take(limit)
            .map { it.key }
    }

    /** Kata-kata terakhir dari hasil suara, untuk ditawarkan sebagai saran. */
    fun fromVoice(text: String, limit: Int = 8): List<String> =
        Regex("[A-Za-z]{3,}").findAll(text.lowercase()).map { it.value }.distinct().take(limit).toList()
}