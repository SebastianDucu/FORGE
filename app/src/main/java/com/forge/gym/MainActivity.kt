package com.forge.gym

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.widget.FrameLayout
import androidx.health.connect.client.PermissionController
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import org.json.JSONObject
import java.io.File

/**
 * FORGE: contenedor nativo de la app web (assets/www).
 * La lógica de la app vive en JavaScript; esta actividad le da acceso a funciones del teléfono
 * a través de NativeBridge (window.ForgeNative).
 */
class MainActivity : AppCompatActivity() {
    lateinit var web: WebView
    private var pendingOpen = ""

    fun takePendingOpen(): String {
        val p = pendingOpen
        pendingOpen = ""
        return p
    }
    lateinit var health: HealthHelper
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            fileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            fileCallback = null
        }

    // Foto del plato: abre la cámara y guarda la imagen en la caché de la app
    private var photoUri: Uri? = null
    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val u = photoUri
            fileCallback?.onReceiveValue(if (ok && u != null) arrayOf(u) else null)
            fileCallback = null
        }

    val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            callJs("FORGE_onPermission", JSONObject().put("type", "notifications").put("granted", ok).toString())
        }

    val activityPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) StepCounter.start(this)
            callJs("FORGE_onPermission", JSONObject().put("type", "activity").put("granted", ok).toString())
        }

    val healthPermission =
        registerForActivityResult(
            PermissionController.createRequestPermissionResultContract(),
        ) { granted ->
            callJs("FORGE_onPermission", JSONObject().put("type", "health").put("granted", granted.contains(HealthHelper.STEPS)).toString())
        }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0B1120")
        window.navigationBarColor = Color.parseColor("#0B1120")
        Reminders.createChannels(this)
        Updater.scheduleDaily(this)
        pendingOpen = intent?.getStringExtra("open") ?: ""
        // Pantalla completa de borde a borde (obligatorio en Android 15): dejamos espacio para las barras del sistema
        WindowCompat.setDecorFitsSystemWindows(window, false)
        health = HealthHelper(this)

        val loader =
            WebViewAssetLoader
                .Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
                .build()

        web =
            WebView(this).apply {
                setBackgroundColor(Color.parseColor("#0B1120"))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
            // Respeta el tamaño de letra del sistema, con un tope para que el diseño no se rompa
            settings.textZoom = (minOf(resources.configuration.fontScale, 1.3f) * 100).toInt()
                addJavascriptInterface(NativeBridge(this@MainActivity), "ForgeNative")
                webViewClient =
                    object : WebViewClientCompat() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? = loader.shouldInterceptRequest(request.url)

                        // Los enlaces externos (videos de YouTube, políticas) se abren fuera de la app
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            if (request.url.host == "appassets.androidplatform.net") return false
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                            return true
                        }
                    }
                webChromeClient =
                    object : WebChromeClient() {
                        override fun onShowFileChooser(
                            view: WebView,
                            callback: ValueCallback<Array<Uri>>,
                            params: FileChooserParams,
                        ): Boolean {
                            fileCallback?.onReceiveValue(null)
                            fileCallback = callback
                            if (params.isCaptureEnabled) {
                                val dir = File(cacheDir, "photos").apply { mkdirs() }
                                dir.listFiles()?.forEach { it.delete() }
                                val f = File(dir, "comida-" + System.currentTimeMillis() + ".jpg")
                                val u = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f)
                                photoUri = u
                                try {
                                    takePhoto.launch(u)
                                } catch (_: Exception) {
                                    pickImage.launch("image/*")
                                }
                            } else {
                                pickImage.launch("image/*")
                            }
                            return true
                        }
                    }
            }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0B1120")) }
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)
        WindowInsetsControllerCompat(window, root).isAppearanceLightStatusBars = false
        WindowInsetsControllerCompat(window, root).isAppearanceLightNavigationBars = false
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
                )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState)
        } else {
            web.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    web.evaluateJavascript("window.FORGE_back?FORGE_back():'exit'") { r ->
                        if (r == "\"exit\"" || r == "null") finish()
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        StepCounter.start(this)
        callJs("FORGE_onResume", "{}")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val o = intent.getStringExtra("open") ?: ""
        if (o.isNotEmpty()) callJs("FORGE_onOpen", JSONObject().put("open", o).toString())
    }

    override fun onPause() {
        super.onPause()
        StepCounter.stop(this)
    }

    fun hasPermission(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            callJs("FORGE_onPermission", JSONObject().put("type", "notifications").put("granted", true).toString())
        }
    }

    fun requestActivity() {
        if (Build.VERSION.SDK_INT >= 29 && !hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)) {
            activityPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        } else {
            callJs("FORGE_onPermission", JSONObject().put("type", "activity").put("granted", true).toString())
        }
    }

    /** Llama a una función global de JavaScript con un texto JSON como argumento. */
    fun callJs(
        fn: String,
        json: String,
    ) {
        runOnUiThread {
            if (::web.isInitialized) {
                web.evaluateJavascript("window.$fn&&$fn(${JSONObject.quote(json)})", null)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }
}
