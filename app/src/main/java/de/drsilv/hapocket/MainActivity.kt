package de.drsilv.hapocket

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Ein Bildschirm: oben Status + Knöpfe, darunter entweder das Protokoll oder Home Assistant selbst. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var web: WebView
    private lateinit var toggle: Button
    private lateinit var diagBtn: Button
    private var showingWeb = false

    private val logListener: (String) -> Unit = { line ->
        logView.append(line + "\n")
        if (logView.lineCount > 600) logView.text = AppLog.snapshot().joinToString("\n", postfix = "\n")
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }
    private val statusListener: (String) -> Unit = { s ->
        status.text = s
        if (s == St.RUNNING && !showingWeb) showWeb(true)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLog.init(this)

        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(17, 24, 39)) }

        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f; setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (4 * dp).toInt())
            text = AppLog.status
        }
        root.addView(status)

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding((6 * dp).toInt(), 0, (6 * dp).toInt(), 0) }
        fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; textSize = 13f
            setOnClickListener { onClick() }
            bar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        holdToTrigger(btn("Start") {}, "Start") { startWithCheck() }
        tr("Stopp", "Stop").let { l -> holdToTrigger(btn(l) {}, l) { HaService.stop(this) } }
        toggle = btn(tr("Oberfläche", "Interface")) {
            // Auf ESPHome/Zigbee führt der Knopf zurück zu Home Assistant, sonst Oberfläche ↔ Protokoll
            if (showingWeb && loadedSite != null && loadedSite != haUrl) showWeb(true, haUrl) else showWeb(!showingWeb)
        }
        btn(tr("Akku", "Battery")) { askBatteryExemption(force = true) }
        btn("ESP") { askFlashEsp() }
        btn("Zigbee") {
            if (Zigbee.enabled(Paths(this))) showWeb(true, zigbeeUrl)
            else { showWeb(false); AppLog.i("Zigbee ist noch nicht eingerichtet – zuerst über „ESP“ einen ESP32-C6 flashen") }
        }.setOnLongClickListener { askMqtt(); true }
        panelBtn = btn("Panel") { setPanel(true) }
        btn(tr("Hilfe", "Help")) { OnboardingActivity.start(this) }
        root.addView(bar)
        topViews = listOf(status, bar)

        val content = FrameLayout(this)
        logView = TextView(this).apply {
            setTextColor(Color.rgb(209, 213, 219)); typeface = Typeface.MONOSPACE; textSize = 10f
            setTextIsSelectable(true); setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
            text = AppLog.snapshot().joinToString("\n", postfix = "\n")
        }
        logScroll = ScrollView(this).apply { addView(logView) }
        web = buildWeb()
        content.addView(logScroll, FrameLayout.LayoutParams(-1, -1))
        content.addView(web, FrameLayout.LayoutParams(-1, -1))
        waitView = TextView(this).apply {
            textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(0x18, 0xbc, 0xf2))
            setPadding((24 * dp).toInt(), 0, (24 * dp).toInt(), 0)
            visibility = View.GONE
        }
        content.addView(waitView, FrameLayout.LayoutParams(-1, -1))
        // Über dem Protokoll: Diagnose für einen Fehlerbericht teilen
        diagBtn = Button(this).apply {
            text = tr("Diagnose teilen", "Share diagnostics"); isAllCaps = false; textSize = 13f; alpha = 0.9f
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle(tr("Diagnose teilen", "Share diagnostics"))
                    .setMessage(tr("Erstellt eine Textdatei mit Geräte-Infos und dem Protokoll – für einen Fehlerbericht auf GitHub. " +
                        "IP- und MAC-Adressen, Zigbee-Kennungen und E-Mail-Adressen werden unkenntlich gemacht; " +
                        "bitte trotzdem kurz drüberschauen.\n\nDer Text liegt danach auch in der Zwischenablage. Verschickt wird nichts von selbst.",
                        "Creates a text file with device info and the log – for a bug report on GitHub. " +
                        "IP and MAC addresses, Zigbee IDs and e-mail addresses are masked; " +
                        "please still have a quick look.\n\nThe text is also copied to the clipboard. Nothing is sent automatically."))
                    .setPositiveButton(tr("Erstellen", "Create")) { _, _ ->
                        try { Diagnose.share(this@MainActivity) } catch (e: Exception) { AppLog.e("Diagnose fehlgeschlagen", e) }
                    }
                    .setNegativeButton(tr("Abbrechen", "Cancel"), null)
                    .show()
            }
        }
        content.addView(diagBtn, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, (6 * dp).toInt(), (14 * dp).toInt(), 0)
        })
        // Knopf rechts unten: Panel (Vollbild) verlassen. Dunkler Kreis mit Symbol, auf jedem Hintergrund sichtbar.
        panelExit = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_panel_exit)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.argb(170, 17, 24, 39)); setStroke((1 * dp).toInt(), Color.argb(120, 255, 255, 255))
            }
            elevation = 8 * dp
            visibility = View.GONE
            contentDescription = tr("Vollbild beenden", "Exit full screen")
            setOnClickListener { setPanel(false) }
        }
        content.addView(panelExit, FrameLayout.LayoutParams((48 * dp).toInt(), (48 * dp).toInt(), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, (16 * dp).toInt(), (16 * dp).toInt())
        })
        // Standby: schwarze Fläche über allem, wahlweise mit stark gedimmter Uhr und Infos. Antippen weckt.
        standbyClock = TextView(this).apply {
            textSize = 96f; setTextColor(Color.rgb(96, 96, 96)); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        }
        standbyDate = TextView(this).apply { textSize = 22f; setTextColor(Color.rgb(80, 80, 80)); gravity = Gravity.CENTER }
        standbyInfo = TextView(this).apply {
            textSize = 20f; setTextColor(Color.rgb(72, 72, 72)); gravity = Gravity.CENTER
            setLineSpacing(6 * dp, 1f); setPadding(0, (28 * dp).toInt(), 0, 0)
        }
        standbyBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(standbyClock); addView(standbyDate); addView(standbyInfo)
        }
        standbyView = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK); visibility = View.GONE; elevation = 16 * dp
            isClickable = true; contentDescription = tr("Standby – antippen zum Aufwecken", "Standby – tap to wake")
            addView(standbyBox, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { setStandby(false) }
        }
        content.addView(standbyView, FrameLayout.LayoutParams(-1, -1))
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        Screen.attach(this)
        // Baut Android die Ansicht neu auf (z. B. andere Schriftgröße oder Sprache), gilt der Standby aus der alten
        // Ansicht noch, seine schwarze Fläche aber nicht: das Bild bliebe dunkel und Antippen würde nicht wecken.
        val inStandby = Screen.standby && savedInstanceState != null
        Screen.standby = false
        if (Screen.panelMode(this)) setPanel(true, save = false)
        if (inStandby) setStandby(true)

        WebView.setWebContentsDebuggingEnabled(true) // erlaubt Diagnose per Chrome/adb
        // Beim Öffnen direkt starten (z. B. nach Update oder "Beenden erzwingen"), außer der Nutzer hat gestoppt
        // Vor der ersten Einrichtung: Speicher, RAM und WLAN prüfen und ggf. erst nachfragen
        if (!HaService.running && AppLog.status != St.STOPPED) startWithCheck()
        // Willkommensbildschirm erklärt Akku & Autostart selbst; ohne ihn direkt nach der Akku-Ausnahme fragen
        if (savedInstanceState == null && OnboardingActivity.shouldShow(this)) OnboardingActivity.start(this)
        else askBatteryExemption(force = false)
        askBluetooth()
        if (WakeWord.enabled(this) && !WakeWord.hasMic(this)) askMic() else askCamera()   // nacheinander, nicht gleichzeitig
        offerAppUpdate(fromNotification = intent?.getBooleanExtra("app_update", false) == true)
    }

    /** Die Ansicht für Home Assistant (und Zigbee2MQTT/ESPHome). */
    @SuppressLint("SetJavaScriptEnabled")
    private fun buildWeb(): WebView {
        return WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            visibility = View.GONE
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(v: WebView, req: WebResourceRequest, err: WebResourceError) {
                    // Home Assistant (noch) nicht erreichbar: statt der Android-Fehlerseite den Warte-Hinweis
                    // zeigen; die Prüfung in [haCheck] lädt neu, sobald es wieder antwortet.
                    if (!req.isForMainFrame) return
                    if (onOtherSite()) siteDown() else setHaReady(false)
                }
                override fun onPageFinished(v: WebView, url: String?) {
                    // Zuletzt offene HA-Seite merken (z. B. ein Dashboard), damit ein Neuladen dorthin zurückführt
                    if (url != null && url.startsWith(haUrl) && haReady) lastHaPage = url
                    applyHaChrome()
                }
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                    rebuildWeb(v, d.didCrash())
                    return true   // sonst beendet Android die ganze App samt Home Assistant
                }
            }
            // Anmeldungen (z. B. OneDrive) öffnet Home Assistant in einem neuen Fenster
            settings.setSupportMultipleWindows(true)
            settings.javaScriptCanOpenWindowsAutomatically = true
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                    val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                    transport.webView = openPopup()
                    resultMsg.sendToTarget()
                    return true
                }
            }
        }
    }

    private var webCrashes = 0
    private var lastWebCrash = 0L

    /**
     * Android hat den Anzeige-Prozess der WebView beendet (Absturz oder zu wenig Arbeitsspeicher). Die alte
     * Ansicht ist damit unbrauchbar: durch eine neue ersetzen und dieselbe Seite laden. Home Assistant läuft weiter.
     */
    private fun rebuildWeb(dead: WebView, crashed: Boolean) {
        if (dead !== web) return
        AppLog.i("Anzeige ${if (crashed) "abgestürzt" else "von Android beendet (wenig Arbeitsspeicher)"} – wird neu geladen, Home Assistant läuft weiter")
        dead.removeCallbacks(haCheck)
        val parent = dead.parent as? android.view.ViewGroup
        val index = parent?.indexOfChild(dead) ?: 0
        parent?.removeView(dead)
        dead.destroy()
        web = buildWeb()
        parent?.addView(web, index, FrameLayout.LayoutParams(-1, -1))
        val site = loadedSite ?: haUrl
        loadedSite = null
        haReady = false   // die nächste Prüfung lädt die zuletzt offene Seite
        // Stirbt sie gleich wieder, langsamer werden statt im Kreis zu laden
        val now = android.os.SystemClock.elapsedRealtime()
        webCrashes = if (now - lastWebCrash < 60_000) webCrashes + 1 else 0
        lastWebCrash = now
        val again = web
        ui.postDelayed({
            if (web !== again || isDestroyed) return@postDelayed
            showWeb(showingWeb, site)
            if (checking) { web.removeCallbacks(haCheck); web.post(haCheck) }
        }, if (webCrashes == 0) 300L else minOf(webCrashes, 6) * 10_000L)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("app_update", false) == true) offerAppUpdate(fromNotification = true)
    }

    /**
     * Starten – beim ersten Mal (Home Assistant noch nicht eingerichtet) vorher prüfen, ob das Gerät
     * passt. Gibt es Bedenken, erklärt ein Dialog sie; „Trotzdem einrichten“ startet dennoch.
     */
    private fun startWithCheck() {
        val paths = Paths(this)
        if (paths.installedMarker.exists() || paths.stateFile.exists()) { HaService.start(this); return }
        val problems = Requirements.problems(this, paths)
        if (problems.isEmpty()) { HaService.start(this); return }
        AppLog.i("Vor der Einrichtung: " + problems.joinToString(" | "))
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Bevor es losgeht", "Before you start"))
            .setMessage(problems.joinToString("\n\n") { "• $it" })
            .setPositiveButton(tr("Trotzdem einrichten", "Set up anyway")) { _, _ -> HaService.start(this) }
            .setNegativeButton(tr("Abbrechen", "Cancel")) { _, _ -> AppLog.setStatus(tr("Bereit – Einrichtung noch nicht gestartet", "Ready – setup not started yet")) }
            .setCancelable(false)
            .show()
    }

    private var appUpdatePending = false

    /**
     * Update laden und installieren. Fehlt die Android-Erlaubnis „Unbekannte Apps installieren“, erst
     * deren Seite öffnen – nach der Rückkehr geht es in [onResume] von selbst weiter.
     */
    private fun startAppUpdate() {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            appUpdatePending = true
            android.widget.Toast.makeText(this, tr("Bitte „Unbekannte Apps installieren“ für HA-Pocket erlauben – danach geht es von selbst weiter.", "Please allow “Install unknown apps” for HA-Pocket – it continues by itself afterwards."), android.widget.Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (e: Exception) { AppLog.e("Einstellung konnte nicht geöffnet werden", e) }
            return
        }
        appUpdatePending = false
        showWeb(false) // Protokoll zeigen, dort steht der Fortschritt
        AppUpdater.downloadAndInstall(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        if (appUpdatePending && (android.os.Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls())) startAppUpdate()
        updateClock()
    }

    /** Neue App-Version? Kurz nachfragen (im Hintergrund prüfen, Dialog nur wenn wirklich neuer). */
    private fun offerAppUpdate(fromNotification: Boolean) {
        if (fromNotification && AppUpdater.confirm(applicationContext)) return   // schon geladen, nur noch bestätigen
        val app = applicationContext
        Thread({
            val avail = AppUpdater.check(app)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (!avail) {
                    if (fromNotification) AppLog.i(AppUpdater.lastError ?: tr("App ist aktuell", "App is up to date"))
                    return@runOnUiThread
                }
                android.app.AlertDialog.Builder(this)
                    .setTitle(tr("Neue Version von HA-Pocket", "New version of HA-Pocket"))
                    .setMessage(tr("Installiert: ${AppUpdater.installedName(app)}\nNeu: ${AppUpdater.latestName}\n\n" +
                        "Home Assistant und deine Einstellungen bleiben erhalten. Android fragt gleich noch einmal nach.",
                        "Installed: ${AppUpdater.installedName(app)}\nNew: ${AppUpdater.latestName}\n\n" +
                        "Home Assistant and your settings are kept. Android will ask once more."))
                    .setPositiveButton(tr("Aktualisieren", "Update")) { _, _ -> startAppUpdate() }
                    .setNegativeButton(tr("Später", "Later"), null)
                    .show()
            }
        }, "app-update-check").start()
    }

    /**
     * Zweites Fenster über der Oberfläche (Anmeldung bei OneDrive & Co.). Die Seite kann sich selbst
     * schließen (window.close), sonst hilft der Knopf „Schließen“ oder die Zurück-Taste.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun openPopup(): WebView {
        val dp = resources.displayMetrics.density
        val dialog = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val popup = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(v: WebView, d: android.webkit.RenderProcessGoneDetail): Boolean {
                    dialog.dismiss()
                    return true
                }
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCloseWindow(window: WebView) { dialog.dismiss() }
            }
        }
        val close = Button(this).apply { text = tr("Schließen", "Close"); setOnClickListener { dialog.dismiss() } }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(17, 24, 39))
            addView(close, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; setMargins(0, (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt()) })
            addView(popup, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        dialog.setContentView(box)
        dialog.setOnDismissListener { box.removeView(popup); popup.destroy() }
        dialog.show()
        return popup
    }

    /** Android 12+: Bluetooth zum ESP braucht die Erlaubnis „Geräte in der Nähe“. */
    // --- Animation zum Weckwort ------------------------------------------------------------------
    private var wakeView: FrameLayout? = null
    private val hideWake = Runnable { hideWakeAnimation() }

    /** Zeigt die Animation über allem (auch über dem Standby) und blendet sie nach [ms] wieder aus. Antippen schließt sie. */
    fun showWakeAnimation(ms: Long = 6000) {
        val style = WakeWord.animation(this)
        if (style == "none" || !::standbyView.isInitialized) return
        if (wakeView != null) {   // läuft schon (Frage → Antwort): nur die Zeit verlängern
            ui.removeCallbacks(hideWake); ui.postDelayed(hideWake, ms)
            return
        }
        val dp = resources.displayMetrics.density
        val box = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK); elevation = 24 * dp; isClickable = true; alpha = 0f
            addView(WakeAnimation.build(this@MainActivity, style), FrameLayout.LayoutParams(-1, -1))
            // Unten: was verstanden wurde (klein, grau) und die Antwort (weiß)
            val texts = android.widget.LinearLayout(this@MainActivity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding((32 * dp).toInt(), 0, (32 * dp).toInt(), (36 * dp).toInt())
            }
            fun line(size: Float, color: Int, lines: Int) = TextView(this@MainActivity).apply {
                textSize = size; setTextColor(color); gravity = android.view.Gravity.CENTER
                maxLines = lines; ellipsize = android.text.TextUtils.TruncateAt.END
                setShadowLayer(8 * dp, 0f, 0f, Color.BLACK)
            }
            wakeHeard = line(17f, Color.argb(190, 200, 215, 230), 2).also { texts.addView(it) }
            wakeAnswer = line(22f, Color.WHITE, 4).also { it.setPadding(0, (8 * dp).toInt(), 0, 0); texts.addView(it) }
            addView(texts, FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM))
            setOnClickListener { hideWakeAnimation(); Thread({ Voice.cancel() }, "voice-cancel").start() }
        }
        // Über das ganze Fenster legen, auch über die Knopfleiste außerhalb des Panel-Modus
        findViewById<FrameLayout>(android.R.id.content).addView(box, FrameLayout.LayoutParams(-1, -1))
        box.animate().alpha(1f).setDuration(220).start()
        wakeView = box
        wakeLit = true
        updateVoiceText()
        applyScreenSettings()
        ui.removeCallbacks(hideWake); ui.postDelayed(hideWake, ms)
    }

    private var wakeHeard: TextView? = null
    private var wakeAnswer: TextView? = null

    fun updateVoiceText() {
        val active = Voice.state != Voice.State.IDLE
        wakeHeard?.apply { text = if (active && Voice.heard.isNotEmpty()) "„${Voice.heard}“" else ""; visibility = if (text.isEmpty()) View.GONE else View.VISIBLE }
        wakeAnswer?.apply { text = if (active) Voice.answer else ""; visibility = if (text.isEmpty()) View.GONE else View.VISIBLE }
    }

    fun hideWakeAnimation(fade: Boolean = true) {
        ui.removeCallbacks(hideWake)
        val box = wakeView ?: return
        wakeView = null; wakeHeard = null; wakeAnswer = null
        wakeLit = false
        val remove = Runnable { (box.parent as? FrameLayout)?.removeView(box) }
        if (fade) box.animate().alpha(0f).setDuration(350).withEndAction(remove).start() else remove.run()
        applyScreenSettings(); armIdle()
    }

    // --- Timer und Wecker ------------------------------------------------------------------------------
    private var timerBar: LinearLayout? = null
    private var ringView: FrameLayout? = null
    private val clockTick = object : Runnable {
        override fun run() { updateClock() }   // plant sich selbst neu, solange etwas läuft
    }

    /** Zeichnet die laufenden Timer (oben, klein) und das Klingeln (ganzer Bildschirm). */
    fun updateClock() {
        if (!::standbyView.isInitialized) return
        // Ein Fehler in der Anzeige darf nie die App (und damit Home Assistant) beenden
        try { drawClock() } catch (e: Exception) { AppLog.e("Timer/Wecker: Anzeige fehlgeschlagen", e) }
    }

    private fun drawClock() {
        val dp = resources.displayMetrics.density
        val root = findViewById<FrameLayout>(android.R.id.content)
        // Klingeln
        val title = Clock.ringing
        if (title != null && ringView == null) {
            if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
            val box = FrameLayout(this).apply {
                setBackgroundColor(Color.argb(245, 8, 12, 20)); elevation = 30 * dp; isClickable = true
                val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
                col.addView(TextView(this@MainActivity).apply {
                    tag = "time"; textSize = 72f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
                })
                col.addView(TextView(this@MainActivity).apply {
                    tag = "title"; textSize = 24f; setTextColor(Color.argb(220, 200, 215, 230)); gravity = Gravity.CENTER
                    setPadding(0, (4 * dp).toInt(), 0, (36 * dp).toInt())
                })
                fun btn(text: String, main: Boolean, onClick: () -> Unit) = Button(this@MainActivity).apply {
                    this.text = text; textSize = 22f; isAllCaps = false
                    setTextColor(if (main) Color.BLACK else Color.WHITE)
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 40 * dp
                        if (main) setColor(Color.rgb(3, 169, 244)) else { setColor(Color.TRANSPARENT); setStroke((2 * dp).toInt(), Color.argb(160, 255, 255, 255)) }
                    }
                    setPadding((40 * dp).toInt(), (14 * dp).toInt(), (40 * dp).toInt(), (14 * dp).toInt())
                    setOnClickListener { onClick() }
                }
                val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                row.addView(btn(tr("Stopp", "Stop"), true) { Thread({ Clock.stop(this@MainActivity) }, "clock-stop").start() })
                if (Clock.ringKind == "alarm") row.addView(btn(tr("Schlummern", "Snooze"), false) { Thread({ Clock.stop(this@MainActivity, snooze = true) }, "clock-snooze").start() },
                    LinearLayout.LayoutParams(-2, -2).apply { leftMargin = (16 * dp).toInt() })
                col.addView(row)
                addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            }
            root.addView(box, FrameLayout.LayoutParams(-1, -1))
            ringView = box
            if (Screen.standby) setStandby(false)
        } else if (title == null && ringView != null) {
            ringView?.let { root.removeView(it) }; ringView = null
            if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(false); setTurnScreenOn(false) }
            armIdle()
        }
        ringView?.let { v ->
            v.findViewWithTag<TextView>("time")?.text = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            v.findViewWithTag<TextView>("title")?.text = title
        }
        // Laufende Timer: kleine Leiste oben in der Mitte, ✕ bricht ab
        val list = Clock.timers.values.sortedBy { Clock.timerLeft(it) }
        if (list.isEmpty() || !Clock.timerShow(this)) {
            timerBar?.let { root.removeView(it) }; timerBar = null
        } else {
            val bar = timerBar ?: LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; elevation = 28 * dp
                root.addView(this, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (10 * dp).toInt() })
                timerBar = this
            }
            val key = "bar:" + list.joinToString { it.id }
            if (bar.childCount != list.size || bar.tag != key) {
                bar.removeAllViews(); bar.tag = key
                for (t in list) {
                    val pill = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 24 * dp; setColor(Color.argb(215, 17, 24, 39)) }
                        setPadding((16 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
                    }
                    pill.addView(TextView(this).apply { tag = "t:" + t.id; textSize = 20f; setTextColor(Color.WHITE) })
                    pill.addView(TextView(this).apply {
                        text = "✕"; textSize = 18f; setTextColor(Color.argb(200, 255, 255, 255)); gravity = Gravity.CENTER
                        setPadding((14 * dp).toInt(), (2 * dp).toInt(), (10 * dp).toInt(), (2 * dp).toInt())
                        setOnClickListener { Thread({ Clock.cancelTimer(t.id) }, "timer-cancel").start() }
                    })
                    bar.addView(pill, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = (6 * dp).toInt(); gravity = Gravity.CENTER_HORIZONTAL })
                }
            }
            for (t in list) (bar.findViewWithTag<View>("t:" + t.id) as? TextView)?.text =
                "⏱ " + Clock.fmt(Clock.timerLeft(t)) + (if (!t.active) " ⏸" else "") + (if (t.name.isNotBlank()) "  ${t.name}" else "")
        }
        ui.removeCallbacks(clockTick)
        if (list.isNotEmpty() || title != null) ui.postDelayed(clockTick, 1000)
    }

    /** Solange die Animation läuft, volle eingestellte Helligkeit – auch wenn darunter der Standby liegt. */
    private var wakeLit = false

    /** Weckwort eingeschaltet, aber Mikrofon noch nicht erlaubt → Android fragen. */
    fun askMic() {
        if (!WakeWord.enabled(this) || WakeWord.hasMic(this)) return
        requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 3)
    }

    fun askCamera() {
        if (!Motion.enabled(this) || Motion.hasPermission(this)) return
        requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 4)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 4) {
            if (Motion.hasPermission(this)) Motion.start(applicationContext)
            else AppLog.i("Bewegungsmelder: ohne Kamera-Erlaubnis geht es nicht")
        }
        if (requestCode == 3) {
            if (WakeWord.hasMic(this)) WakeWord.start(applicationContext)
            else AppLog.i("Weckwort: ohne Mikrofon-Erlaubnis kann die App nicht zuhören")
            askCamera()
        }
    }

    private fun askBluetooth() {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val perm = "android.permission.BLUETOOTH_CONNECT"
        if (checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(perm), 2)
        }
    }

    // --- Ist Home Assistant erreichbar? ----------------------------------------------------------
    private lateinit var panelBtn: Button
    private lateinit var waitView: TextView
    @Volatile private var haReady = false
    @Volatile private var checking = false
    private var loadedSite: String? = null
    /** Zuletzt angezeigte HA-Seite; nach einer Unterbrechung wird sie statt der Startseite geladen. */
    private var lastHaPage: String? = null
    /** Fehlgeschlagene Prüfungen hintereinander – erst ab [CHECK_FAILS] gilt HA als weg. */
    private var checkFails = 0
    private val CHECK_FAILS = 3

    /** Fragt alle 2 s, ob Home Assistant eine Seite liefert. Läuft, solange die App sichtbar ist. */
    private val haCheck = object : Runnable {
        override fun run() {
            if (!checking) return
            Thread({
                val ok = try {
                    val c = java.net.URL("$haUrl/manifest.json").openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 1500; c.readTimeout = 2500
                    val code = c.responseCode
                    c.disconnect()
                    code in 200..399
                } catch (_: Exception) { false }
                runOnUiThread {
                    // Eine einzelne langsame Antwort (HA kurz ausgelastet) soll das Panel nicht neu laden
                    checkFails = if (ok) 0 else checkFails + 1
                    if (ok || checkFails >= CHECK_FAILS || !haReady) setHaReady(ok)
                    if (checking) web.postDelayed(this, 2000)
                }
            }, "ha-check").start()
        }
    }

    // Zigbee2MQTT/ESPHome nicht erreichbar: Hinweis statt der Fehlerseite des Browsers, alle 5 s nachsehen
    private var siteIsDown = false
    private val siteRetry: Runnable = Runnable {
        val site = loadedSite
        if (!checking || !showingWeb || !siteIsDown || site == null || site == haUrl) return@Runnable
        Thread({
            val ok = try {
                val c = java.net.URL(site).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 1500; c.readTimeout = 2500
                c.responseCode.also { c.disconnect() } < 500
            } catch (_: Exception) { false }
            runOnUiThread {
                if (!siteIsDown || loadedSite != site) return@runOnUiThread
                if (ok) { siteIsDown = false; web.loadUrl(site); setHaReady(haReady) } else siteDown()
            }
        }, "site-check").start()
    }

    /** Zeigt die Ansicht gerade Zigbee2MQTT oder ESPHome statt Home Assistant? */
    private fun onOtherSite() = loadedSite != null && loadedSite != haUrl

    private fun siteDown() {
        siteIsDown = true
        setHaReady(haReady)
        ui.removeCallbacks(siteRetry); ui.postDelayed(siteRetry, 5000)
    }

    private fun waitText() = when {
        !onOtherSite() -> tr("Home Assistant startet …\n\nDie Oberfläche erscheint von selbst, sobald sie bereit ist.", "Home Assistant is starting …\n\nThe interface appears by itself as soon as it is ready.")
        loadedSite == zigbeeUrl -> tr("Zigbee2MQTT läuft gerade nicht.\n\nMeist ist der ESP32-C6 nicht erreichbar: Hat er Strom, ist er in Reichweite?\n\nDie Seite erscheint von selbst, sobald es läuft.",
            "Zigbee2MQTT is not running right now.\n\nUsually the ESP32-C6 cannot be reached: does it have power, is it in range?\n\nThe page appears by itself as soon as it is running.")
        else -> tr("ESPHome antwortet gerade nicht.\n\nDie Seite erscheint von selbst, sobald es bereit ist.", "ESPHome is not responding right now.\n\nThe page appears by itself as soon as it is ready.")
    }

    private fun setHaReady(ok: Boolean) {
        val was = haReady
        haReady = ok
        listOf(toggle, panelBtn).forEach { it.isEnabled = ok || (it === toggle && showingWeb); it.alpha = if (it.isEnabled) 1f else 0.4f }
        val onHa = showingWeb && (loadedSite == null || loadedSite == haUrl)
        val wait = (onHa && !ok) || (showingWeb && onOtherSite() && siteIsDown)
        if (wait) waitView.text = waitText()
        waitView.visibility = if (wait) View.VISIBLE else View.GONE
        // Verdeckte Fehlerseite auch für Vorleseprogramme ausblenden
        web.importantForAccessibility = if (wait) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        // Wieder da → frisch laden (die Fehlerseite bzw. alte Verbindung loswerden)
        if (ok && !was && onHa) { web.loadUrl(lastHaPage ?: haUrl); loadedSite = haUrl }
    }

    private var topViews: List<View> = emptyList()
    private lateinit var panelExit: View
    private var panel = false

    /**
     * Panel-Modus (Wandpanel): nur Home Assistant, ohne Status- und Navigationsleiste. Die App erscheint
     * dann auch über dem Sperrbildschirm, damit "Bildschirm an" aus Home Assistant direkt das Panel zeigt.
     */
    @Suppress("DEPRECATION")
    private fun setPanel(on: Boolean, save: Boolean = true) {
        if (!on) setStandby(false)
        panel = on
        if (save) Screen.setPanelMode(this, on)
        topViews.forEach { it.visibility = if (on) View.GONE else View.VISIBLE }
        panelExit.visibility = if (on) View.VISIBLE else View.GONE
        if (on) showWeb(true)
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) }
        applyImmersive()
        applyScreenSettings()
        applyHaChrome()
        armIdle()
        if (on && save && !Screen.canTurnOff(this)) askScreenAdmin()
    }

    /**
     * Im Panel-Modus Seitenleiste und Kopfzeile von Home Assistant ausblenden (wie „Kiosk-Mode“).
     * HA baut seine Seiten aus Shadow-DOM-Bausteinen; das Skript hängt dort eigene Regeln ein und prüft
     * jede Sekunde nach, weil HA beim Wechsel der Ansicht Teile neu aufbaut. Außerhalb des Panels: entfernen.
     */
    private fun applyHaChrome() {
        if (!::web.isInitialized) return
        web.evaluateJavascript("window.__hapPanel && window.__hapPanel(${if (panel) "true" else "false"}); " +
            if (panel) PANEL_JS else "", null)
    }


    @Suppress("DEPRECATION")
    private fun applyImmersive() {
        window.decorView.systemUiVisibility = if (panel)
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        else View.SYSTEM_UI_FLAG_VISIBLE
    }

    /** Helligkeit und "bleibt an" aus Home Assistant (wirkt, solange die App sichtbar ist). */
    fun applyScreenSettings() {
        val lp = window.attributes
        val b = Screen.brightness(this)
        lp.screenBrightness = when {
            panel && Screen.standby && !wakeLit -> 0.01f // kleinste Stufe; 0 schaltet bei manchen Geräten ganz ab
            panel && b > 0 -> b / 255f
            else -> android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = lp
        // Mit automatischem Standby ersetzt dieser die Abschaltzeit von Android: Der Bildschirm muss
        // technisch an bleiben, sonst weckt ihn ein Antippen nicht.
        if (panel && (Screen.keepOn(this) || Screen.standbyAuto(this) || Screen.standby))
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // --- Standby (Panel-Modus) --------------------------------------------------------------------
    private lateinit var standbyView: FrameLayout
    private lateinit var standbyBox: LinearLayout
    private lateinit var standbyClock: TextView
    private lateinit var standbyDate: TextView
    private lateinit var standbyInfo: TextView
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val idleRun = Runnable { if (panel && Screen.standbyAuto(this)) setStandby(true) }
    private val tickRun = object : Runnable {
        override fun run() { if (!Screen.standby) return; updateStandbyText(); ui.postDelayed(this, 15_000) }
    }

    /** Wartezeit bis zum Standby neu starten (bei jeder Berührung). */
    private fun armIdle() {
        ui.removeCallbacks(idleRun)
        if (panel && Screen.standbyAuto(this) && !Screen.standby)
            ui.postDelayed(idleRun, Screen.standbyAfterMin(this) * 60_000L)
    }

    override fun onUserInteraction() { super.onUserInteraction(); armIdle() }

    fun setStandby(on: Boolean) {
        if (!::standbyView.isInitialized || (on && !panel) || Screen.standby == on) return
        Screen.standby = on
        standbyView.visibility = if (on) View.VISIBLE else View.GONE
        ui.removeCallbacks(tickRun)
        if (on) { updateStandbyText(); ui.postDelayed(tickRun, 15_000) }
        Voice.refreshHa()   // Schalter „Standby“ in Home Assistant gleich nachziehen
        applyScreenSettings()
        armIdle()
    }

    fun standbyConfigChanged() { applyScreenSettings(); updateStandbyText(); armIdle() }

    fun updateStandbyText() {
        if (!::standbyView.isInitialized) return
        val clock = Screen.standbyStyle(this) == "clock"
        standbyBox.visibility = if (clock) View.VISIBLE else View.INVISIBLE
        if (!clock) return
        val now = java.util.Date()
        val loc = java.util.Locale.getDefault()
        standbyClock.text = java.text.SimpleDateFormat("HH:mm", loc).format(now)
        standbyDate.text = java.text.SimpleDateFormat("EEEE, d. MMMM", loc).format(now)
        standbyDate.visibility = if (Screen.standbyDate(this)) View.VISIBLE else View.GONE
        val lines = Screen.standbyInfo(this)
        standbyInfo.text = lines.joinToString("\n")
        standbyInfo.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        // Größen nach der kürzeren Bildschirmseite: passt hochkant, quer, auf Tablet und Handy
        val dm = resources.displayMetrics
        val dp = dm.density
        val wDp = dm.widthPixels / dp
        val hDp = dm.heightPixels / dp
        // Quer auf kleinen Geräten begrenzt die Höhe: Uhr + Datum + Infos brauchen etwa das 2,3-Fache der Uhr
        val clockDp = minOf(minOf(wDp, hDp) * 0.2f, hDp / (if (lines.isEmpty()) 1.9f else 2.6f)).coerceIn(48f, 130f)
        standbyClock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, clockDp)
        standbyDate.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, (clockDp * 0.2f).coerceIn(14f, 26f))
        standbyInfo.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, (clockDp * 0.18f).coerceIn(13f, 23f))
        standbyInfo.maxWidth = (dm.widthPixels - 64 * dp).toInt()
        // Jede Minute ein Stück wandern, damit sich nichts einbrennt
        val m = java.util.Calendar.getInstance().get(java.util.Calendar.MINUTE)
        val step = minOf(wDp, hDp) * 0.02f * dp
        standbyBox.translationX = ((m % 5) - 2) * step
        standbyBox.translationY = ((m / 5 % 5) - 2) * step
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Gedreht: Standby-Anzeige an die neue Form anpassen (nach dem Neu-Layout)
        ui.post { updateStandbyText() }
    }

    /** Einmalige Freigabe, damit Home Assistant den Bildschirm ausschalten (sperren) darf. */
    private fun askScreenAdmin() {
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Bildschirm aus Home Assistant ausschalten?", "Let Home Assistant turn off the screen?"))
            .setMessage(tr("Damit Home Assistant den Bildschirm ausschalten darf (z. B. wenn niemand im Raum ist), braucht HA-Pocket die Android-Freigabe „Geräteadministrator“. Sie erlaubt nur das Sperren des Bildschirms, sonst nichts.\n\nEinschalten und Helligkeit gehen auch ohne.", "To let Home Assistant turn off the screen (e.g. when nobody is in the room), HA-Pocket needs the Android “device admin” permission. It only allows locking the screen, nothing else.\n\nTurning on and brightness work without it."))
            .setPositiveButton(tr("Freigeben", "Allow")) { _, _ ->
                try {
                    startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, Screen.admin(this))
                        .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            tr("Nur damit Home Assistant den Bildschirm ausschalten kann.", "Only so that Home Assistant can turn off the screen.")))
                } catch (e: Exception) { AppLog.e("Freigabe konnte nicht geöffnet werden", e) }
            }
            .setNegativeButton(tr("Später", "Later"), null)
            .show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && panel) applyImmersive()
    }

    override fun onDestroy() {
        if (isFinishing) setStandby(false)
        ui.removeCallbacksAndMessages(null)
        Screen.detach(this)
        super.onDestroy()
    }

    private val haUrl = "http://127.0.0.1:8123"
    private val zigbeeUrl = "http://127.0.0.1:${Zigbee.FRONTEND_PORT}"

    /** Zeigt Home Assistant (Standard), die Zigbee2MQTT- oder die ESPHome-Oberfläche in der App. */
    private fun showWeb(on: Boolean, site: String = haUrl) {
        showingWeb = on
        web.visibility = if (on) View.VISIBLE else View.GONE
        logScroll.visibility = if (on) View.GONE else View.VISIBLE
        diagBtn.visibility = if (on) View.GONE else View.VISIBLE
        toggle.text = if (!on) tr("Oberfläche", "Interface") else if (site != haUrl) tr("Zurück zu HA", "Back to HA") else tr("Protokoll", "Log")
        if (on) {
            if (site != loadedSite) siteIsDown = false
            else if (siteIsDown) { ui.removeCallbacks(siteRetry); ui.post(siteRetry) }
            // Home Assistant noch nicht da: Warte-Hinweis statt Fehlerseite; [haCheck] lädt nach
            if (site == haUrl && !haReady) { loadedSite = haUrl; setHaReady(false); return }
            if (loadedSite != site || web.url?.startsWith(site) != true) { web.loadUrl(site); loadedSite = site }
        }
        setHaReady(haReady)
    }

    /**
     * Knopf, der erst nach 3 s Gedrückthalten auslöst (Start/Stopp sollen nicht aus Versehen passieren).
     * Während des Haltens zählt die Beschriftung herunter.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun holdToTrigger(b: Button, label: String, action: () -> Unit) {
        val h = android.os.Handler(mainLooper)
        var left = 0
        val tick = object : Runnable {
            override fun run() {
                if (left <= 0) { b.text = label; b.isPressed = false; action(); return }
                b.text = "$label … $left"
                left--
                h.postDelayed(this, 1000)
            }
        }
        b.setOnClickListener(null)
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { left = 3; v.isPressed = true; h.post(tick) }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (left > 0) {
                        h.removeCallbacks(tick); b.text = label; v.isPressed = false
                        if (e.actionMasked == android.view.MotionEvent.ACTION_UP)
                            android.widget.Toast.makeText(this, tr("$label: 3 Sekunden gedrückt halten", "$label: hold for 3 seconds"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
            true
        }
    }

    /**
     * „MQTT im Netzwerk“ (langer Druck auf „Zigbee“): Mosquitto auch für andere Geräte im WLAN öffnen,
     * dort nur mit Benutzer + Passwort. Für Geräte, die selbst einen MQTT-Server brauchen.
     */
    private fun askMqtt() {
        val paths = Paths(this)
        if (!Zigbee.enabled(paths)) {
            android.widget.Toast.makeText(this, tr("Erst Zigbee einrichten (über „ESP“) – der MQTT-Server gehört dazu", "Set up Zigbee first (via “ESP”) – the MQTT server comes with it"),
                android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val dp = resources.displayMetrics.density
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * dp).toInt(), (8 * dp).toInt(), (20 * dp).toInt(), 0) }
        val info = TextView(this)
        val sw = android.widget.Switch(this).apply { text = tr("MQTT im Netzwerk erlauben", "Allow MQTT on the network"); isChecked = Zigbee.mqttLan(paths) }
        val name = android.widget.EditText(this).apply { hint = tr("Benutzername", "User name"); setSingleLine() }
        val pw = android.widget.EditText(this).apply {
            hint = tr("Passwort (mind. 8 Zeichen)", "Password (at least 8 characters)"); setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun refresh() {
            val users = Zigbee.mqttUsers(paths)
            val ips = Zigbee.lanAddresses()
            val where = if (ips.isEmpty()) tr("(kein WLAN)", "(no Wi-Fi)") else ips.joinToString { "$it, Port 1883" }
            info.text = (if (sw.isChecked) tr("Andere Geräte im WLAN erreichen den MQTT-Server unter $where – nur mit Benutzer und Passwort.",
                    "Other devices on the Wi-Fi reach the MQTT server at $where – only with user name and password.")
                else tr("Aus: Der MQTT-Server ist nur für dieses Gerät selbst da.", "Off: the MQTT server is only for this device itself.")) +
                "\n\n" + tr("Benutzer: ", "Users: ") + (if (users.isEmpty()) tr("noch keiner", "none yet") else users.joinToString()) + "\n"
        }
        fun act(password: Boolean) {
            val n = name.text.toString().trim(); val p = pw.text.toString()
            Thread({
                val err = Zigbee.mqttUser(paths, n, if (password) p else null)
                runOnUiThread {
                    android.widget.Toast.makeText(this, err ?: if (password) tr("Benutzer „$n“ gespeichert", "User “$n” saved") else tr("Benutzer „$n“ gelöscht", "User “$n” deleted"),
                        android.widget.Toast.LENGTH_LONG).show()
                    if (err == null) { pw.setText(""); refresh() }
                }
            }, "mqtt-user").start()
        }
        sw.setOnCheckedChangeListener { _, on -> Thread({ Zigbee.setMqttLan(paths, on); runOnUiThread { refresh() } }, "mqtt-lan-set").start() }
        buttons.addView(Button(this).apply { text = tr("Speichern", "Save"); isAllCaps = false; setOnClickListener { act(true) } })
        buttons.addView(Button(this).apply { text = tr("Löschen", "Delete"); isAllCaps = false; setOnClickListener { act(false) } })
        listOf(sw, info, name, pw, buttons).forEach { box.addView(it) }
        refresh()
        android.app.AlertDialog.Builder(this).setTitle(tr("MQTT im Netzwerk", "MQTT on the network")).setView(box).setPositiveButton(tr("Schließen", "Close"), null).show()
    }

    /** ESP32-C6 am USB-C mit der Zigbee-Firmware bespielen. */
    private fun askFlashEsp() {
        showWeb(false) // Protokoll zeigen, dort steht der Fortschritt
        if (EspFlasher.busy) { AppLog.i("ESP: Flashen läuft bereits"); return }
        if (EspOta.busy) { AppLog.i("ESP: Update über Bluetooth läuft bereits"); return }
        // Ab Firmware-Stand 3 geht das Update ohne Kabel. Ältere Stände (z. B. fest verbaute ESPs)
        // bekommen diese Frage nicht – für sie bleibt alles wie bisher.
        if (EspOta.possible(this)) {
            val now = BleLink.fwVersion ?: "?"
            android.app.AlertDialog.Builder(this)
                .setTitle(tr("ESP-Firmware aktualisieren", "Update ESP firmware"))
                .setMessage(tr(
                    "Auf dem ESP läuft $now (Stand ${BleLink.fwRev}). In der App: ${EspFlasher.FW_VERSION} (Stand ${EspFlasher.FW_REV}).\n\n" +
                        "Über Bluetooth: ohne Kabel, Zigbee ist 1–3 Minuten aus, das Zigbee-Netz bleibt. Klappt etwas nicht, " +
                        "behält der ESP die bisherige Firmware.",
                    "The ESP runs $now (rev ${BleLink.fwRev}). In the app: ${EspFlasher.FW_VERSION} (rev ${EspFlasher.FW_REV}).\n\n" +
                        "Over Bluetooth: no cable, Zigbee is off for 1–3 minutes, the Zigbee network stays. If anything fails, " +
                        "the ESP keeps its current firmware."))
                .setPositiveButton(tr("Über Bluetooth", "Over Bluetooth")) { _, _ ->
                    val app = applicationContext
                    Thread({ EspOta.run(app) }, "esp-ota").start()
                }
                .setNeutralButton(tr("Per USB …", "Via USB …")) { _, _ -> askFlashEspUsb() }
                .setNegativeButton(tr("Abbrechen", "Cancel"), null)
                .show()
            return
        }
        askFlashEspUsb()
    }

    private fun askFlashEspUsb() {
        val found = EspFlasher.findDevice(this) != null
        val paths = Paths(this)
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("ESP32-C6 flashen", "Flash ESP32-C6"))
            .setMessage(
                (if (found) tr("ESP am USB erkannt.\n\n", "ESP detected on USB.\n\n") else tr("Noch kein ESP erkannt – bitte per USB-C anstecken.\n\n", "No ESP detected yet – please plug it in via USB-C.\n\n")) +
                    tr("Die Zigbee-Firmware ${EspFlasher.FW_VERSION} wird aufgespielt. Was bisher auf dem ESP war, wird überschrieben.",
                        "The Zigbee firmware ${EspFlasher.FW_VERSION} will be written. Whatever is on the ESP now will be overwritten.")
            )
            .setPositiveButton(tr("Flashen", "Flash")) { _, _ ->
                val app = applicationContext
                Thread({ EspFlasher(app).run() }, "esp-flash").start()
            }
            .setNegativeButton(tr("Abbrechen", "Cancel"), null)
            // ESPHome Builder: eingeschaltet wird er auf der HA-Pocket-Seite in Home Assistant (Reiter „ESPHome“)
            .setNeutralButton("ESPHome") { _, _ ->
                when {
                    !EspHome.enabled(paths) -> AppLog.i("ESPHome ist aus – einschalten in Home Assistant: Seite „HA-Pocket“ → Reiter „ESPHome“")
                    EspHome.state != "running" -> AppLog.i("ESPHome: noch nicht bereit (${EspHome.state}${if (EspHome.detail.isNotEmpty()) ", " + EspHome.detail else ""})")
                    else -> showWeb(true, EspHome.URL)
                }
            }
            .show()
    }

    @SuppressLint("BatteryLife")
    private fun askBatteryExemption(force: Boolean) {
        val pm = getSystemService(PowerManager::class.java)
        if (force || !pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        armIdle()
        Screen.visible = true
        checking = true; web.removeCallbacks(haCheck); web.post(haCheck)
        if (siteIsDown) { ui.removeCallbacks(siteRetry); ui.post(siteRetry) }
        AppLog.listen(logListener); AppLog.listenStatus(statusListener)
        status.text = AppLog.status
    }

    override fun onStop() {
        ui.removeCallbacks(idleRun)
        Screen.visible = false
        checking = false; web.removeCallbacks(haCheck); ui.removeCallbacks(siteRetry)
        AppLog.unlisten(logListener); AppLog.unlistenStatus(statusListener)
        if (!isChangingConfigurations) Clock.activityHidden(this)
        super.onStop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val other = loadedSite?.takeIf { showingWeb && it != haUrl }
        if (other != null) {
            // ESPHome/Zigbee: innerhalb der Seite zurück, sonst zurück zu Home Assistant
            val h = web.copyBackForwardList()
            val prev = if (h.currentIndex > 0) h.getItemAtIndex(h.currentIndex - 1)?.url else null
            if (prev?.startsWith(other) == true) web.goBack() else showWeb(true, haUrl)
        }
        else if (showingWeb && web.canGoBack()) web.goBack()
        else if (panel) Unit // im Panel bleibt Home Assistant stehen; verlassen über den Eckknopf
        else if (showingWeb) showWeb(false) else super.onBackPressed()
    }
}

