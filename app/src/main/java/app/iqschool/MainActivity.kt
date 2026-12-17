package app.iqschool

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

private const val HOST = "philipp47134.github.io"
private const val URL = "https://philipp47134.github.io/schulapp-web/"

/** Die Seite ruft window.IQ.setPlan(json) auf, damit Erinnerungen und Widget den Plan kennen. */
class Bruecke(private val ctx: Context) {
    @JavascriptInterface
    fun setPlan(json: String) {
        Planer.speichern(ctx, json)
        Planer.neuPlanen(ctx)
        Widgets.alle(ctx)
    }

    @JavascriptInterface
    fun version(): String = "1"
}

class MainActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#121920")
        window.navigationBarColor = Color.parseColor("#121920")

        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#121920"))
        setContentView(web)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false

        web.addJavascriptInterface(Bruecke(applicationContext), "IQ")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == HOST) return false
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
                return true
            }
        }

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(URL)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        Widgets.alle(applicationContext)
    }

    override fun onPause() {
        // Vor dem Verlassen noch einmal den aktuellen Plan an Erinnerungen und Widget geben
        web.evaluateJavascript("if(window.iqAndroidSenden)iqAndroidSenden()", null)
        web.onPause()
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
