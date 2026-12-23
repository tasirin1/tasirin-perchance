package id.tasirin.perchance

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Aplikasi native Tasirin Perchance.
 *
 * Tampilan sepenuhnya milik aplikasi. Di belakang layar aplikasi
 * memanggil API gambar Perchance langsung:
 *   POST https://image-generation.perchance.org/api/generate
 *        ?userKey=<key>&requestId=<id>&adAccessCode=
 * dengan body JSON {prompt, negativePrompt, seed, resolution,
 * guidanceScale, channel, subChannel, userKey, adAccessCode, requestId}.
 * Respons sukses memuat imageDownloadUrl untuk mengunduh gambar.
 *
 * userKey hanya diberikan ke sesi browser yang lolos verifikasi
 * Cloudflare, jadi aplikasi mengambilnya lewat WebView tersembunyi
 * yang membuka endpoint verifyUser, lalu menyimpan key itu lokal.
 * Cookie hasil verifikasi ikut dikirim pada permintaan native supaya
 * Cloudflare mengenali sesi yang sama. Bila verifikasi butuh sentuhan
 * pengguna (checkbox Turnstile), WebView ditampilkan sebentar.
 */
class MainActivity : AppCompatActivity() {

    private data class Gaya(val nama: String, val templat: String)
    private data class ItemHasil(
        var status: String, // "loading", "selesai", "gagal"
        var bitmap: Bitmap? = null,
        var berkas: File? = null,
        var pesan: String = ""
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

    private lateinit var promptEl: EditText
    private lateinit var negatifEl: EditText
    private lateinit var gayaEl: Spinner
    private lateinit var bentukEl: Spinner
    private lateinit var jumlahEl: Spinner
    private lateinit var tombolGenerate: Button
    private lateinit var statusEl: TextView
    private lateinit var gridHasil: GridView
    private lateinit var gridRiwayat: GridView
    private lateinit var webVerifikasi: WebView
    private lateinit var tombolTutupVerifikasi: Button

    private val hasil = mutableListOf<ItemHasil>()
    private val riwayat = mutableListOf<File>()
    private val pelaksana = Executors.newSingleThreadExecutor()
    private val penangan = Handler(Looper.getMainLooper())
    private var sedangGenerate = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        promptEl = findViewById(R.id.prompt)
        negatifEl = findViewById(R.id.promptNegatif)
        gayaEl = findViewById(R.id.gaya)
        bentukEl = findViewById(R.id.bentuk)
        jumlahEl = findViewById(R.id.jumlah)
        tombolGenerate = findViewById(R.id.tombolGenerate)
        statusEl = findViewById(R.id.status)
        gridHasil = findViewById(R.id.gridHasil)
        gridRiwayat = findViewById(R.id.gridRiwayat)
        webVerifikasi = findViewById(R.id.webVerifikasi)
        tombolTutupVerifikasi = findViewById(R.id.tombolTutupVerifikasi)

        gayaEl.adapter = adapterSpinner(daftarGaya.map { it.nama })
        gayaEl.setSelection(1) // Painted Anime
        bentukEl.adapter = adapterSpinner(daftarBentuk.map { it.first })
        jumlahEl.adapter = adapterSpinner(listOf("1", "2", "3", "4"))

        gridHasil.adapter = AdapterHasil()
        gridRiwayat.adapter = AdapterRiwayat()
        gridHasil.setOnItemClickListener { _, _, posisi, _ ->
            val item = hasil.getOrNull(posisi) ?: return@setOnItemClickListener
            if (item.status == "selesai" && item.berkas != null) tampilkanBesar(item.berkas!!)
        }
        gridRiwayat.setOnItemClickListener { _, _, posisi, _ ->
            riwayat.getOrNull(posisi)?.let { tampilkanBesar(it) }
        }

        siapkanWebVerifikasi()
        tombolTutupVerifikasi.setOnClickListener { sembunyikanVerifikasi() }
        tombolGenerate.setOnClickListener { mulaiGenerate() }

        // Pulihkan prompt terakhir.
        val prefs = getSharedPreferences("perchance", Context.MODE_PRIVATE)
        promptEl.setText(prefs.getString("promptTerakhir", ""))
        muatRiwayat()
    }

