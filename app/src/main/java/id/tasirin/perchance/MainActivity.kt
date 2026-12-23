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
import android.util.Base64
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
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
 * Di belakang layar aplikasi memakai embed resmi Perchance
 * (image-generation.perchance.org/embed) sebagai iframe di dalam
 * halaman induk lokal, meniru cara text-to-image-plugin resmi:
 * hash berisi saveChannel/iframeId/requestId dan halaman induk
 * membalas pesan readyForData dari embed dengan originNotify.
 * Tanpa halaman induk itu embed berhenti di teks "Starting..."
 * selamanya (bukti lapangan v0.3.2, log 13:24-13:26 WIB).
 * Panel embed ditampilkan selama generate supaya inisialisasi dan
 * verifikasi Turnstile terlihat dan bisa diketuk pengguna.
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
    private val logDiagnostik = mutableListOf<String>()
    private var cobaLagiTertunda: (() -> Unit)? = null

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
        findViewById<Button>(R.id.tombolLog).setOnClickListener {
            tampilkanLogDiagnostik()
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
    private fun tambahGelembungSistem(
        teks: String,
        error: Boolean = false,
        cobaLagi: (() -> Unit)? = null
    ) {
        val isi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.bg_gelembung_sistem)
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        val gelembung = TextView(this).apply {
            text = teks
            setTextColor(
                Color.parseColor(if (error) "#FCA5A5" else "#FCD34D")
            )
            textSize = 13f
            gravity = Gravity.CENTER
            maxWidth = lebarMaksGelembung()
            if (error) {
                setOnLongClickListener {
                    tampilkanLogDiagnostik()
                    true
                }
            }
        }
        isi.addView(gelembung)
        if (error) {
            isi.addView(TextView(this).apply {
                text = "Tekan lama pesan ini untuk log diagnostik"
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
        }
        if (cobaLagi != null) {
            isi.addView(Button(this).apply {
                text = "Coba lagi"
                isAllCaps = false
                textSize = 13f
                setOnClickListener {
                    if (sedangGenerate) {
                        cobaLagiTertunda = cobaLagi
                        Toast.makeText(
                            this@MainActivity,
                            "Menunggu generate berjalan selesai dulu ya sayang",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        cobaLagi()
                    }
                }
            })
        }
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            addView(isi)
            wadahChat.addView(this)
        }
        gulirKeBawah()
    }

    private fun catatLog(pesan: String) {
        val jam = java.text.SimpleDateFormat(
            "HH:mm:ss", java.util.Locale.US
        ).format(java.util.Date())
        // Jangan pernah mencatat userKey/token/URL bertanda tangan.
        val bersih = pesan
            .replace(Regex("userKey=[^&\\s]+"), "userKey=<disembunyikan>")
            .replace(Regex("token=[^&\\s]+"), "token=<disembunyikan>")
            .take(500)
        synchronized(logDiagnostik) {
            logDiagnostik.add("$jam $bersih")
            while (logDiagnostik.size > 120) logDiagnostik.removeAt(0)
        }
    }

    private fun tampilkanLogDiagnostik() {
        val teks = synchronized(logDiagnostik) {
            if (logDiagnostik.isEmpty()) {
                "Belum ada log. Coba generate satu gambar dulu ya sayang."
            } else {
                logDiagnostik.joinToString("\n")
            }
        }
        val tampilan = TextView(this).apply {
            text = teks
            textSize = 12f
            setTextColor(Color.parseColor("#E5E7EB"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        val gulir = ScrollView(this).apply { addView(tampilan) }
        AlertDialog.Builder(this)
            .setTitle("Log diagnostik")
            .setView(gulir)
            .setPositiveButton("Tutup", null)
            .show()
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
        s.mediaPlaybackRequiresUserGesture = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webVerifikasi, true)
        webVerifikasi.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(pesan: ConsoleMessage?): Boolean {
                val teks = pesan?.message().orEmpty()
                if (teks.isNotBlank()) {
                    catatLog("konsol embed: ${teks.take(240)}")
                }
                return true
            }
        }
        webVerifikasi.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                catatLog("halaman induk embed selesai dimuat")
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    catatLog(
                        "galat muat embed: ${error?.errorCode} " +
                            "${error?.description}"
                    )
                }
            }
        }
    }

    private fun sembunyikanVerifikasi() {
        // Tetap ter-layout (bukan GONE) supaya timer/IntersectionObserver
        // embed tidak berhenti, tetapi tidak menutupi chat.
        val lp = webVerifikasi.layoutParams as android.widget.FrameLayout.LayoutParams
        lp.height = dp(1)
        lp.gravity = Gravity.BOTTOM
        webVerifikasi.layoutParams = lp
        webVerifikasi.alpha = 0.01f
        webVerifikasi.isClickable = false
        webVerifikasi.isFocusable = false
        tombolTutupVerifikasi.visibility = View.GONE
    }

    private fun tampilkanVerifikasi(alasan: String, denganPesan: Boolean = true) {
        val lp = webVerifikasi.layoutParams as android.widget.FrameLayout.LayoutParams
        lp.height = (resources.displayMetrics.heightPixels * 0.48f).toInt()
        lp.gravity = Gravity.BOTTOM
        webVerifikasi.layoutParams = lp
        webVerifikasi.alpha = 1f
        webVerifikasi.isClickable = true
        webVerifikasi.isFocusable = true
        webVerifikasi.isFocusableInTouchMode = true
        webVerifikasi.bringToFront()
        tombolTutupVerifikasi.visibility = View.VISIBLE
        tombolTutupVerifikasi.bringToFront()
        catatLog("panel embed ditampilkan: $alasan")
        if (denganPesan) {
            tambahGelembungSistem(
                "Ketuk verifikasinya ya sayang 💗 Selesaikan pemeriksaan " +
                    "di panel bawah ini, sesudah lolos generate lanjut sendiri."
            )
        }
    }

    /**
     * Generate satu gambar lewat embed resmi Perchance.
     *
     * Bukti lapangan v0.3.2: embed dibuka sebagai halaman utama
     * WebView (tanpa induk) berhenti di teks "Starting..." 150
     * detik, turnstile=false. Kode text-to-image-plugin resmi
     * menunjukkan embed adalah iframe yang menunggu halaman induk:
     * hash wajib berisi saveChannel, iframeId, requestId format
     * Math.random(), dan induk membalas pesan readyForData dengan
     * postMessage {type:"originNotify", frameId} ke embed, lalu
     * menerima hasil lewat pesan {type:"finished", dataUrl}.
     * Induk juga wajib membalas dua permintaan embed lain
     * (log lapangan v0.3.3 13:36-13:38 WIB, diam 150 detik):
     * textEncoderRequest -> textEncoderAck + host.js dari
     * server gambar (installTextEncoder plugin resmi), dan
     * plsGibAccessCodeForAdPoweredStuff -> kode dari
     * /api/getAccessCodeForAdPoweredStuff dibalas sebagai
     * okayYouMayHaveCodeForAdPoweredStuff (halaman generator
     * Perchance). Error konsol waitingSubtitleEl berasal dari
     * dalam embed sendiri, bukan induk.
     * Versi ini membuat halaman induk lokal persis pola itu dan
     * menampilkan panel embed sejak awal generate.
     */
    private fun generateViaEmbed(
        prompt: String,
        negatif: String,
        resolusi: String,
        onTahap: (String, Int) -> Unit,
        selesai: (File?, String?) -> Unit
    ) {
        onTahap("menyiapkan embed Perchance...", 10)
        catatLog("mulai generate resolusi=$resolusi")
        // Field hash persis urlHashData text-to-image-plugin resmi.
        val iframeId = "id" + Random.nextLong(100000000000L, 999999999999L)
        val hash = JSONObject()
            .put("saveChannel", "ai-text-to-image-generator")
            .put("saveTitle", "")
            .put("saveDescription", "")
            .put("prompt", prompt)
            .put("seed", -1)
            .put("resolution", resolusi)
            .put("guidanceScale", 7)
            .put("defaultGuidanceScale", 7)
            .put("negativePrompt", negatif)
            .put("requestId", "0." + Random.nextLong(100000000000L, 999999999999L))
            .put("iframeId", iframeId)
            .put("hideGalleryButtons", true)
            .toString()
        // Uri.encode setara encodeURIComponent yang dipakai plugin;
        // URLEncoder lama mengubah spasi jadi '+' yang tidak
        // dikembalikan decodeURIComponent di sisi embed.
        val urlEmbed = "https://image-generation.perchance.org/embed#" +
            Uri.encode(hash)
        catatLog("embed iframeId=$iframeId hash=${hash.length} karakter")
        // Halaman induk lokal: memasang pendengar pesan SEBELUM
        // iframe dibuat, membalas readyForData dengan originNotify
        // (handshake wajib plugin resmi), dan menyimpan hasil
        // finished/dataUrl untuk dibaca native.
        val htmlInduk = """
            <!DOCTYPE html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>html,body{margin:0;padding:0;background:#111;height:100%}
            iframe{border:0;width:100%;height:100%;display:block;background:transparent}
            </style></head><body><script>
            window.__tasirinHasil='';
            window.__tasirinPesan='';
            window.__tasirinLog=[];
            var iframeId='$iframeId';
            var serverOrigin='https://image-generation.perchance.org';
            function catat(t){window.__tasirinLog.push(t);
              if(window.__tasirinLog.length>40)window.__tasirinLog.shift();}
            // --- Text encoder induk (persis installTextEncoder
            // text-to-image-plugin resmi): embed mengirim
            // textEncoderRequest, induk membalas textEncoderAck
            // lalu memuat host.js dari server gambar dan
            // menyerahkan permintaan ke host itu; hasil dikirim
            // host sebagai textEncoderResult. Tanpa balasan ini
            // embed diam menunggu (log lapangan 13:36-13:38 WIB).
            var enc={host:null,loading:false,waiting:[],tries:0,urls:0,failedAt:-Infinity};
            function encFail(ev){try{ev.source.postMessage(
              {type:'textEncoderResult',key:ev.data.key,error:'host_load'},
              serverOrigin);}catch(x){}}
            function encAdopt(m){if(enc.host)return;
              try{enc.host=m.createHost({serverOrigin:serverOrigin});}
              catch(x){catat('text encoder host gagal dibuat');return;}
              catat('text encoder host siap');
              enc.waiting.splice(0).forEach(function(ev){
                try{enc.host.receive(ev,true);}catch(x){encFail(ev);}});}
            function encLoad(){if(enc.host||enc.loading)return;
              enc.loading=true;
              var url=serverOrigin+'/text-encoder/host.js?cloudflareCacheEverything=true'+
                (enc.urls?'&try='+enc.urls:'');enc.urls++;
              var imported=import(url);
              var timer=setTimeout(function(){catat('text encoder host timeout 20d');},20000);
              imported.then(function(m){clearTimeout(timer);
                enc.loading=false;enc.tries=0;encAdopt(m);})
              .catch(function(err){clearTimeout(timer);
                catat('text encoder host gagal muat: '+err);
                if(++enc.tries<3){enc.loading=false;
                  setTimeout(encLoad,enc.tries===1?4000:20000);}
                else{enc.tries=0;enc.loading=false;
                  enc.failedAt=performance.now();
                  enc.waiting.splice(0).forEach(encFail);}});}
            // --- Kode iklan (persis halaman generator Perchance):
            // embed mengirim plsGibAccessCodeForAdPoweredStuff,
            // induk mengambil kode dari
            // /api/getAccessCodeForAdPoweredStuff (cache 10 menit)
            // dan membalas okayYouMayHaveCodeForAdPoweredStuff♡
            // berisi code. Induk asli hanya membalas bila iklan
            // tampil/pengguna login; di sini kode tetap diambil
            // dari endpoint resmi yang sama dan statusnya dicatat
            // jujur di log (tanpa mencatat kodenya).
            var kodeIklan=null,kodeIklanPada=0;
            function balasKodeIklan(ev){
              function kirim(code){
                try{ev.source.postMessage(
                  {type:'okayYouMayHaveCodeForAdPoweredStuff\u2661',code:code},
                  serverOrigin);
                  catat('kode iklan dibalas ('+(code?code.length:0)+' karakter)');
                }catch(x){}}
              if(kodeIklan&&Date.now()-kodeIklanPada<10*60*1000){
                kirim(kodeIklan);return;}
              fetch('/api/getAccessCodeForAdPoweredStuff?__cacheBust='+
                Math.round(Date.now()/(1000*60*10)))
              .then(function(r){catat('ambil kode iklan status '+r.status);
                return r.text();})
              .then(function(code){kodeIklan=code;kodeIklanPada=Date.now();
                kirim(code);})
              .catch(function(err){catat('ambil kode iklan gagal: '+err);
                kirim('');});}
            window.addEventListener('message',function(e){
              var d=e.data||{};
              catat('pesan '+(d.type||'?')+' id='+(d.id||'')+' asal='+e.origin);
              if(e.origin===serverOrigin&&d.type==='textEncoderRequest'&&
                  typeof d.key==='string'){
                if(enc.host){try{enc.host.receive(e);}catch(x){encFail(e);}}
                else{
                  try{e.source.postMessage(
                    {type:'textEncoderAck',key:d.key},serverOrigin);}catch(x){}
                  catat('textEncoderAck terkirim');
                  if(performance.now()-enc.failedAt<30000)encFail(e);
                  else{enc.waiting.push(e);encLoad();}}
              }
              if(e.origin===serverOrigin&&
                  d.type==='plsGibAccessCodeForAdPoweredStuff'){
                balasKodeIklan(e);
              }
              if(d.type==='readyForData'&&d.id===iframeId){
                var f=document.getElementById(iframeId);
                if(f&&f.contentWindow){
                  f.contentWindow.postMessage(
                    {type:'originNotify',frameId:iframeId},serverOrigin);
                  catat('originNotify terkirim');
                }
              }
              if(d.type==='finished'&&d.id===iframeId&&d.dataUrl){
                window.__tasirinHasil=d.dataUrl;
                catat('finished dataUrl '+d.dataUrl.length+' karakter');
              }
              try{window.__tasirinPesan=JSON.stringify(d).substring(0,1000);}
              catch(x){}
            });
            var f=document.createElement('iframe');
            f.id=iframeId;
            f.className='text-to-image-plugin-image-iframe '+iframeId;
            f.setAttribute('allow','clipboard-write');
            f.onload=function(){catat('iframe embed termuat');};
            f.src=${JSONObject.quote(urlEmbed)};
            document.body.appendChild(f);
            </script></body></html>
        """
        // Panel tampil sejak awal: embed butuh terlihat untuk
        // inisialisasi/Turnstile, bukan 1dp alpha 0,01.
        tampilkanVerifikasi("generate dimulai", denganPesan = false)
        webVerifikasi.loadDataWithBaseURL(
            "https://perchance.org/ai-text-to-image-generator",
            htmlInduk, "text/html", "UTF-8", null
        )

        val mulai = System.currentTimeMillis()
        var logTerakhir = ""
        var selesaiSudah = false

        fun akhiri(berkas: File?, galat: String?) {
            if (selesaiSudah) return
            selesaiSudah = true
            sembunyikanVerifikasi()
            catatLog(
                if (berkas != null) "generate berhasil: ${berkas.name}"
                else "generate gagal: $galat"
            )
            selesai(berkas, galat)
        }

        fun simpanDataUrl(src: String) {
            onTahap("mengunduh gambar...", 90)
            pelaksana.execute {
                try {
                    val bytes = Base64.decode(
                        src.substringAfter(","), Base64.DEFAULT
                    )
                    if (bytes.size < 1024) throw Exception("gambar terlalu kecil")
                    val ekstensi =
                        if (src.startsWith("data:image/png")) "png" else "jpeg"
                    val folder = File(filesDir, "riwayat").apply { mkdirs() }
                    val berkas = File(
                        folder,
                        "perchance-${System.currentTimeMillis()}-" +
                            "${Random.nextInt(100000)}.$ekstensi"
                    )
                    berkas.writeBytes(bytes)
                    runOnUiThread {
                        onTahap("gambar tiba", 100)
                        akhiri(berkas, null)
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        akhiri(null, "Gambar hasil tidak terbaca. Coba lagi ya sayang.")
                    }
                }
            }
        }

        fun periksa() {
            if (selesaiSudah) return
            // Probe halaman induk: hasil finished/dataUrl, pesan
            // terakhir, dan log handshake (readyForData ->
            // originNotify -> finished). DOM iframe embed lintas
            // origin memang tidak bisa dibaca dari induk.
            val js = "(function(){try{" +
                "return JSON.stringify({" +
                "src:window.__tasirinHasil||''," +
                "pesan:(window.__tasirinPesan||'').substring(0,1000)," +
                "log:(window.__tasirinLog||[]).join(' | ')});" +
                "}catch(e){return JSON.stringify({src:'',pesan:''," +
                "log:'galat:'+e})}})()"
            webVerifikasi.evaluateJavascript(js) { mentah ->
                if (selesaiSudah) return@evaluateJavascript
                var src = ""
                var pesan = ""
                var logInduk = ""
                try {
                    val luar = org.json.JSONTokener(mentah ?: "null").nextValue()
                    val obj = JSONObject(luar as String)
                    src = obj.optString("src")
                    pesan = obj.optString("pesan")
                    logInduk = obj.optString("log")
                } catch (e: Exception) {
                    // Halaman induk belum siap; lanjut polling.
                }
                val gabungan = "$pesan $logInduk"
                val lewat = System.currentTimeMillis() - mulai
                val detik = (lewat / 1000).toInt()
                val embedMulai = logInduk.contains("readyForData")
                val ringkas = "probe ${detik}d embedMulai=$embedMulai " +
                    "src=${src.take(24)} log=${logInduk.takeLast(220)}"
                if (ringkas != logTerakhir && detik % 5 == 0) {
                    logTerakhir = ringkas
                    catatLog(ringkas)
                }
                when {
                    src.startsWith("data:image") && src.contains(",") &&
                        src.length > 5000 -> simpanDataUrl(src)
                    gabungan.contains("client_update_required") -> akhiri(
                        null,
                        "Server Perchance meminta pembaruan klien dan " +
                            "menolak cara ini. Perchance berubah lagi; " +
                            "aplikasi perlu diperbarui. Log diagnostik " +
                            "bisa dilihat dengan menekan lama pesan ini."
                    )
                    gabungan.contains("too_many_requests") -> akhiri(
                        null,
                        "Perchance lagi membatasi permintaan (too many " +
                            "requests). Tunggu sebentar lalu coba lagi ya sayang."
                    )
                    lewat > 150_000 -> akhiri(
                        null,
                        "Generate tidak selesai dalam 150 detik " +
                            "(embedMulai=$embedMulai). Coba lagi ya " +
                            "sayang; log diagnostik bisa dilihat dengan " +
                            "menekan lama pesan ini."
                    )
                    else -> {
                        val tahap = when {
                            !embedMulai && lewat < 20_000 ->
                                "embed Perchance mulai... ${detik} detik " +
                                    "(panel di bawah, ketuk verifikasi " +
                                    "bila muncul)" to 20
                            !embedMulai ->
                                "embed belum memberi sinyal... " +
                                    "${detik} detik (lihat panel di bawah, " +
                                    "ketuk verifikasi bila muncul)" to 30
                            lewat < 30_000 ->
                                "verifikasi/mengirim prompt... " +
                                    "${detik} detik" to 45
                            else -> {
                                val persen = minOf(
                                    85, 60 + ((lewat - 30_000) / 4_000).toInt()
                                )
                                "masih menunggu server Perchance... " +
                                    "${detik} detik (biasanya 10-60 detik)" to persen
                            }
                        }
                        onTahap(tahap.first, tahap.second)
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

        generateBerurutan(0, jumlah, prompt, negatif, resolusi)
    }

    private fun generateBerurutan(
        indeks: Int,
        jumlah: Int,
        prompt: String,
        negatif: String,
        resolusi: String
    ) {
        if (indeks >= jumlah) {
            akhiriGenerate()
            return
        }
        tampilkanStatus(
            "Gambar ${indeks + 1} dari $jumlah: verifikasi sesi Perchance...",
            10
        )
        generateViaEmbed(prompt, negatif, resolusi, { tahap, persen ->
            tampilkanStatus("Gambar ${indeks + 1} dari $jumlah: $tahap", persen)
        }) { berkas, galat ->
            if (berkas != null) {
                tambahGelembungAplikasi(null, berkas)
                simpanPesan(Pesan("aplikasi", berkas = berkas.absolutePath))
                gelembungStatus?.let { wadahChat.bringChildToFront(it) }
                gulirKeBawah()
            } else {
                val pesan = galat ?: "Generate gagal. Coba lagi."
                tambahGelembungSistem(pesan, error = true, cobaLagi = {
                    sedangGenerate = true
                    tombolKirim.isEnabled = false
                    tombolKirim.alpha = 0.5f
                    generateBerurutan(indeks, jumlah, prompt, negatif, resolusi)
                })
                simpanPesan(Pesan("sistem", teks = pesan))
                gelembungStatus?.let { wadahChat.bringChildToFront(it) }
                gulirKeBawah()
            }
            generateBerurutan(indeks + 1, jumlah, prompt, negatif, resolusi)
        }
    }

    private fun akhiriGenerate() {
        sembunyikanStatus()
        sedangGenerate = false
        tombolKirim.isEnabled = true
        tombolKirim.alpha = 1f
        gulirKeBawah()
        val tertunda = cobaLagiTertunda
        cobaLagiTertunda = null
        tertunda?.invoke()
    }

    private fun gagalGenerate(pesan: String) {
        runOnUiThread {
            tambahGelembungSistem(pesan, error = true)
            simpanPesan(Pesan("sistem", teks = pesan))
            gelembungStatus?.let { wadahChat.bringChildToFront(it) }
            gulirKeBawah()
        }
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
