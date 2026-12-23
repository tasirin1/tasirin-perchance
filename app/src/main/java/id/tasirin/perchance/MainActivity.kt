package id.tasirin.perchance

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.io.File
import java.io.FileOutputStream

/**
 * Tasirin Perchance: halaman resmi generator gambar Perchance
 * (https://perchance.org/ai-text-to-image-generator) dibuka langsung
 * di WebView layar penuh sebagai layar generate utama, atas perintah
 * owner 2026-12-23. Generate terjadi di halaman/server Perchance
 * sendiri (termasuk verifikasi/iklan bila muncul, bisa diketuk),
 * bukan generate bawaan aplikasi. Aplikasi butuh internet.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var penyegar: SwipeRefreshLayout
    private lateinit var barMuat: ProgressBar
    private var panggilanBalikBerkas: ValueCallback<Array<Uri>>? = null

    // Pemilih berkas untuk unggahan dari halaman web.
    private val pemilihBerkas = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { hasil ->
        val callback = panggilanBalikBerkas
        panggilanBalikBerkas = null
        if (callback == null) return@registerForActivityResult
        val uris = WebChromeClient.FileChooserParams.parseResult(
            hasil.resultCode, hasil.data
        )
        callback.onReceiveValue(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webview)
        penyegar = findViewById(R.id.penyegar)
        barMuat = findViewById(R.id.barMuat)
        findViewById<TextView>(R.id.tombolSegarkan).setOnClickListener {
            webView.reload()
        }

        aturWebView()
        aturPenyegar()
        aturTombolKembali()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(URL_AWAL)
        }
    }

    private fun aturWebView() {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // User agent mobile bawaan ditambah penanda aplikasi.
            userAgentString = "$userAgentString TasirinPerchance/0.5.0"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val skema = request.url.scheme?.lowercase()
                if (skema == "http" || skema == "https") return false
                // Tautan non-web (intent:, mailto:, dan sejenisnya)
                // diserahkan ke aplikasi lain bila ada.
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    true
                } catch (e: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                penyegar.isRefreshing = false
                barMuat.visibility = View.GONE
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                barMuat.progress = newProgress
                barMuat.visibility =
                    if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                panggilanBalikBerkas?.onReceiveValue(null)
                panggilanBalikBerkas = callback
                return try {
                    pemilihBerkas.launch(params.createIntent())
                    true
                } catch (e: Exception) {
                    panggilanBalikBerkas = null
                    false
                }
            }
        }

        // Jembatan untuk unduhan blob:/data: dari halaman.
        webView.addJavascriptInterface(PenyimpanBlob(), "PenyimpanBlob")
        webView.setDownloadListener(PendengarUnduhan())
    }

    private fun aturPenyegar() {
        penyegar.setOnRefreshListener { webView.reload() }
        // Tarik-untuk-segarkan hanya saat halaman sudah di paling atas,
        // supaya tidak mengganggu gulir isi halaman.
        penyegar.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }
    }

    private fun aturTombolKembali() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    /** Menangani klik unduh di halaman: http(s), blob:, dan data:. */
    private inner class PendengarUnduhan : DownloadListener {
        override fun onDownloadStart(
            url: String,
            userAgent: String,
            contentDisposition: String?,
            mimeType: String?,
            contentLength: Long
        ) {
            when {
                url.startsWith("blob:") -> unduhBlob(url, mimeType)
                url.startsWith("data:") -> simpanDataUrl(url, mimeType)
                else -> unduhHttp(url, userAgent, contentDisposition, mimeType)
            }
        }
    }

    private fun unduhHttp(
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?
    ) {
        try {
            val nama = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val permintaan = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.let {
                    addRequestHeader("Cookie", it)
                }
                setTitle(nama)
                setDescription(getString(R.string.unduhan_dimulai))
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nama)
            }
            val manajer = getSystemService(DownloadManager::class.java)
            manajer.enqueue(permintaan)
            Toast.makeText(this, R.string.unduhan_dimulai, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.unduhan_gagal, Toast.LENGTH_SHORT).show()
        }
    }

    private fun unduhBlob(url: String, mimeType: String?) {
        // Ambil isi blob lewat JavaScript lalu kirim sebagai base64
        // ke PenyimpanBlob.simpan().
        val jenis = mimeType ?: "image/png"
        val skrip = """
            (function() {
              fetch('$url').then(function(r) { return r.blob(); })
              .then(function(b) {
                var pembaca = new FileReader();
                pembaca.onloadend = function() {
                  PenyimpanBlob.simpan(pembaca.result, b.type || '$jenis');
                };
                pembaca.readAsDataURL(b);
              }).catch(function(e) { PenyimpanBlob.gagal(); });
            })();
        """.trimIndent()
        webView.evaluateJavascript(skrip, null)
    }

    private fun simpanDataUrl(url: String, mimeType: String?) {
        PenyimpanBlob().simpan(url, mimeType ?: "image/png")
    }

    /** Dipanggil dari JavaScript untuk menyimpan gambar blob/data. */
    inner class PenyimpanBlob {
        @JavascriptInterface
        fun simpan(dataUrl: String, mimeType: String) {
            try {
                val base64 = dataUrl.substringAfter(",", "")
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val ekstensi = when {
                    mimeType.contains("jpeg") || mimeType.contains("jpg") -> "jpg"
                    mimeType.contains("webp") -> "webp"
                    mimeType.contains("gif") -> "gif"
                    else -> "png"
                }
                val nama = "perchance-${System.currentTimeMillis()}.$ekstensi"
                simpanKeDownload(nama, mimeType, bytes)
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity, R.string.unduhan_selesai, Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                gagal()
            }
        }

        @JavascriptInterface
        fun gagal() {
            runOnUiThread {
                Toast.makeText(
                    this@MainActivity, R.string.unduhan_gagal, Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun simpanKeDownload(nama: String, mimeType: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nilai = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nama)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai
            ) ?: throw IllegalStateException("insert gagal")
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("stream gagal")
        } else {
            @Suppress("DEPRECATION")
            val folder = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            folder.mkdirs()
            FileOutputStream(File(folder, nama)).use { it.write(bytes) }
        }
    }

    companion object {
        private const val URL_AWAL =
            "https://perchance.org/ai-text-to-image-generator"
    }
}
