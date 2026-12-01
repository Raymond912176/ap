package com.raymond.elevatorpro

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * The whole user interface is assets/index.html (shown in a WebView).
 * This class only gives it three things: HTTP requests to the device over the
 * phone's WiFi (even when that WiFi has no internet), saved settings, and sharing.
 */
class MainActivity : Activity() {

    private lateinit var web: WebView
    private val pool = Executors.newFixedThreadPool(3)

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = true
        s.setSupportZoom(false)
        web.setBackgroundColor(0xFF050C07.toInt())
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("file:///android_asset/index.html")
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }

    /** The phone's WiFi network, so requests reach the device even if mobile data is on. */
    @Suppress("DEPRECATION")
    private fun wifiNetwork(): Network? {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        for (n in cm.allNetworks) {
            val c = cm.getNetworkCapabilities(n) ?: continue
            if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return n
        }
        return null
    }

    private fun http(method: String, url: String, auth: String): String {
        val o = JSONObject()
        try {
            val u = URL(url)
            val net = wifiNetwork()
            val c = (if (net != null) net.openConnection(u) else u.openConnection()) as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = 5000
            c.readTimeout = 8000
            c.useCaches = false
            if (auth.isNotEmpty()) c.setRequestProperty("Authorization", auth)
            if (method == "POST") {
                c.doOutput = true
                c.setFixedLengthStreamingMode(0)
                c.outputStream.close()
            }
            val code = c.responseCode
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            o.put("s", code)
            o.put("b", body)
        } catch (e: Exception) {
            o.put("s", 0)
            o.put("e", e.javaClass.simpleName + ": " + (e.message ?: ""))
        }
        return o.toString()
    }

    inner class Bridge {

        @JavascriptInterface
        fun request(id: String, method: String, url: String, auth: String) {
            pool.execute {
                val r = http(method, url, auth)
                runOnUiThread {
                    web.evaluateJavascript(
                        "window.onHttp(" + JSONObject.quote(id) + "," + JSONObject.quote(r) + ")",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun status(): String {
            val o = JSONObject()
            o.put("wifi", wifiNetwork() != null)
            return o.toString()
        }

        @JavascriptInterface
        fun openWifi() {
            runOnUiThread { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        }

        @JavascriptInterface
        fun put(key: String, value: String) {
            getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString(key, value).apply()
        }

        @JavascriptInterface
        fun get(key: String): String {
            return getSharedPreferences("app", Context.MODE_PRIVATE).getString(key, "") ?: ""
        }

        @JavascriptInterface
        fun share(text: String) {
            runOnUiThread {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "text/plain"
                i.putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(i, "ارسال"))
            }
        }
    }
}
