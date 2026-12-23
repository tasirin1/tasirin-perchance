# AGENTS.md - Tasirin Perchance

Aturan kerja repo ini (owner: tasirin1):

- Aplikasi Android Kotlin; paket `id.tasirin.perchance`.
- UI dan komentar kode Bahasa Indonesia.
- Aplikasi native; generate memanggil API gambar Perchance langsung.
  WebView hanya tersembunyi untuk verifikasi Cloudflare/userKey,
  halaman Perchance tidak ditampilkan.
- Build penuh lewat GitHub Actions; lokal hanya edit + cek ringan.
- Jangan commit secret/keystore.
- Perubahan kode wajib entri CHANGELOG.
- Rilis = bump versi di `app/build.gradle.kts` + tag `vX.Y.Z`.
