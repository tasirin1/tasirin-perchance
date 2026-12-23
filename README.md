# Tasirin Perchance

Aplikasi Android sederhana: WebView layar penuh yang membuka
[Perchance AI Text to Image Generator](https://perchance.org/ai-text-to-image-generator).

## Cara pakai

1. Unduh APK dari halaman Releases, lalu pasang di HP Android.
2. Buka aplikasi, tulis prompt gambar di halaman Perchance.
3. Ketuk tombol generate di situs, tunggu gambar jadi.
4. Unduh gambar lewat tombol unduh di situs; hasil unduhan masuk
   folder Download.
5. Tarik halaman ke bawah untuk menyegarkan. Tombol kembali Android
   berfungsi sebagai tombol kembali di halaman web.

## Catatan penting

- Aplikasi ini **hanya pembungkus WebView** ke situs Perchance.
  Pembuatan gambar terjadi di server Perchance, bukan di HP.
- Aplikasi **butuh internet** dan **bergantung pada server
  Perchance**. Bila situs berubah atau sedang bermasalah, aplikasi
  ikut terpengaruh.
- Tidak perlu login untuk memakai generator di situs tersebut.
- APK rilis saat ini bertanda tangan kunci debug bawaan, jadi bisa
  langsung dipasang, tetapi belum memakai keystore rilis khusus.

## Build

Build penuh lewat GitHub Actions (workflow Build dan Release).
Lokal cukup edit kode; tidak perlu SDK Android.