/** Skript für [MainActivity.applyHaChrome]: blendet HA-Seitenleiste und Kopfzeile aus bzw. wieder ein. */
private const val PANEL_JS = """
(function(){
  if (!window.__hapPanel) {
    var on = false, timer = null;
    function sr(el) { return el && el.shadowRoot; }
    function add(root, id, css) {
      if (!root || root.getElementById(id)) return;
      var s = document.createElement('style'); s.id = id; s.textContent = css; root.appendChild(s);
    }
    function rm(root, id) { var s = root && root.getElementById(id); if (s) s.remove(); }
    function targets() {
      var ha = sr(document.querySelector('home-assistant'));
      var mr = sr(ha && ha.querySelector('home-assistant-main'));
      var drawer = mr && mr.querySelector('ha-drawer');
      // Aktuelle Seite: Dashboard (ha-panel-lovelace) oder neue Startseite (ha-panel-home), beide mit hui-root
      var res = mr && mr.querySelector('partial-panel-resolver');
      var panel = res && res.firstElementChild;
      var hui = sr(panel) && sr(panel).querySelector('hui-root');
      return { mr: mr, dr: sr(drawer), hr: sr(hui) };
    }
    // Am Redmi Pad mit HA 2026.11 ausgemessen: Seitenleiste steckt in .sidebar-shell, Platz hält .app-content frei
    var SIDE = 'ha-sidebar{display:none!important}ha-drawer{--ha-sidebar-width:0px!important;--mdc-drawer-width:0px!important}';
    var DRAW = '.sidebar-shell,.mdc-drawer{display:none!important}.app-content,.mdc-drawer-app-content{padding-inline-start:0!important;margin-inline-start:0!important;transition:none!important}';
    var HEAD = '.header,app-header,app-toolbar{display:none!important}#view{padding-top:0!important;min-height:100vh!important}:host{--header-height:0px!important}';
    function tick() {
      var t = targets();
      if (on) { add(t.mr, 'hapSide3', SIDE); add(t.dr, 'hapDraw3', DRAW); add(t.hr, 'hapHead3', HEAD); }
      else { rm(t.mr, 'hapSide3'); rm(t.dr, 'hapDraw3'); rm(t.hr, 'hapHead3'); }
    }
    window.__hapPanel = function(v) {
      on = v; tick();
      if (v && !timer) timer = setInterval(tick, 1000);
      if (!v && timer) { clearInterval(timer); timer = null; }
    };
  }
  window.__hapPanel(true);
})();
"""
