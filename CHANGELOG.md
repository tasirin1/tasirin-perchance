# Changelog

Semua perubahan penting dicatat di berkas ini.

## [0.5.0] - 2026-12-23

### Diubah

- Generate gambar kini memakai halaman resmi Perchance
  https://perchance.org/ai-text-to-image-generator langsung di
  WebView layar penuh sebagai layar generate utama, atas perintah
  owner 2026-12-23 13:56 WIB ("ganti generate image nya ke
  perchance.org/ai-text-to-image-generator daripada pake generate
  bawaan"). UI chatbot Pollinations v0.4.0 dibuang; tidak ada dua
  jalur generate.
- Yang dipertahankan dari aplikasi: bilah judul + tombol
  Segarkan, progress bar muat halaman, tombol back mengikuti
  riwayat WebView, tarik-untuk-segarkan, unduhan gambar
  http/blob/data ke folder Download, upload file chooser, cookie
  pihak ketiga, JavaScript + DOM storage, user agent mobile.
- Verifikasi/iklan Perchance tampil di halaman penuh dan bisa
  diketuk, tidak lagi tersembunyi seperti jalur embed
  v0.3.1-v0.3.4. Prompt tidak diisikan otomatis ke kotak
  Description karena selektor halaman Perchance tidak terbukti
  stabil; owner menulis prompt langsung di halaman resmi.

## [0.4.0] - 2026-12-23

### Diubah

- Server gambar diganti dari Perchance ke Pollinations atas
  pilihan owner (verifikasi embed Perchance terlalu ribet:
  handshake, Turnstile, text encoder, kode iklan). Generate
  kini native HTTP ke jalur gratis klasik resmi
  `GET https://image.pollinations.ai/prompt/{prompt}` model
  `sana`, tanpa akun/kunci/WebView. Terverifikasi uji curl
  2026-12-23: HTTP 200 `image/jpeg` 768x768.
- Batas anonim Pollinations 1 gambar per 45 detik per jaringan
  (HTTP 402 `FREE_LIMIT`): jumlah gambar lebih dari 1 diberi
  jeda otomatis antar gambar, dan pesan error menampilkan
  sisa tunggu dari server. Filter konten Pollinations lebih
  ketat; penolakan prompt ditampilkan sebagai pesan Bahasa
  Indonesia.
- Prompt negatif digabung sebagai `avoid: ...` karena API
  Pollinations tidak punya parameter prompt negatif.
- Kode embed/WebView/Turnstile Perchance dibuang. UI chatbot,
  progress bar tahap, tombol Coba lagi, dan log diagnostik
  (endpoint/model/status HTTP/ukuran gambar) dipertahankan.

## [0.3.4] - 2026-12-23

### Diperbaiki

- Generate diam 150 detik sesudah handshake berhasil (log
  lapangan v0.3.3 13:36-13:38 WIB): embed mengirim dua
  permintaan ke halaman induk yang belum dibalas aplikasi.
  Induk lokal kini membalas keduanya persis protokol resmi:
  `textEncoderRequest` dibalas `textEncoderAck`, lalu induk
  memuat `host.js` text encoder dari server gambar
  (installTextEncoder text-to-image-plugin resmi) dan
  menyerahkan permintaan ke host itu; dan
  `plsGibAccessCodeForAdPoweredStuff` dibalas kode dari
  `/api/getAccessCodeForAdPoweredStuff` (cache 10 menit)
  sebagai `okayYouMayHaveCodeForAdPoweredStuff`, persis
  halaman generator Perchance. Status pengambilan kode
  dicatat di log diagnostik tanpa mencatat kodenya.
- Error konsol embed `waitingSubtitleEl is not defined`
  berasal dari dalam embed Perchance sendiri (elemen UI
  embed), bukan halaman induk; alur kini tetap dilanjutkan
  lewat balasan dua permintaan di atas.

## [0.3.3] - 2026-12-23

### Diperbaiki

- Generate berhenti di teks "Starting..." embed selama 150 detik
  (log lapangan 13:24-13:26 WIB, turnstile=false): embed dibuka
  sebagai halaman utama WebView tanpa halaman induk, padahal
  text-to-image-plugin resmi menjalankannya sebagai iframe yang
  menunggu handshake induk. Aplikasi kini membuat halaman induk
  lokal persis pola plugin resmi: hash berisi saveChannel,
  iframeId, requestId format Math.random(), defaultGuidanceScale;
  induk membalas pesan readyForData dengan originNotify dan
  menerima hasil lewat pesan finished/dataUrl.
- Hash embed di-encode setara encodeURIComponent (Uri.encode),
  bukan URLEncoder yang mengubah spasi jadi '+'.
- Panel embed ditampilkan sejak awal generate (bukan 1dp
  transparan) supaya inisialisasi dan verifikasi Turnstile
  terlihat dan bisa diketuk; disembunyikan lagi sesudah selesai.
- Log diagnostik kini mencatat handshake induk
  (readyForData/originNotify/finished) dan status embedMulai.

## [0.3.2] - 2026-12-23

### Diperbaiki

- Generate stuck di "menunggu server 60%": deteksi verifikasi
  melewatkan teks "Verification in progress" dan WebView alpha 0
  tidak bisa diketuk. Panel embed kini ditampilkan saat Turnstile/
  verifikasi terdeteksi (atau tidak ada sinyal embed 25 detik)
  dengan pesan "ketuk verifikasinya ya sayang", lalu disembunyikan
  lagi sesudah lolos.
- Progress bar bergerak mengikuti detik berjalan (mentok 85%
  sebelum gambar tiba), timeout verifikasi 90 detik dan total
  150 detik dengan pesan Bahasa Indonesia + tombol Coba lagi di
  gelembung error, bukan berhenti tanpa kabar.
- Hasil gambar dibaca dari data URL, blob (diubah di halaman),
  URL unduhan http, dan postMessage embed.
- Log diagnostik lokal (tombol Log di kepala chat / tekan lama
  gelembung error): tahap, probe embed, konsol, dan status server
  tanpa userKey/token.

## [0.3.1] - 2026-12-23

### Diperbaiki

- Generate gagal dengan status `client_update_required` dari server
  Perchance: cara lama memanggil `verifyUser`/`generate` langsung
  ditolak karena klien berubah (verifyUser sekarang butuh token
  Turnstile + browserId, generate butuh versi klien). Aplikasi kini
  memakai embed resmi Perchance di WebView tersembunyi, jadi
  verifikasi, userKey, dan versi klien selalu mengikuti server.
  UI tetap native chatbot; halaman Perchance tidak ditampilkan.
- Status mentah server tidak lagi tampil ke pengguna; pesan error
  Bahasa Indonesia yang jujur di gelembung chat.

## [0.3.0] - 2026-12-23

### Diubah

- Tampilan dirapikan mirip chatbot: layar utama menjadi percakapan
  gelembung chat (prompt pengguna di kanan, gambar hasil sebagai
  balasan di kiri), kotak ketik prompt nempel di bawah layar dengan
  tombol kirim bulat.
- Pengaturan gaya seni, bentuk, jumlah, dan prompt negatif menjadi
  chip ringkas di atas kotak ketik; ketuk chip untuk membuka panel
  pengaturan.
- Status generate, pesan verifikasi, dan error tampil sebagai
  gelembung pesan Bahasa Indonesia di percakapan, lengkap dengan
  progress bar tahap (verifikasi, mengirim, menunggu server,
  mengunduh gambar) yang hanya penuh saat gambar tiba.
- Riwayat percakapan tersimpan lokal (100 pesan terakhir) dan
  tampil lagi saat aplikasi dibuka; riwayat gambar versi lama
  dimigrasi menjadi gelembung gambar. Tombol Bersihkan menghapus
  riwayat chat.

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
