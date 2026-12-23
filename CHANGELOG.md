# Changelog

Semua perubahan penting dicatat di berkas ini.

## [0.2.0] - 2026-12-23

### Diubah

- Aplikasi menjadi native: tampilan sendiri (prompt, prompt negatif,
  gaya seni termasuk Painted Anime, bentuk, jumlah 1-4), bukan lagi
  WebView yang menampilkan halaman Perchance.
- Generate memanggil API gambar Perchance langsung
  (`image-generation.perchance.org/api/generate`).

### Ditambahkan

- Grid hasil dengan indikator loading per gambar, lihat besar,
  simpan ke galeri, dan bagikan.
- Riwayat gambar terakhir tersimpan lokal.
- Pengambilan dan penyegaran `userKey` otomatis lewat WebView
  tersembunyi untuk verifikasi Cloudflare; layar verifikasi hanya
  tampil bila butuh sentuhan pengguna.
- Pesan error Bahasa Indonesia, termasuk userKey kedaluwarsa.

## [0.1.0] - 2026-12-23

### Ditambahkan

- Rilis pertama: WebView layar penuh ke Perchance AI Text to Image
  Generator.
- Tarik-untuk-segarkan, tombol kembali mengikuti riwayat WebView.
- Unduhan gambar (http, blob, dan data URL) ke folder Download.
- Pemilih berkas untuk unggahan dari halaman web.
