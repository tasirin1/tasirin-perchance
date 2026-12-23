# AGENTS.md - Tasirin Perchance

Aturan kerja repo ini (owner: tasirin1):

- Aplikasi Android Kotlin; paket `id.tasirin.perchance`.
- UI dan komentar kode Bahasa Indonesia.
- Aplikasi native chatbot; generate lewat embed resmi Perchance
  sebagai iframe di halaman induk lokal (handshake readyForData ->
  originNotify, hasil finished/dataUrl, meniru text-to-image-plugin
  resmi). Panel embed ditampilkan selama generate; jangan membuka
  embed sebagai halaman utama tanpa induk (berhenti di "Starting...").
- Build penuh lewat GitHub Actions; lokal hanya edit + cek ringan.
- Jangan commit secret/keystore.
- Perubahan kode wajib entri CHANGELOG.
- Rilis = bump versi di `app/build.gradle.kts` + tag `vX.Y.Z`.
