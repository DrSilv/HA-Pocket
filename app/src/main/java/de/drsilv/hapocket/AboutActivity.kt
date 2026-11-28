package de.drsilv.hapocket

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.util.Linkify
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * „Über HA-Pocket & Lizenzen“: Version, Hinweis „inoffiziell“ und die Lizenztexte der fremden
 * Bestandteile (liegen in assets/licenses, vom Bau dorthin kopiert – siehe scripts/fetch-proot.sh).
 */
class AboutActivity : Activity() {

    companion object {
        fun start(ctx: Context) = ctx.startActivity(Intent(ctx, AboutActivity::class.java))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val de = Locale.getDefault().language == "de"
        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val bg = Color.rgb(17, 24, 39)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        fun add(text: String, size: Float, bold: Boolean = false, mono: Boolean = false, color: Int = Color.rgb(229, 231, 235)) {
            col.addView(TextView(this).apply {
                this.text = text; textSize = size; setTextColor(color)
                typeface = if (mono) Typeface.MONOSPACE else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setLineSpacing(0f, 1.15f); setTextIsSelectable(true)
                setLinkTextColor(Color.rgb(0x18, 0xbc, 0xf2))
                // nur echte Adressen verlinken (sonst werden Dateinamen wie libproot.so zu Links)
                Linkify.addLinks(this, java.util.regex.Pattern.compile("https?://[^\\s)|,]+"), null)
                setPadding(0, 0, 0, (14 * dp).toInt())
            })
        }

        add("HA-Pocket ${AppUpdater.installedName(this)}", 24f, bold = true, color = Color.WHITE)
        add(
            if (de) "Inoffizielles Community-Projekt. HA-Pocket steht in keiner Verbindung zu Home Assistant, " +
                "Nabu Casa oder der Open Home Foundation und wird von ihnen weder unterstützt noch geprüft. " +
                "„Home Assistant“ ist eine Marke ihres jeweiligen Inhabers."
            else "Unofficial community project. HA-Pocket is not affiliated with, endorsed by or sponsored by " +
                "Home Assistant, Nabu Casa or the Open Home Foundation. “Home Assistant” is a trademark of its respective owner.",
            16f,
        )
        add(
            if (de) "Quelltext, Hilfe und Fehler melden: https://github.com/DrSilv/HA-Pocket\n" +
                "HA-Pocket sammelt keine Daten und sendet nichts an uns."
            else "Source code, help and bug reports: https://github.com/DrSilv/HA-Pocket\n" +
                "HA-Pocket collects no data and sends nothing to us.",
            15f,
        )
        add(if (de) "Lizenzen" else "Licenses", 20f, bold = true, color = Color.WHITE)
        add(
            if (de) "HA-Pocket steht unter der Apache-Lizenz 2.0. Die App enthält Programme anderer, " +
                "unter anderem proot (GPL-2.0) und talloc (LGPL-3.0). Einzelheiten und wo es deren Quelltext gibt:"
            else "HA-Pocket is licensed under the Apache License 2.0. The app contains software by others, " +
                "including proot (GPL-2.0) and talloc (LGPL-3.0). Details and where to get their source code:",
            15f,
        )
        for (name in listOf("THIRD-PARTY-NOTICES.md", "proot-versions.txt", "NOTICE.txt", "LICENSE.txt", "firmware-LICENSE.txt")) {
            val text = try { assets.open("licenses/$name").use { it.readBytes().toString(Charsets.UTF_8) } } catch (_: Exception) { continue }
            add(name, 14f, bold = true, color = Color.rgb(0x18, 0xbc, 0xf2))
            add(text.trim(), 11f, mono = true, color = Color.rgb(209, 213, 219))
        }

        // Fester Knopf oben, damit man ohne Zurück-Geste wieder herauskommt
        val back = android.widget.Button(this).apply {
            text = if (de) "←  Zurück" else "←  Back"
            isAllCaps = false; textSize = 16f
            setOnClickListener { finish() }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            fitsSystemWindows = true
            addView(back, LinearLayout.LayoutParams(-2, -2).apply { setMargins(pad / 2, pad / 2, 0, 0) })
            addView(ScrollView(this@AboutActivity).apply { addView(col) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)
    }
}
