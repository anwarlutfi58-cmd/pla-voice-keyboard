# Aturan R8 ronde 13 (build release diperkecil tanpa mengubah perilaku).
# Pustaka Google (ML Kit Translate, Play Services, Room, AndroidX) membawa
# aturan consumer ProGuard-nya sendiri di dalam AAR; aturan di bawah hanya
# untuk bagian aplikasi yang dijangkau lewat refleksi/nama kelas.

# Room memuat implementasi hasil-generate (VoiceDatabase_Impl, VoiceDao_Impl)
# lewat nama kelas pada saat runtime; entitas dan DAO ikut dijaga.
-keep class com.pla.voice.data.** { *; }

# ML Kit Translate: jaga API publik + internal penerjemah yang dipakai
# jalur unduh model dan penerjemahan lokal.
-keep class com.google.mlkit.nl.translate.** { *; }
-keep class com.google.mlkit.common.** { *; }
