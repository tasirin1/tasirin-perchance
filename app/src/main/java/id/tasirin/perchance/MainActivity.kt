package id.tasirin.perchance

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Aplikasi native Tasirin Perchance, tampilan mirip chatbot.
 *
 * Layar utama adalah percakapan: gelembung pengguna berisi prompt,
 * gelembung aplikasi berisi gambar hasil. Pengaturan (gaya, bentuk,
 * jumlah, prompt negatif) tampil sebagai chip ringkas di atas kotak
 * ketik dan diubah lewat panel pengaturan.
 *
 * Di belakang layar aplikasi memanggil API gambar Perchance langsung:
 *   POST https://image-generation.perchance.org/api/generate
 *        ?userKey=<key>&requestId=<id>&adAccessCode=
 * Respons sukses memuat imageDownloadUrl untuk mengunduh gambar.
 *
 * userKey hanya diberikan ke sesi browser yang lolos verifikasi
 * Cloudflare, jadi aplikasi mengambilnya lewat WebView tersembunyi
 * yang membuka endpoint verifyUser, lalu menyimpan key itu lokal.
 * Cookie hasil verifikasi ikut dikirim pada permintaan native.
 * Bila verifikasi butuh sentuhan pengguna (checkbox Turnstile),
 * WebView ditampilkan sebentar dan pesan tampil sebagai gelembung
 * sistem di percakapan.
 */
class MainActivity : AppCompatActivity() {

    private data class Gaya(val nama: String, val templat: String)

    /** Satu entri percakapan yang tersimpan lokal. */
    private data class Pesan(
        val jenis: String, // "pengguna", "aplikasi", "sistem"
        val teks: String = "",
        val berkas: String = "" // path gambar untuk jenis "aplikasi"
    )

    private val daftarGaya = listOf(
        Gaya("Tanpa gaya", "{prompt}"),
        Gaya("Painted Anime", "painted anime illustration of {prompt}, painterly brush strokes, vibrant colors, detailed, masterpiece"),
        Gaya("Anime", "anime art of {prompt}, world-class masterpiece, 4k, best quality, anime art"),
        Gaya("Drawn Anime", "anime-style illustration with perfect clean lines, illustration of {prompt}, bold linework, cel shaded, detailed"),
        Gaya("Cute Anime", "adorable, cute, kawaii, {prompt}, cute moe anime character portrait, very detailed"),
        Gaya("Soft Anime", "{prompt}, anime masterpiece with soft lighting, gentle intricate style, highly detailed, 4k"),
        Gaya("Waifu", "{prompt}, waifu character portrait, 1girl, very high resolution, semi-realistic anime art, intricate"),
        Gaya("Professional Photo", "{prompt}, sharp focus, depth of field, 8k photo, HDR, professional lighting, DSLR, 75mm lens"),
        Gaya("Casual Photo", "casual photo of {prompt}, natural lighting, candid, detailed"),
        Gaya("Cinematic", "{prompt}, cinematic shot, dynamic lighting, 75mm, Technicolor, sharp focus, fine details, 8k"),
        Gaya("Digital Painting", "digital painting of {prompt}, highly detailed, vibrant colors, masterpiece"),
        Gaya("Concept Art", "concept art of {prompt}, detailed, dramatic lighting, masterpiece"),
        Gaya("Fantasy Painting", "fantasy painting of {prompt}, magical, detailed, vibrant, masterpiece"),
        Gaya("Studio Ghibli", "{prompt}, studio ghibli style, hand-drawn anime, soft colors, detailed background"),
        Gaya("Oil Painting", "oil painting of {prompt}, classical, detailed brush strokes, masterpiece"),
        Gaya("Watercolor", "watercolor painting of {prompt}, soft colors, delicate, detailed"),
        Gaya("Pixel Art", "pixel art of {prompt}, retro game style, detailed"),
        Gaya("Manga", "manga illustration of {prompt}, black and white, clean linework, detailed"),
        Gaya("Cartoon", "cartoon illustration of {prompt}, colorful, clean lines, detailed"),
        Gaya("3D Disney Character", "3d disney pixar style character of {prompt}, cute, detailed, vibrant")
    )
    private val daftarBentuk = listOf(
        "Persegi 768x768" to "768x768",
        "Potret 512x768" to "512x768",
        "Lanskap 768x512" to "768x512",
        "Persegi kecil 512x512" to "512x512"
    )

