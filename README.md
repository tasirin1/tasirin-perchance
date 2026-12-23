# Tasirin Perchance

Aplikasi Android **native** untuk generate gambar AI lewat server
[Pollinations](https://pollinations.ai). Tampilan sepenuhnya milik
aplikasi — bukan halaman web yang dibungkus. Nama repo/aplikasi
dipertahankan dari versi sebelumnya; server gambarnya sekarang
Pollinations (diganti 2026-12-23 karena verifikasi Perchance
terlalu ribet).

## Cara pakai

1. Unduh APK dari halaman Releases, lalu pasang di HP Android.
2. Tampilan seperti chatbot: tulis prompt di kotak ketik bawah
   (Bahasa Inggris hasilnya lebih bagus), lalu ketuk tombol kirim.
3. Prompt tampil sebagai gelembung chat, gambar hasil muncul
   sebagai balasan, lengkap dengan progress bar tahap.
4. Gaya seni, bentuk, jumlah gambar (1-4), dan prompt negatif
   diatur lewat chip kecil di atas kotak ketik.
5. Ketuk gambar hasil untuk menyimpan ke galeri
   (`Pictures/TasirinPerchance`) atau membagikannya.
6. Riwayat percakapan tersimpan lokal dan tampil lagi saat
   aplikasi dibuka; tombol **Bersihkan** menghapus riwayat chat.

## Cara kerja

Aplikasi memanggil API gambar Pollinations jalur gratis klasik
secara native lewat HTTP:
`GET https://image.pollinations.ai/prompt/{prompt}` dengan
parameter `width`, `height`, `seed`, dan `model=sana`. Tanpa
akun, tanpa kunci, tanpa WebView/verifikasi. Templat gaya seni
ditempel ke prompt; API tidak punya parameter prompt negatif,
jadi prompt negatif digabung sebagai `avoid: ...` di akhir
prompt. Seed berbeda untuk tiap gambar.

Bila generate gagal, ada tombol Coba lagi dan log diagnostik
(tombol Log / tekan lama gelembung error) yang mencatat
endpoint, model, status HTTP, dan ukuran gambar.

## Catatan penting

- **Batas gratis anonim: 1 gambar per 45 detik per jaringan**,
  area gambar maks 768x768. Jumlah gambar lebih dari 1 diberi
  jeda otomatis antar gambar; bila kena batas, aplikasi
  menampilkan sisa tunggu dari server.
- **Filter konten Pollinations lebih ketat** daripada Perchance;
  prompt tertentu bisa ditolak server.
- Aplikasi **butuh internet**; gambar dibuat di server
  Pollinations, bukan di HP.
- Pollinations adalah layanan gratis; pakai sewajarnya. Jalur
  gratis klasik bisa berubah/ditutup sewaktu-waktu; aplikasi
  menampilkan pesan error Bahasa Indonesia bila itu terjadi.
- APK rilis saat ini bertanda tangan kunci debug bawaan, jadi bisa
  langsung dipasang, tetapi belum memakai keystore rilis khusus.

## Build

Build penuh lewat GitHub Actions (workflow Build dan Release).
Lokal cukup edit kode; tidak perlu SDK Android.
