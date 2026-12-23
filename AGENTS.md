# AGENTS.md - Tasirin Perchance

Aturan kerja repo ini (owner: tasirin1):

- Aplikasi Android Kotlin; paket `id.tasirin.perchance`.
- UI dan komentar kode Bahasa Indonesia.
- Generate memakai halaman resmi Perchance
  https://perchance.org/ai-text-to-image-generator langsung di
  WebView layar penuh (perintah owner 2026-12-23 13:56 WIB),
  bukan generate bawaan aplikasi (Pollinations/embed/API sudah
  dibuang). Jangan tambah jalur generate kedua tanpa perintah
  owner.
- Build penuh lewat GitHub Actions; lokal hanya edit + cek ringan.
- Jangan commit secret/keystore.
- Perubahan kode wajib entri CHANGELOG.
- Rilis = bump versi di `app/build.gradle.kts` + tag `vX.Y.Z`.