    private lateinit var gulirChat: ScrollView
    private lateinit var wadahChat: LinearLayout
    private lateinit var barisChip: LinearLayout
    private lateinit var kotakKetik: EditText
    private lateinit var tombolKirim: Button
    private lateinit var webVerifikasi: WebView
    private lateinit var tombolTutupVerifikasi: Button

    private val pelaksana = Executors.newSingleThreadExecutor()
    private val penangan = Handler(Looper.getMainLooper())
    private var sedangGenerate = false

    // Pengaturan terpilih (tersimpan lokal).
    private var indeksGaya = 1 // Painted Anime
    private var indeksBentuk = 0
    private var jumlahGambar = 1
    private var promptNegatif = ""

    // Gelembung status sementara (verifikasi / sedang generate).
    private var gelembungStatus: View? = null
    private var teksStatus: TextView? = null
    private var barStatus: ProgressBar? = null
    private var persenStatus: TextView? = null

    private fun dp(nilai: Int): Int =
        (nilai * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        gulirChat = findViewById(R.id.gulirChat)
        wadahChat = findViewById(R.id.wadahChat)
        barisChip = findViewById(R.id.barisChip)
        kotakKetik = findViewById(R.id.kotakKetik)
        tombolKirim = findViewById(R.id.tombolKirim)
        webVerifikasi = findViewById(R.id.webVerifikasi)
        tombolTutupVerifikasi = findViewById(R.id.tombolTutupVerifikasi)

        muatPengaturan()
        segarkanChip()
        siapkanWebVerifikasi()
        tombolTutupVerifikasi.setOnClickListener { sembunyikanVerifikasi() }
        tombolKirim.setOnClickListener { kirimPrompt() }
        findViewById<Button>(R.id.tombolBersihkan).setOnClickListener {
            konfirmasiBersihkan()
        }

        muatPercakapan()
    }

    // ---------- Pengaturan ----------

    private fun muatPengaturan() {
        val prefs = getSharedPreferences("perchance", Context.MODE_PRIVATE)
        indeksGaya = prefs.getInt("indeksGaya", 1).coerceIn(0, daftarGaya.lastIndex)
        indeksBentuk = prefs.getInt("indeksBentuk", 0).coerceIn(0, daftarBentuk.lastIndex)
        jumlahGambar = prefs.getInt("jumlahGambar", 1).coerceIn(1, 4)
        promptNegatif = prefs.getString("promptNegatif", "") ?: ""
    }

    private fun simpanPengaturan() {
        getSharedPreferences("perchance", Context.MODE_PRIVATE).edit()
            .putInt("indeksGaya", indeksGaya)
            .putInt("indeksBentuk", indeksBentuk)
            .putInt("jumlahGambar", jumlahGambar)
            .putString("promptNegatif", promptNegatif)
            .apply()
        segarkanChip()
    }

