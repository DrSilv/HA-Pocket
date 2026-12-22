package de.drsilv.hapocket

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

/**
 * Willkommensbildschirm mit drei Comic-Seiten (assets/onboarding/index.html).
 * Erscheint beim Start, bis "Nicht mehr anzeigen" angehakt wurde; über "Hilfe" jederzeit wieder.
 */
class OnboardingActivity : Activity() {

    companion object {
        private const val PREFS = "hapocket"
        private const val KEY_HIDDEN = "onboarding_hidden"

        fun shouldShow(ctx: Context) = !ctx.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)

        fun start(ctx: Context) = ctx.startActivity(Intent(ctx, OnboardingActivity::class.java))

        private val isXiaomi get() = Build.MANUFACTURER.equals("Xiaomi", true) ||
            Build.BRAND.equals("Redmi", true) || Build.BRAND.equals("POCO", true)
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(0x18, 0xbc, 0xf2)
        window.navigationBarColor = Color.rgb(0x18, 0xbc, 0xf2)
        val web = WebView(this).apply {
            setBackgroundColor(Color.rgb(0x18, 0xbc, 0xf2))
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            webViewClient = object : WebViewClient() {
                // Anzeige-Prozess beendet: nur die Hilfe schließen, nicht die ganze App samt Home Assistant
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                    finish()
                    return true
                }
            }
            addJavascriptInterface(Bridge(), "Pocket")
            loadUrl("file:///android_asset/onboarding/index.html")
        }
        setContentView(web)
    }

    private inner class Bridge {
        @JavascriptInterface fun close(hide: Boolean) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_HIDDEN, hide).apply()
            runOnUiThread { finish() }
        }

        @JavascriptInterface fun hidden(): Boolean =
            getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)

        @JavascriptInterface fun language(): String = Locale.getDefault().toLanguageTag()

        @JavascriptInterface fun hasAutostart(): Boolean = isXiaomi

        @JavascriptInterface fun address(): String = "http://${wifiIp() ?: "<IP>"}:8123"

        /** Akku: bei Xiaomi die App-Info (dort "Ein/Aus" → "Keine Beschränkungen"), sonst Android-Dialog. */
        @JavascriptInterface fun openBattery() = runOnUiThread {
            val tries = mutableListOf<Intent>()
            if (isXiaomi) tries += Intent().setClassName("com.miui.securitycenter", "com.miui.appmanager.ApplicationsDetailsActivity")
                .putExtra("package_name", packageName).putExtra("package_label", "HA-Pocket")
            @Suppress("BatteryLife")
            tries += Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            tries += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            startFirst(tries)
        }

        @JavascriptInterface fun openAbout() = runOnUiThread { AboutActivity.start(this@OnboardingActivity) }

        @JavascriptInterface fun openAutostart() = runOnUiThread {
            startFirst(listOf(
                Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
            ))
        }
    }

    private fun startFirst(intents: List<Intent>) {
        for (i in intents) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
    }

    private fun wifiIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("eth")) }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address }?.hostAddress
    } catch (_: Exception) { null }
}
