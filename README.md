# Tasirin Perchance

Aplikasi Android **native** untuk generate gambar AI lewat server
[Perchance](https://perchance.org/ai-text-to-image-generator).
Tampilan sepenuhnya milik aplikasi — bukan halaman web yang dibungkus.

## Cara pakai

1. Unduh APK dari halaman Releases, lalu pasang di HP Android.
2. Tampilan seperti chatbot: tulis prompt di kotak ketik bawah
   (Bahasa Inggris hasilnya lebih bagus), lalu ketuk tombol kirim.
3. Prompt tampil sebagai gelembung chat, gambar hasil muncul
   sebagai balasan. Tunggu 10-30 detik per gambar.
4. Gaya seni, bentuk, jumlah gambar (1-4), dan prompt negatif
   diatur lewat chip kecil di atas kotak ketik.
5. Ketuk gambar hasil untuk menyimpan ke galeri
   (`Pictures/TasirinPerchance`) atau membagikannya.
6. Riwayat percakapan tersimpan lokal dan tampil lagi saat
   aplikasi dibuka; tombol **Bersihkan** menghapus riwayat chat.

## Cara kerja

Di belakang layar aplikasi memanggil API gambar Perchance langsung:

```
POST https://image-generation.perchance.org/api/generate
     ?userKey=<key>&requestId=<id>&adAccessCode=
```

dengan body JSON berisi prompt, prompt negatif, resolusi, dan
parameter lain. Respons sukses memberi `imageDownloadUrl` untuk
mengunduh gambarnya.

`userKey` hanya diberikan ke sesi browser yang lolos verifikasi
Cloudflare. Karena itu aplikasi mengambilnya lewat WebView
tersembunyi yang membuka endpoint `verifyUser` sekali, menyimpan
key itu lokal, lalu generate berikutnya berjalan native. Bila
Cloudflare meminta sentuhan pengguna, layar verifikasi ditampilkan
sebentar untuk diketuk. Key yang kedaluwarsa (`invalid_key`) akan
diambil ulang otomatis satu kali.

## Catatan penting

- API ini **tidak resmi**. Perchance bisa mengubah atau menutupnya
  sewaktu-waktu, dan `userKey` bisa kedaluwarsa; aplikasi akan
  menampilkan pesan error Bahasa Indonesia bila itu terjadi.
- Aplikasi **butuh internet**; gambar dibuat di server Perchance,
  bukan di HP.
- Perchance adalah layanan gratis beriklan. Pakai sewajarnya.
- APK rilis saat ini bertanda tangan kunci debug bawaan, jadi bisa
  langsung dipasang, tetapi belum memakai keystore rilis khusus.

## Build

Build penuh lewat GitHub Actions (workflow Build dan Release).
Lokal cukup edit kode; tidak perlu SDK Android.
