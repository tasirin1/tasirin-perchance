# AGENTS.md - Tasirin Perchance

Aturan kerja repo ini (owner: tasirin1):

- Aplikasi Android Kotlin; paket `id.tasirin.perchance`.
- UI dan komentar kode Bahasa Indonesia.
- Aplikasi hanya WebView ke https://perchance.org/ai-text-to-image-generator
- Build penuh lewat GitHub Actions; lokal hanya edit + cek ringan.
- Jangan commit secret/keystore.
- Perubahan kode wajib entri CHANGELOG.
- Rilis = bump versi di `app/build.gradle.kts` + tag `vX.Y.Z`.
