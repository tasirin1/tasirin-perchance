# Tasirin Perchance

Aplikasi Android yang membuka **halaman resmi generator gambar
Perchance** — https://perchance.org/ai-text-to-image-generator —
langsung di WebView layar penuh sebagai layar generate utama.
Generate terjadi di halaman/server Perchance sendiri, bukan
generate bawaan aplikasi (bukan Pollinations, bukan embed/API).

## Cara pakai

1. Unduh APK dari halaman Releases, lalu pasang di HP Android.
2. Aplikasi langsung membuka halaman resmi Perchance. Tulis
   deskripsi gambar di kotak **Description** (Bahasa Inggris
   hasilnya lebih bagus), pilih **Art Style**, lalu ketuk
   **generate** di halaman itu.
3. Bila muncul verifikasi atau iklan dari Perchance, selesaikan
   di layar itu juga — halamannya tampil penuh dan bisa diketuk.
4. Gambar hasil bisa diunduh dari halaman Perchance; unduhan
   http/blob/data ditangani aplikasi dan tersimpan di folder
   Download.
5. Tombol **Segarkan** dan tarik-untuk-segarkan memuat ulang
   halaman; tombol back mengikuti riwayat halaman.

## Catatan penting

- Ini **halaman resmi Perchance di dalam aplikasi**: tampilan,
  gaya seni, batas, dan filter konten mengikuti Perchance.
- Aplikasi **butuh internet**; gambar dibuat di server
  Perchance, bukan di HP.
- Verifikasi/iklan dari Perchance bisa muncul, terutama saat
  generate pertama atau sesi kedaluwarsa.
- Perchance adalah layanan gratis; pakai sewajarnya.
- APK rilis saat ini bertanda tangan kunci debug bawaan, jadi bisa
  langsung dipasang, tetapi belum memakai keystore rilis khusus.

## Build

Build penuh lewat GitHub Actions (workflow Build dan Release).
Lokal cukup edit kode; tidak perlu SDK Android.
