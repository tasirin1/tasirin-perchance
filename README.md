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

Di belakang layar aplikasi memakai embed resmi Perchance
(`https://image-generation.perchance.org/embed`) sebagai iframe
di dalam halaman induk lokal, meniru cara text-to-image-plugin
resmi: hash berisi `saveChannel`/`iframeId`/`requestId`, halaman
induk membalas pesan `readyForData` dari embed dengan
`originNotify`, membalas `textEncoderRequest` dengan
`textEncoderAck` + host text encoder dari server gambar, dan
membalas `plsGibAccessCodeForAdPoweredStuff` dengan kode dari
`/api/getAccessCodeForAdPoweredStuff`; hasil diterima lewat
pesan `finished`/`dataUrl`. Tanpa halaman induk itu embed berhenti di
teks "Starting..." selamanya. Panel embed ditampilkan selama
generate supaya inisialisasi dan verifikasi Turnstile terlihat
dan bisa diketuk pengguna, lalu disembunyikan lagi sesudah
selesai. Jujur: jalur embed memang bisa meminta interaksi
verifikasi, terutama generate pertama atau sesudah sesi
kedaluwarsa. Bila generate gagal, ada tombol Coba lagi dan log
diagnostik (tombol Log / tekan lama gelembung error) yang
mencatat handshake embed.

## Catatan penting

- API ini **tidak resmi**. Perchance bisa mengubah atau menutupnya
  sewaktu-waktu; aplikasi akan
  menampilkan pesan error Bahasa Indonesia bila itu terjadi.
- Aplikasi **butuh internet**; gambar dibuat di server Perchance,
  bukan di HP.
- Perchance adalah layanan gratis beriklan. Pakai sewajarnya.
- APK rilis saat ini bertanda tangan kunci debug bawaan, jadi bisa
  langsung dipasang, tetapi belum memakai keystore rilis khusus.

## Build

Build penuh lewat GitHub Actions (workflow Build dan Release).
Lokal cukup edit kode; tidak perlu SDK Android.