    private fun segarkanChip() {
        barisChip.removeAllViews()
        val chip = listOf(
            "🎨 " + daftarGaya[indeksGaya].nama,
            "▦ " + daftarBentuk[indeksBentuk].first.substringBefore(" "),
            "🖼 ×$jumlahGambar",
            if (promptNegatif.isBlank()) "🚫 Negatif: -"
            else "🚫 Negatif: " + promptNegatif.take(18)
        )
        for (teks in chip) {
            val tombol = Button(this).apply {
                text = teks
                isAllCaps = false
                textSize = 13f
                setTextColor(Color.parseColor("#D1D5DB"))
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)
                ).apply { marginEnd = dp(8) }
                setOnClickListener { bukaPanelPengaturan() }
            }
            barisChip.addView(tombol)
        }
    }

    /** Panel pengaturan: gaya, bentuk, jumlah, prompt negatif. */
    private fun bukaPanelPengaturan() {
        val wadah = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        fun label(teks: String) = TextView(this).apply {
            text = teks
            setTextColor(Color.parseColor("#E5E7EB"))
            textSize = 14f
            setPadding(0, dp(12), 0, dp(4))
        }
        fun spinner(isi: List<String>, terpilih: Int) = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item, isi
            )
            setSelection(terpilih)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
            )
        }
        val gayaEl = spinner(daftarGaya.map { it.nama }, indeksGaya)
        val bentukEl = spinner(daftarBentuk.map { it.first }, indeksBentuk)
        val jumlahEl = spinner(listOf("1", "2", "3", "4"), jumlahGambar - 1)
        val negatifEl = EditText(this).apply {
            hint = "blurry, deformed hands"
            setText(promptNegatif)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6B7280"))
        }
        wadah.addView(label("Gaya seni"))
        wadah.addView(gayaEl)
        wadah.addView(label("Bentuk"))
        wadah.addView(bentukEl)
        wadah.addView(label("Jumlah gambar"))
        wadah.addView(jumlahEl)
        wadah.addView(label("Prompt negatif (opsional)"))
        wadah.addView(negatifEl)

        AlertDialog.Builder(this)
            .setTitle("Pengaturan gambar")
            .setView(wadah)
            .setPositiveButton("Simpan") { _, _ ->
                indeksGaya = gayaEl.selectedItemPosition
                indeksBentuk = bentukEl.selectedItemPosition
                jumlahGambar = jumlahEl.selectedItemPosition + 1
                promptNegatif = negatifEl.text.toString().trim()
                simpanPengaturan()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ---------- Percakapan (gelembung chat) ----------

    private fun barisGelembung(kanan: Boolean): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (kanan) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

    private fun lebarMaksGelembung(): Int =
        (resources.displayMetrics.widthPixels * 0.78f).toInt()

    private fun tambahGelembungPengguna(teks: String) {
        val gelembung = TextView(this).apply {
            text = teks
            setTextColor(Color.WHITE)
            textSize = 15f
            setBackgroundResource(R.drawable.bg_gelembung_pengguna)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = lebarMaksGelembung()
        }
        barisGelembung(kanan = true).also {
            it.addView(gelembung)
            wadahChat.addView(it)
        }
        gulirKeBawah()
    }

    private fun tambahGelembungAplikasi(teks: String?, berkas: File?) {
        val isi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_gelembung_aplikasi)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        if (berkas != null && berkas.exists()) {
            val bitmap = BitmapFactory.decodeFile(berkas.absolutePath)
            val lebar = minOf(dp(260), lebarMaksGelembung() - dp(16))
            val tinggi = if (bitmap != null && bitmap.width > 0)
                lebar * bitmap.height / bitmap.width else lebar
            val gambar = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(lebar, tinggi)
                setOnClickListener { tampilkanBesar(berkas) }
            }
            isi.addView(gambar)
            isi.addView(TextView(this).apply {
                text = "Ketuk gambar untuk simpan / bagikan"
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 12f
                setPadding(dp(4), dp(6), dp(4), dp(2))
            })
        }
        if (!teks.isNullOrBlank()) {
            isi.addView(TextView(this).apply {
                text = teks
                setTextColor(Color.parseColor("#F3F4F6"))
                textSize = 15f
                setPadding(dp(6), dp(4), dp(6), dp(4))
                maxWidth = lebarMaksGelembung()
            })
        }
        barisGelembung(kanan = false).also {
            it.addView(isi)
            wadahChat.addView(it)
        }
        gulirKeBawah()
    }

    /** Gelembung sistem di tengah (verifikasi, info, error). */
    private fun tambahGelembungSistem(teks: String, error: Boolean = false) {
        val gelembung = TextView(this).apply {
            text = teks
            setTextColor(
                Color.parseColor(if (error) "#FCA5A5" else "#FCD34D")
            )
            textSize = 13f
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_gelembung_sistem)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            maxWidth = lebarMaksGelembung()
        }
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            addView(gelembung)
            wadahChat.addView(this)
        }
        gulirKeBawah()
    }

    /**
     * Gelembung balasan "sedang generate" dengan progress bar tahap.
     * API Perchance tidak memberi persen asli, jadi bar bergerak
     * mengikuti tahap nyata (verifikasi -> mengirim -> menunggu
     * server -> mengunduh gambar) dan hanya penuh saat gambar tiba.
     */
    private fun tampilkanStatus(teks: String, persen: Int = 10) {
        val label = teksStatus
        if (label != null && gelembungStatus?.parent != null) {
            label.text = teks
            barStatus?.progress = persen
            persenStatus?.text = "$persen%"
            gulirKeBawah()
            return
        }
        val labelBaru = TextView(this).apply {
            text = teks
            setTextColor(Color.parseColor("#D1D5DB"))
            textSize = 14f
        }
        val bar = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = persen
            layoutParams = LinearLayout.LayoutParams(dp(220), dp(10))
                .apply { topMargin = dp(10) }
        }
        val labelPersen = TextView(this).apply {
            text = "$persen%"
            setTextColor(Color.parseColor("#9CA3AF"))
            textSize = 12f
            setPadding(0, dp(4), 0, 0)
        }
        val isi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_gelembung_aplikasi)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(labelBaru)
            addView(bar)
            addView(labelPersen)
        }
        val baris = barisGelembung(kanan = false)
        baris.addView(isi)
        wadahChat.addView(baris)
        gelembungStatus = baris
        teksStatus = labelBaru
        barStatus = bar
        persenStatus = labelPersen
        gulirKeBawah()
    }

    private fun sembunyikanStatus() {
        gelembungStatus?.let { wadahChat.removeView(it) }
        gelembungStatus = null
        teksStatus = null
        barStatus = null
        persenStatus = null
    }

    private fun gulirKeBawah() {
        gulirChat.post { gulirChat.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- Riwayat percakapan lokal ----------

    private fun simpanPesan(pesan: Pesan) {
        val prefs = getSharedPreferences("perchance", Context.MODE_PRIVATE)
        val larik = try {
            JSONArray(prefs.getString("riwayatChat", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        larik.put(JSONObject()
            .put("jenis", pesan.jenis)
            .put("teks", pesan.teks)
            .put("berkas", pesan.berkas))
        // Simpan 100 pesan terakhir saja.
        val mulai = maxOf(0, larik.length() - 100)
        val dipangkas = JSONArray()
        for (i in mulai until larik.length()) dipangkas.put(larik.get(i))
        prefs.edit().putString("riwayatChat", dipangkas.toString()).apply()
    }

    private fun muatPercakapan() {
        val prefs = getSharedPreferences("perchance", Context.MODE_PRIVATE)
        val larik = try {
            JSONArray(prefs.getString("riwayatChat", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        if (larik.length() == 0) {
            // Migrasi riwayat gambar versi lama: tampilkan sebagai
            // gelembung aplikasi, tertua di atas.
            val folder = File(filesDir, "riwayat")
            val berkasLama = folder.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.lastModified() }
                ?.takeLast(30)
                ?: emptyList()
            if (berkasLama.isEmpty()) {
                tambahGelembungAplikasi(
                    "Halo sayang 💗 Tulis prompt gambar di bawah, " +
                        "lalu ketuk tombol kirim. Gaya, bentuk, dan " +
                        "jumlah bisa diubah lewat chip di atas kotak ketik.",
                    null
                )
                return
            }
            for (berkas in berkasLama) {
                tambahGelembungAplikasi(null, berkas)
                simpanPesan(Pesan("aplikasi", berkas = berkas.absolutePath))
            }
            return
        }
        for (i in 0 until larik.length()) {
            val obj = larik.optJSONObject(i) ?: continue
            val jenis = obj.optString("jenis")
            val teks = obj.optString("teks")
            val berkas = obj.optString("berkas")
            when (jenis) {
                "pengguna" -> tambahGelembungPengguna(teks)
                "sistem" -> tambahGelembungSistem(teks)
                else -> {
                    val file = if (berkas.isBlank()) null else File(berkas)
                    if (file != null && !file.exists()) continue
                    tambahGelembungAplikasi(teks.ifBlank { null }, file)
                }
            }
        }
        gulirKeBawah()
    }

    private fun konfirmasiBersihkan() {
        AlertDialog.Builder(this)
            .setTitle("Bersihkan percakapan?")
            .setMessage("Riwayat chat di layar dihapus. Gambar yang sudah tersimpan di galeri tidak ikut terhapus.")
            .setPositiveButton("Bersihkan") { _, _ ->
                getSharedPreferences("perchance", Context.MODE_PRIVATE)
                    .edit().remove("riwayatChat").apply()
                wadahChat.removeAllViews()
                gelembungStatus = null
                teksStatus = null
                barStatus = null
                persenStatus = null
                tambahGelembungAplikasi(
                    "Percakapan dibersihkan. Tulis prompt baru di bawah ya sayang 💗",
                    null
                )
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // ---------- Verifikasi / userKey ----------

    private fun siapkanWebVerifikasi() {
        val s = webVerifikasi.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webVerifikasi, true)
        webVerifikasi.webViewClient = WebViewClient()
    }

    private fun sembunyikanVerifikasi() {
        webVerifikasi.alpha = 0f
        webVerifikasi.isClickable = false
        tombolTutupVerifikasi.visibility = View.GONE
    }

    private fun tampilkanVerifikasi() {
        webVerifikasi.alpha = 1f
        webVerifikasi.isClickable = true
        tombolTutupVerifikasi.visibility = View.VISIBLE
        tambahGelembungSistem(
            "Verifikasi sekali ya sayang: selesaikan pemeriksaan di " +
                "layar ini, sesudah itu generate jalan sendiri."
        )
    }

    /**
     * Ambil userKey. Bila [paksa] false dan key tersimpan ada, pakai itu.
     * Selain itu buka verifyUser di WebView tersembunyi dan tunggu
     * sampai isi halaman memuat userKey (atau tampilkan WebView bila
     * Cloudflare meminta sentuhan pengguna). Callback di thread utama.
     */
    private fun ambilUserKey(paksa: Boolean, selesai: (String?) -> Unit) {
        val prefs = getSharedPreferences("perchance", Context.MODE_PRIVATE)
        val tersimpan = prefs.getString("userKey", null)
        if (!paksa && !tersimpan.isNullOrBlank()) {
            selesai(tersimpan)
            return
        }
        tampilkanStatus("Verifikasi sesi Perchance...", 10)
        val url = "https://image-generation.perchance.org/api/verifyUser" +
            "?thread=0&__cacheBust=" + Random.nextDouble()
        webVerifikasi.loadUrl(url)

        val mulai = System.currentTimeMillis()
        var sudahDitampilkan = false
        fun periksa() {
            webVerifikasi.evaluateJavascript(
                "(function(){return document.body?document.body.innerText:''})()"
            ) { mentah ->
                val teks = (mentah ?: "").replace("\\\"", "\"")
                val cocok = Regex("\"userKey\"\\s*:\\s*\"([0-9a-fA-F]{32,})\"").find(teks)
                when {
                    cocok != null -> {
                        val key = cocok.groupValues[1]
                        prefs.edit().putString("userKey", key).apply()
                        CookieManager.getInstance().flush()
                        sembunyikanVerifikasi()
                        selesai(key)
                    }
                    teks.contains("too_many_requests") -> {
                        sembunyikanVerifikasi()
                        sembunyikanStatus()
                        tambahGelembungSistem(
                            "Perchance lagi membatasi permintaan (too many " +
                                "requests). Tunggu sebentar lalu coba lagi.",
                            error = true
                        )
                        selesai(null)
                    }
                    System.currentTimeMillis() - mulai > 90_000 -> {
                        sembunyikanVerifikasi()
                        sembunyikanStatus()
                        tambahGelembungSistem(
                            "Verifikasi Perchance tidak selesai dalam 90 " +
                                "detik. Coba lagi; bila muncul checkbox, " +
                                "ketuk checkbox-nya.",
                            error = true
                        )
                        selesai(null)
                    }
                    else -> {
                        if (!sudahDitampilkan &&
                            System.currentTimeMillis() - mulai > 8_000
                        ) {
                            sudahDitampilkan = true
                            tampilkanVerifikasi()
                        }
                        penangan.postDelayed({ periksa() }, 1_000)
                    }
                }
            }
        }
        penangan.postDelayed({ periksa() }, 1_500)
    }

    // ---------- Generate ----------

    private fun kirimPrompt() {
        if (sedangGenerate) return
        val promptMentah = kotakKetik.text.toString().trim()
        if (promptMentah.isEmpty()) {
            Toast.makeText(this, "Tulis prompt dulu ya sayang", Toast.LENGTH_SHORT).show()
            return
        }
        val gaya = daftarGaya[indeksGaya]
        val prompt = gaya.templat.replace("{prompt}", promptMentah)
        val resolusi = daftarBentuk[indeksBentuk].second
        val jumlah = jumlahGambar
        val negatif = promptNegatif

        kotakKetik.setText("")
        tambahGelembungPengguna(promptMentah)
        simpanPesan(Pesan("pengguna", teks = promptMentah))

        sedangGenerate = true
        tombolKirim.isEnabled = false
        tombolKirim.alpha = 0.5f
        tampilkanStatus("Menyiapkan generate $jumlah gambar...", 15)

        ambilUserKey(paksa = false) { keyAwal ->
            if (keyAwal == null) {
                akhiriGenerate()
                return@ambilUserKey
            }
            pelaksana.execute {
                var key: String = keyAwal
                for (i in 0 until jumlah) {
                    runOnUiThread {
                        tampilkanStatus(
                            "Gambar ${i + 1} dari $jumlah: mengirim prompt...",
                            30
                        )
                    }
                    var percobaan = 0
                    var beres = false
                    while (!beres && percobaan < 2) {
                        percobaan++
                        try {
                            val berkas = generateSatu(key, prompt, negatif, resolusi) { tahap, persen ->
                                runOnUiThread {
                                    tampilkanStatus(
                                        "Gambar ${i + 1} dari $jumlah: $tahap",
                                        persen
                                    )
                                }
                            }
                            runOnUiThread {
                                tambahGelembungAplikasi(null, berkas)
                                simpanPesan(
                                    Pesan("aplikasi", berkas = berkas.absolutePath)
                                )
                                // Status tetap di paling bawah.
                                gelembungStatus?.let { wadahChat.bringChildToFront(it) }
                                gulirKeBawah()
                            }
                            beres = true
                        } catch (e: KeyKedaluwarsa) {
                            if (percobaan >= 2) {
                                gagalGenerate(
                                    "userKey Perchance kedaluwarsa dan " +
                                        "verifikasi ulang gagal. Coba lagi " +
                                        "sebentar lagi."
                                )
                                beres = true
                            } else {
                                val keyBaru = ambilUserKeySinkron()
                                if (keyBaru == null) {
                                    gagalGenerate(
                                        "userKey kedaluwarsa, verifikasi " +
                                            "ulang tidak selesai."
                                    )
                                    beres = true
                                } else {
                                    key = keyBaru
                                }
                            }
                        } catch (e: Exception) {
                            gagalGenerate(pesanGalat(e))
                            beres = true
                        }
                    }
                }
                runOnUiThread { akhiriGenerate() }
            }
        }
    }

    private fun akhiriGenerate() {
        sembunyikanStatus()
        sedangGenerate = false
        tombolKirim.isEnabled = true
        tombolKirim.alpha = 1f
        gulirKeBawah()
    }

    private fun gagalGenerate(pesan: String) {
        runOnUiThread {
            tambahGelembungSistem(pesan, error = true)
            simpanPesan(Pesan("sistem", teks = pesan))
            gelembungStatus?.let { wadahChat.bringChildToFront(it) }
            gulirKeBawah()
        }
    }

    private class KeyKedaluwarsa : Exception()

    /** Versi sinkron untuk thread latar: tunggu callback ambilUserKey. */
    private fun ambilUserKeySinkron(): String? {
        val kunci = Object()
        var hasilKey: String? = null
        var selesai = false
        runOnUiThread {
            ambilUserKey(paksa = true) { key ->
                synchronized(kunci) {
                    hasilKey = key
                    selesai = true
                    kunci.notifyAll()
                }
            }
        }
        synchronized(kunci) {
            val batas = System.currentTimeMillis() + 100_000
            while (!selesai && System.currentTimeMillis() < batas) {
                kunci.wait(1_000)
            }
        }
        return hasilKey
    }

    private fun generateSatu(
        userKey: String,
        prompt: String,
        negatif: String,
        resolusi: String,
        onTahap: (String, Int) -> Unit = { _, _ -> }
    ): File {
        val requestId = Random.nextDouble().toString()
        val body = JSONObject()
            .put("prompt", prompt)
            .put("negativePrompt", negatif)
            .put("seed", -1)
            .put("resolution", resolusi)
            .put("guidanceScale", 7)
            .put("channel", "ai-text-to-image-generator")
            .put("subChannel", "public")
            .put("userKey", userKey)
            .put("adAccessCode", "")
            .put("requestId", requestId)
            .toString()

        val url = "https://image-generation.perchance.org/api/generate" +
            "?userKey=" + URLEncoder.encode(userKey, "UTF-8") +
            "&requestId=" + URLEncoder.encode(requestId, "UTF-8") +
            "&adAccessCode=&__cacheBust=" + Random.nextDouble()

        onTahap("menunggu server Perchance... (biasanya 10-30 detik)", 60)
        val (kode, teks) = permintaanHttp(url, body)
        if (teks.contains("invalid_key") || teks.contains("not_verified")) {
            throw KeyKedaluwarsa()
        }
        if (kode == 403 || teks.contains("Just a moment")) {
            throw KeyKedaluwarsa()
        }
        val json = try {
            JSONObject(teks)
        } catch (e: Exception) {
            throw Exception("Balasan Perchance tidak terbaca (HTTP $kode).")
        }
        val status = json.optString("status")
        if (status != "success") {
            if (status.contains("invalid") || status.contains("verif")) throw KeyKedaluwarsa()
            throw Exception("Perchance menolak: ${status.ifBlank { "status kosong" }} (HTTP $kode).")
        }
        var unduh = json.optString("imageDownloadUrl")
        if (unduh.isBlank()) {
            val id = json.optString("imageId")
            if (id.isBlank()) throw Exception("Perchance tidak memberi tautan gambar.")
            unduh = "/api/downloadTemporaryImage?imageId=" + URLEncoder.encode(id, "UTF-8")
        }
        val urlGambar = if (unduh.startsWith("http")) unduh
            else "https://image-generation.perchance.org" + unduh
        onTahap("mengunduh gambar...", 90)
        val (kodeGambar, bytes) = permintaanHttpBytes(urlGambar)
        if (kodeGambar != 200 || bytes.isEmpty()) {
            throw Exception("Unduh gambar gagal (HTTP $kodeGambar).")
        }
        val ekstensi = json.optString("fileExtension", "jpeg").ifBlank { "jpeg" }
        val folder = File(filesDir, "riwayat").apply { mkdirs() }
        val berkas = File(folder, "perchance-${System.currentTimeMillis()}-${Random.nextInt(100000)}.$ekstensi")
        berkas.writeBytes(bytes)
        onTahap("gambar tiba", 100)
        return berkas
    }

    private fun permintaanHttp(url: String, body: String?): Pair<Int, String> {
        val (kode, bytes) = permintaanHttpBytes(url, body)
        return kode to String(bytes, Charsets.UTF_8)
    }

    private fun permintaanHttpBytes(url: String, body: String? = null): Pair<Int, ByteArray> {
        val koneksi = URL(url).openConnection() as HttpURLConnection
        koneksi.connectTimeout = 30_000
        koneksi.readTimeout = 180_000
        koneksi.setRequestProperty("User-Agent", webVerifikasi.settings.userAgentString ?: "Mozilla/5.0")
        koneksi.setRequestProperty("Referer", "https://image-generation.perchance.org/embed")
        koneksi.setRequestProperty("Origin", "https://image-generation.perchance.org")
        val cookie = CookieManager.getInstance()
            .getCookie("https://image-generation.perchance.org")
        if (!cookie.isNullOrBlank()) koneksi.setRequestProperty("Cookie", cookie)
        if (body != null) {
            koneksi.requestMethod = "POST"
            koneksi.doOutput = true
            koneksi.setRequestProperty("Content-Type", "text/plain;charset=UTF-8")
            koneksi.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val kode = koneksi.responseCode
        val aliran = if (kode in 200..299) koneksi.inputStream else koneksi.errorStream
        val bytes = aliran?.readBytes() ?: ByteArray(0)
        koneksi.disconnect()
        return kode to bytes
    }

    private fun pesanGalat(e: Exception): String {
        val pesan = e.message ?: e.javaClass.simpleName
        return when {
            pesan.contains("Unable to resolve host") ||
                pesan.contains("Network is unreachable") ->
                "Tidak ada internet. Periksa koneksi lalu coba lagi."
            pesan.contains("timeout", ignoreCase = true) ->
                "Perchance terlalu lama menjawab. Coba lagi."
            else -> "Gagal generate: $pesan"
        }
    }

    // ---------- Lihat besar, simpan, bagikan ----------

    private fun tampilkanBesar(berkas: File) {
        val gambar = ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeFile(berkas.absolutePath))
            adjustViewBounds = true
        }
        AlertDialog.Builder(this)
            .setView(gambar)
            .setPositiveButton("Simpan ke galeri") { _, _ -> simpanKeGaleri(berkas) }
            .setNeutralButton("Bagikan") { _, _ -> bagikan(berkas) }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun simpanKeGaleri(berkas: File) {
        pelaksana.execute {
            try {
                val nama = "TasirinPerchance-${berkas.name}"
                val mime = if (berkas.extension.lowercase() == "png") "image/png" else "image/jpeg"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val nilai = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, nama)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            Environment.DIRECTORY_PICTURES + "/TasirinPerchance"
                        )
                    }
                    val uri = contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, nilai
                    ) ?: throw Exception("MediaStore menolak")
                    contentResolver.openOutputStream(uri)?.use { keluar ->
                        berkas.inputStream().use { it.copyTo(keluar) }
                    } ?: throw Exception("Tidak bisa menulis berkas")
                } else {
                    @Suppress("DEPRECATION")
                    val folder = File(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_PICTURES
                        ), "TasirinPerchance"
                    ).apply { mkdirs() }
                    berkas.copyTo(File(folder, nama), overwrite = true)
                }
                runOnUiThread {
                    Toast.makeText(this, "Tersimpan di galeri (Pictures/TasirinPerchance)", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Gagal menyimpan: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun bagikan(berkas: File) {
        val uri: Uri = FileProvider.getUriForFile(
            this, "id.tasirin.perchance.berkas", berkas
        )
        val mime = if (berkas.extension.lowercase() == "png") "image/png" else "image/jpeg"
        val kirim = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(kirim, "Bagikan gambar"))
    }
}
