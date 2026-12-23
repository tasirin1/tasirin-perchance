# AGENTS.md - Tasirin Perchance

Aturan kerja repo ini (owner: tasirin1):

- Aplikasi Android Kotlin; paket `id.tasirin.perchance`.
- UI dan komentar kode Bahasa Indonesia.
- Aplikasi native chatbot; generate lewat Pollinations jalur
  gratis klasik (GET image.pollinations.ai/prompt/{prompt},
  model sana, tanpa kunci, batas anonim 1 gambar/45 detik per
  jaringan, area maks 768x768). Jangan kembalikan embed
  Perchance/WebView verifikasi tanpa perintah owner.
- Build penuh lewat GitHub Actions; lokal hanya edit + cek ringan.
- Jangan commit secret/keystore.
- Perubahan kode wajib entri CHANGELOG.
- Rilis = bump versi di `app/build.gradle.kts` + tag `vX.Y.Z`.