    private fun adapterSpinner(isi: List<String>): ArrayAdapter<String> {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, isi)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return adapter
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
        statusEl.text = "Verifikasi sekali ya sayang: selesaikan pemeriksaan di layar ini, sesudah itu generate jalan sendiri."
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
        statusEl.text = "Menyiapkan sesi Perchance..."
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
                        statusEl.text = "Perchance lagi membatasi permintaan (too many requests). Tunggu sebentar lalu coba lagi."
                        selesai(null)
                    }
                    System.currentTimeMillis() - mulai > 90_000 -> {
                        sembunyikanVerifikasi()
                        statusEl.text = "Verifikasi Perchance tidak selesai dalam 90 detik. Coba lagi; bila muncul checkbox, ketuk checkbox-nya."
                        selesai(null)
                    }
                    else -> {
                        // Beri waktu verifikasi otomatis; bila belum lolos
                        // juga, tampilkan supaya pengguna bisa mengetuk.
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

    private fun mulaiGenerate() {
        if (sedangGenerate) return
        val promptMentah = promptEl.text.toString().trim()
        if (promptMentah.isEmpty()) {
            Toast.makeText(this, "Tulis prompt dulu ya sayang", Toast.LENGTH_SHORT).show()
            return
        }
        val negatif = negatifEl.text.toString().trim()
        val gaya = daftarGaya[gayaEl.selectedItemPosition]
        val prompt = gaya.templat.replace("{prompt}", promptMentah)
        val resolusi = daftarBentuk[bentukEl.selectedItemPosition].second
        val jumlah = jumlahEl.selectedItemPosition + 1

        getSharedPreferences("perchance", Context.MODE_PRIVATE)
            .edit().putString("promptTerakhir", promptMentah).apply()

        sedangGenerate = true
        tombolGenerate.isEnabled = false
        hasil.clear()
        repeat(jumlah) { hasil.add(ItemHasil("loading")) }
        segarkanGridHasil()
        statusEl.text = "Generate $jumlah gambar... biasanya 10-30 detik per gambar."

        ambilUserKey(paksa = false) { keyAwal ->
            if (keyAwal == null) {
                akhiriGenerate()
                return@ambilUserKey
            }
            pelaksana.execute {
                var key: String = keyAwal
                for (i in 0 until jumlah) {
                    var percobaan = 0
                    var beres = false
                    while (!beres && percobaan < 2) {
                        percobaan++
                        try {
                            val berkas = generateSatu(key, prompt, negatif, resolusi)
                            val bitmap = BitmapFactory.decodeFile(berkas.absolutePath)
                            runOnUiThread {
                                hasil[i] = ItemHasil("selesai", bitmap, berkas)
                                segarkanGridHasil()
                                statusEl.text = "Gambar ${i + 1} dari $jumlah selesai."
                            }
                            beres = true
                        } catch (e: KeyKedaluwarsa) {
                            // userKey kedaluwarsa: ambil ulang lalu ulangi sekali.
                            if (percobaan >= 2) {
                                gagalItem(i, "userKey Perchance kedaluwarsa dan verifikasi ulang gagal. Coba lagi sebentar lagi.")
                                beres = true
                            } else {
                                val keyBaru = ambilUserKeySinkron()
                                if (keyBaru == null) {
                                    gagalItem(i, "userKey kedaluwarsa, verifikasi ulang tidak selesai.")
                                    beres = true
                                } else {
                                    key = keyBaru
                                }
                            }
                        } catch (e: Exception) {
                            gagalItem(i, pesanGalat(e))
                            beres = true
                        }
                    }
                }
                runOnUiThread {
                    statusEl.text = "Selesai. Ketuk gambar untuk simpan atau bagikan."
                    muatRiwayat()
                    akhiriGenerate()
                }
            }
        }
    }

    private fun akhiriGenerate() {
        sedangGenerate = false
        tombolGenerate.isEnabled = true
    }

    private fun gagalItem(indeks: Int, pesan: String) {
        runOnUiThread {
            hasil[indeks] = ItemHasil("gagal", pesan = pesan)
            segarkanGridHasil()
            statusEl.text = pesan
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
        resolusi: String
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
        val (kodeGambar, bytes) = permintaanHttpBytes(urlGambar)
        if (kodeGambar != 200 || bytes.isEmpty()) {
            throw Exception("Unduh gambar gagal (HTTP $kodeGambar).")
        }
        val ekstensi = json.optString("fileExtension", "jpeg").ifBlank { "jpeg" }
        val folder = File(filesDir, "riwayat").apply { mkdirs() }
        val berkas = File(folder, "perchance-${System.currentTimeMillis()}-${Random.nextInt(100000)}.$ekstensi")
        berkas.writeBytes(bytes)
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
        // Cookie verifikasi Cloudflare dari WebView, supaya sesi native
        // dikenali sebagai sesi browser yang sama.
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

    // ---------- Tampilan hasil & riwayat ----------

    private fun segarkanGridHasil() {
        (gridHasil.adapter as BaseAdapter).notifyDataSetChanged()
        aturTinggiGrid(gridHasil, hasil.size, 2)
    }

    private fun muatRiwayat() {
        val folder = File(filesDir, "riwayat")
        val berkas = folder.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.take(30)
            ?: emptyList()
        riwayat.clear()
        riwayat.addAll(berkas)
        (gridRiwayat.adapter as BaseAdapter).notifyDataSetChanged()
        aturTinggiGrid(gridRiwayat, riwayat.size, 3)
    }

    /** GridView di dalam ScrollView: hitung tinggi dari jumlah baris. */
    private fun aturTinggiGrid(grid: GridView, jumlahItem: Int, kolom: Int) {
        val lebarLayar = resources.displayMetrics.widthPixels
        val padding = (32 * resources.displayMetrics.density).roundToInt()
        val jarak = (8 * resources.displayMetrics.density).roundToInt()
        val lebarSel = (lebarLayar - padding - jarak * (kolom - 1)) / kolom
        val baris = if (jumlahItem == 0) 0 else (jumlahItem + kolom - 1) / kolom
        val tinggi = if (baris == 0) 0 else baris * lebarSel + (baris - 1) * jarak
        grid.layoutParams = grid.layoutParams.apply { height = tinggi }
        grid.requestLayout()
    }

    private inner class AdapterHasil : BaseAdapter() {
        override fun getCount() = hasil.size
        override fun getItem(posisi: Int) = hasil[posisi]
        override fun getItemId(posisi: Int) = posisi.toLong()
        override fun getView(posisi: Int, tampilanLama: View?, induk: ViewGroup): View {
            val item = hasil[posisi]
            val lebarSel = (induk.width - (8 * resources.displayMetrics.density).roundToInt()) / 2
            return when (item.status) {
                "selesai" -> ImageView(this@MainActivity).apply {
                    layoutParams = android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        if (lebarSel > 0) lebarSel else 300
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(item.bitmap)
                }
                "gagal" -> TextView(this@MainActivity).apply {
                    layoutParams = android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        if (lebarSel > 0) lebarSel else 300
                    )
                    setBackgroundColor(Color.parseColor("#374151"))
                    setTextColor(Color.parseColor("#FCA5A5"))
                    setPadding(16, 16, 16, 16)
                    text = "Gagal\n${item.pesan}"
                }
                else -> ProgressBar(this@MainActivity).apply {
                    layoutParams = android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        if (lebarSel > 0) lebarSel else 300
                    )
                    setBackgroundColor(Color.parseColor("#1F2937"))
                }
            }
        }
    }

    private inner class AdapterRiwayat : BaseAdapter() {
        override fun getCount() = riwayat.size
        override fun getItem(posisi: Int) = riwayat[posisi]
        override fun getItemId(posisi: Int) = posisi.toLong()
        override fun getView(posisi: Int, tampilanLama: View?, induk: ViewGroup): View {
            val gambar = (tampilanLama as? ImageView) ?: ImageView(this@MainActivity)
            val lebarSel = (induk.width - (16 * resources.displayMetrics.density).roundToInt()) / 3
            gambar.layoutParams = android.widget.AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (lebarSel > 0) lebarSel else 200
            )
            gambar.scaleType = ImageView.ScaleType.CENTER_CROP
            gambar.setImageBitmap(BitmapFactory.decodeFile(riwayat[posisi].absolutePath))
            return gambar
        }
    }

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
