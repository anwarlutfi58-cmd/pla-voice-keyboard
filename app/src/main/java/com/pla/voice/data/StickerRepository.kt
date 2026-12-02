package com.pla.voice.data

/**
 * RONDE 11: paket stiker bawaan keyboard.
 *
 * Stiker adalah emoji yang digambar BESAR di atas latar transparan
 * dan dikirim sebagai gambar PNG (lihat StickerSender). Isinya
 * karakter emoji standar — tanpa aset luar, tanpa berkas berlisensi,
 * tanpa unduhan apa pun. Gambar PNG-nya dirender di perangkat dari
 * karakter ini ke cache pribadi aplikasi saat pertama kali dipakai.
 */
object StickerRepository {

    data class Sticker(val emoji: String) {
        /** Id stabil untuk nama berkas PNG dan kunci catatan pemakaian. */
        val id: String = buildString {
            append("stk")
            var i = 0
            while (i < emoji.length) {
                val cp = Character.codePointAt(emoji, i)
                append('_').append(cp.toString(16))
                i += Character.charCount(cp)
            }
        }

        /** Nama untuk TalkBack, dari deskripsi emoji yang sama dengan panel emoji. */
        val name: String get() = EmojiRepository.describe(emoji)
    }

    data class Pack(val icon: String, val name: String, val stickers: List<Sticker>)

    private fun pack(icon: String, name: String, emojis: List<String>) =
        Pack(icon, name, emojis.map { Sticker(it) })

    val packs: List<Pack> = listOf(
        pack("😂", "Ekspresi", listOf(
            "😂","🤣","😍","🥰","😎","🤔","😴","😱","😭","😡",
            "🥳","🤯","😇","🙃","😜","🤪","😘","🥹","🫠","🤗",
            "😅","😁","🤭","🥴","😵","🤠","😈","🙄","😬","🥺"
        )),
        pack("❤️", "Sapaan & Cinta", listOf(
            "👋","🙏","❤️","💕","💖","🫶","🤝","👍","👏","🙌",
            "💌","🌹","💋","😘","🥰","💘","💝","✌️","🤟","🖐️",
            "💯","✨","🎉","🫂","💪","🔥","⭐","🌈","💐","👌"
        )),
        pack("🐶", "Hewan", listOf(
            "🐶","🐱","🐰","🐼","🐨","🐯","🦁","🐸","🐵","🐷",
            "🐙","🦋","🐢","🐣","🦄","🐝","🐞","🐳","🦉","🐺",
            "🦊","🐻","🐴","🐮","🐔","🐧","🦆","🦢","🐠","🦖"
        )),
        pack("🍔", "Makanan", listOf(
            "🍔","🍕","🍟","🍩","🍰","🍦","🍓","🍉","🍇","🍍",
            "🍜","🍣","☕","🧋","🍺","🍿","🍫","🍭","🍮","🎂",
            "🍙","🥐","🧀","🍗","🌮","🥞","🍧","🥤","🍵","🍯"
        )),
        pack("⚽", "Kegiatan", listOf(
            "⚽","🏀","🎮","🎸","🎤","🎧","🎬","🎉","🎊","🏆",
            "🚀","💡","📚","⚡","🔥","🌈","⭐","🎯","🎲","🧩",
            "🎨","📷","✈️","🚗","🏖️","🎾","🎁","🎈","🪁","🎭"
        ))
    )

    private val byId: Map<String, Sticker> = packs.flatMap { it.stickers }.associateBy { it.id }

    fun byId(id: String): Sticker? = byId[id]
}
