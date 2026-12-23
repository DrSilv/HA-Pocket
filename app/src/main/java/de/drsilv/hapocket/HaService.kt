package de.drsilv.hapocket

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager

/**
 * Läuft dauerhaft im Vordergrund (mit Benachrichtigung), damit Android Home Assistant nicht beendet.
 * Ablauf: falls nötig einrichten → Home Assistant starten → bei Absturz neu starten.
 */
class HaService : Service() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_ZIGBEE = "zigbee"
        private const val CHANNEL = "ha"
        private const val NOTIF_ID = 1

        @Volatile var running = false
            private set

        /** Warum das letzte Update von Home Assistant nicht geklappt hat (für die Anzeige in HA), oder null. */
        @Volatile var updateError: String? = null
            private set

        /** Pausen zwischen den Versuchen, wenn die Einrichtung scheitert (Sekunden), danach alle 15 min. */
        private val RETRY_S = longArrayOf(30, 60, 120, 300, 600)
        private const val STOP_WAIT_MS = 90_000L
        private const val CRASH_CHANNEL = "crash"
        private const val CRASH_NOTIF_ID = 2

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, HaService::class.java).setAction(ACTION_START))
        }

        /** Zigbee-Teil (Mosquitto + Zigbee2MQTT) dazuschalten, z. B. direkt nach dem Flashen. */
        fun zigbee(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, HaService::class.java).setAction(ACTION_ZIGBEE))
        }

        @Volatile private var instance: HaService? = null

        /**
         * Home Assistant sauber beenden, weil Android die App gleich für ihr Update beendet (blockiert, höchstens
         * [PAUSE_WAIT_MS]). Bleibt aus bis [resumeAfterInstall]; nach dem Update startet [BootReceiver] neu.
         */
        fun pauseForInstall() { instance?.pauseHa() }

        /** Die Installation kam nicht zustande: Home Assistant wieder starten. */
        fun resumeAfterInstall() {
            val s = instance ?: return
            if (s.paused) { AppLog.i("App-Update nicht installiert – Home Assistant startet wieder"); s.paused = false }
        }

        private const val PAUSE_WAIT_MS = 60_000L

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, HaService::class.java).setAction(ACTION_STOP))
        }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var paths: Paths
    private var worker: Thread? = null
    private var process: Process? = null
    private var installer: ImageInstaller? = null
    @Volatile private var staged: ImageInstaller? = null   // lädt gerade eine neue Version neben die laufende
    private var zigbee: Zigbee? = null

    @Synchronized private fun startZigbeeIfEnabled() {
        if (stopping || !Zigbee.enabled(paths) || !paths.installedMarker.exists()) return
        val z = zigbee ?: Zigbee(applicationContext, paths).also { zigbee = it }
        if (z.running) z.restartZ2m() else z.start()
    }
    @Volatile private var stopping = false
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var multicast: WifiManager.MulticastLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        paths = Paths(this)
        instance = this
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Home Assistant", NotificationManager.IMPORTANCE_LOW))
        AppLog.listenStatus(statusListener)
        // Schnittstelle für die Home-Assistant-Erweiterung (Update, Sensoren, Knöpfe)
        api = LocalApi(
            applicationContext, paths,
            onUpdate = { requestUpdate() },
            onRestartZigbee = { zigbee?.restartZ2m() },
            updateRunning = { updating },
            updatePercent = { staged?.percent },
            zigbee = { zigbee },
        ).also { it.start() }
        // Weckwort (standardmäßig aus): Bildschirm wecken, kurz piepen und – wenn Home Assistant mithört –
        // die Frage aufnehmen (Voice). Sonst nur die Animation.
        WakeWord.onDetected = { label ->
            if (WakeWord.wakeScreen(applicationContext)) Screen.turnOn(applicationContext)
            val asking = Voice.begin(applicationContext, label)   // stellt auch die gewählte Lautstärke ein
            if (WakeWord.beepOn(applicationContext)) WakeWord.beep()
            if (!asking) Screen.wakeAnimation()
        }
        WakeWord.start(applicationContext)
        try { Motion.init(applicationContext) } catch (e: Exception) { AppLog.e("Bewegungsmelder: Start fehlgeschlagen", e) }
        try { LightSensor.start(applicationContext) } catch (e: Exception) { AppLog.e("Helligkeit: Sensor nicht verfügbar", e) }
        try { Clock.schedule(applicationContext) } catch (e: Exception) { AppLog.e("Wecker: Planen fehlgeschlagen", e) }
    }

    private var api: LocalApi? = null
    @Volatile private var updateRequested = false
    @Volatile private var paused = false   // aus, solange die Installation der neuen App-Version bestätigt wird
    @Volatile private var updating = false

    /**
     * Update von Home Assistant: Die neue Version wird neben die laufende geladen, Home Assistant läuft so
     * lange weiter. Erst wenn sie vollständig da ist, wird Home Assistant beendet und umgeschaltet
     * ([doUpdate]). Bricht der Download ab, ändert sich nichts; der nächste Versuch macht dort weiter.
     */
    private fun requestUpdate() {
        synchronized(this) {
            if (updating || updateRequested) return
            if (worker?.isAlive != true) { AppLog.i("Update: Home Assistant läuft nicht – bitte zuerst starten"); return }
            updating = true
        }
        updateError = null
        Thread({ prepareUpdate() }, "ha-update").start()
    }

    private fun pauseHa() {
        // Ein laufendes HA-Update nicht stören: das übersteht den App-Neustart auch so (SystemSwap)
        if (updating || stopping || worker?.isAlive != true) return
        paused = true
        AppLog.setStatus(tr("App-Update: Home Assistant wird sauber beendet…", "App update: shutting down Home Assistant cleanly…"))
        val asked = HashSet<Int>()
        val end = System.currentTimeMillis() + PAUSE_WAIT_MS
        while (paused && !stopping && System.currentTimeMillis() < end) {
            val pids = haPids()
            if (pids.isEmpty()) break
            pids.filter { asked.add(it) }.forEach { android.os.Process.sendSignal(it, 15) }
            Thread.sleep(300)
        }
    }

    private fun prepareUpdate() {
        val swap = SystemSwap(paths.files)
        try {
            if (swap.fits(android.os.StatFs(paths.files.path).availableBytes)) {
                AppLog.i("Update: lade die neue Version, Home Assistant läuft solange weiter")
                ImageInstaller.forUpdate(paths, swap).also { staged = it }.install()
            } else {
                AppLog.i("Update: zu wenig Platz für zwei Versionen – die alte wird beim Update ersetzt")
                swap.dropNew()
            }
            if (stopping) { updating = false; return }
            updateRequested = true
            stopHaForUpdate()
            // Home Assistant ist inzwischen aus: nichts mehr zu tun, die geladene Version bleibt für später liegen
            if (worker?.isAlive != true) { updateRequested = false; updating = false }
        } catch (e: Throwable) {
            updating = false
            if (stopping || e is InterruptedException) return
            if (ImageInstaller.isDiskFull(e)) try { swap.dropNew() } catch (_: Exception) {}
            AppLog.e("Update nicht möglich – Home Assistant läuft mit der bisherigen Version weiter", e)
            updateError = Requirements.explain(e)
        } finally { staged = null }
    }

    /** Beendet Home Assistant für das Update. Jeder Prozess bekommt das Stopp-Signal nur einmal, nach 90 s wird es hart. */
    private fun stopHaForUpdate() {
        AppLog.setStatus(tr("Update: Home Assistant wird beendet…", "Update: stopping Home Assistant…"))
        val asked = HashSet<Int>()
        var end = System.currentTimeMillis() + STOP_WAIT_MS
        while (updateRequested && !stopping && worker?.isAlive == true) {
            haPids().filter { asked.add(it) }.forEach { android.os.Process.sendSignal(it, 15) }
            if (System.currentTimeMillis() > end) {
                AppLog.i("Update: Home Assistant beendet sich nicht – wird hart beendet")
                haPids().forEach { android.os.Process.sendSignal(it, 9) }
                process?.destroy()
                end = System.currentTimeMillis() + STOP_WAIT_MS
            }
            Thread.sleep(500)
        }
    }

    /** Zigbee und Fernzugriff laufen im Home-Assistant-Linux – vor dem Austauschen anhalten. */
    private fun stopGuests() {
        zigbee?.let { z ->
            z.stop()
            var i = 0
            while (z.running && i++ < 180) Thread.sleep(500)
            // Hängt noch etwas (z. B. am ESP), startet danach ein frisches Objekt
            if (z.running) zigbee = null
        }
        Remote.stop()
    }

    private fun startGuests() {
        if (stopping) return
        startZigbeeIfEnabled()
        Remote.startIfEnabled(paths)
    }

    /**
     * Einrichten; lief Home Assistant hier schon einmal, wird nach einem Fehler (z. B. kein Netz) immer wieder
     * neu versucht. Sonst bliebe es nach einem abgebrochenen Update aus, ohne dass jemand am Gerät ist.
     */
    private fun installWithRetry(inst: ImageInstaller) {
        var n = 0
        while (true) {
            try { inst.install(); return } catch (e: InterruptedException) { throw e } catch (e: Throwable) {
                if (stopping || !paths.wasSetUp()) throw e
                val wait = RETRY_S.getOrElse(n++) { 900L }
                AppLog.e("Einrichtung unterbrochen, neuer Versuch in ${wait}s", e)
                AppLog.setStatus(Requirements.explain(e) + tr(" Neuer Versuch in ${wait}s.", " Retrying in ${wait}s."))
                Thread.sleep(wait * 1000)
            }
        }
    }

    /** Die neue Version ist nie gestartet: zurück zur vorigen. */
    private fun rollBack(swap: SystemSwap, proot: Proot) {
        AppLog.e("Die neue Version von Home Assistant startet nicht – zurück zur vorigen")
        stopGuests()
        swap.rollback()
        proot.writeHelperScripts()
        updateError = tr("Die neue Version ist nicht gestartet, die vorige läuft wieder.", "The new version did not start, the previous one is running again.")
        startGuests()
    }

    /** Neue Version einsetzen. /config (Einstellungen) bleibt, das Programm wird ersetzt. */
    private fun doUpdate(inst: ImageInstaller, proot: Proot, swap: SystemSwap) {
        try {
            stopGuests()
            if (swap.newMarker.exists()) {
                AppLog.setStatus(tr("Update: neue Version wird eingesetzt…", "Update: switching to the new version…"))
                swap.activate()
            } else {
                // Zu wenig Platz für zwei Versionen: die alte wird ersetzt
                paths.installedMarker.delete()
                installWithRetry(inst)
            }
            proot.writeHelperScripts()
            IntegrationInstaller.install(applicationContext, paths)
            AppLog.i("Update: fertig")
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Throwable) {
            AppLog.e("Update fehlgeschlagen", e)
            updateError = Requirements.explain(e)
            try { swap.recover() } catch (e2: Exception) { AppLog.e("Umschalten konnte nicht zu Ende geführt werden", e2) }
        } finally {
            updating = false
        }
        startGuests()
        Thread({ api?.checkNow() }, "update-check-now").start()
    }

    private val statusListener: (String) -> Unit = { s ->
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(s))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, notification(AppLog.status))
        if (worker?.isAlive != true) {
            stopping = false
            running = true
            acquireLocks()
            worker = Thread({ runLoop() }, "ha-worker").apply { start() }
        } else if (intent?.action == ACTION_START) {
            retryNow = true   // wartet er nach Abstürzen auf den nächsten Versuch: gleich starten
        } else if (intent?.action == ACTION_ZIGBEE) {
            Thread({ startZigbeeIfEnabled() }, "zigbee-start").start()
        }
        return START_STICKY
    }

    private fun runLoop() {
        try {
            val swap = SystemSwap(paths.files)
            swap.recover()   // Gerät ging mitten im Umschalten aus
            val inst = ImageInstaller(paths).also { installer = it }
            if (!inst.isInstalled()) {
                AppLog.i(if (paths.wasSetUp()) "Home Assistant ist nicht vollständig – die Einrichtung wird fortgesetzt"
                    else "Erster Start – Home Assistant wird eingerichtet. Das dauert eine Weile.")
                installWithRetry(inst)
            }
            val proot = Proot(paths)
            proot.writeHelperScripts()
            AppLog.i(paths.sdBackupDir()?.let { "SD-Karte gefunden – Backups möglich unter ${Paths.SD_MOUNT}" }
                ?: "Keine SD-Karte gefunden")
            killLeftovers()
            IntegrationInstaller.install(applicationContext, paths)
            startZigbeeIfEnabled()
            // ESPHome Builder (standardmäßig aus) läuft in seinem eigenen Linux neben Home Assistant
            try { EspHome.startIfEnabled(applicationContext, paths) } catch (e: Exception) { AppLog.e("ESPHome: Start fehlgeschlagen", e) }
            // Fernzugriff (Tailscale, standardmäßig aus)
            try { Remote.startIfEnabled(paths) } catch (e: Exception) { AppLog.e("Fernzugriff: Start fehlgeschlagen", e) }

            var crashes = 0
            while (!stopping) {
                while (paused && !stopping) Thread.sleep(300)
                if (stopping) break
                if (updateRequested) {
                    updateRequested = false
                    crashes = 0
                    doUpdate(inst, proot, swap)
                    if (stopping) break
                }
                // Nach einem abgebrochenen Update fehlt die Markierung – dann erst fertig einrichten
                if (!inst.isInstalled()) { AppLog.i("Einrichtung wird fortgesetzt"); installWithRetry(inst); proot.writeHelperScripts() }
                AppLog.setStatus(tr("Home Assistant startet…", "Home Assistant is starting…"))
                val started = System.currentTimeMillis()
                val code = try { runHa(proot) } catch (e: java.io.InterruptedIOException) { throw e } catch (e: java.io.IOException) {
                    if (!stopping) AppLog.e("Home Assistant ließ sich nicht starten", e)
                    -1
                }
                if (stopping) break
                if (updateRequested) continue
                if (paused) { AppLog.i("Home Assistant beendet (Code $code), warte auf die Installation der neuen App-Version"); continue }
                val ranFor = (System.currentTimeMillis() - started) / 1000
                if (code == 100) { // HA möchte neu starten (Oberfläche: "Home Assistant neu starten")
                    AppLog.i("Home Assistant startet auf eigenen Wunsch neu")
                    continue
                }
                if (code == 0) { // sauber heruntergefahren (Aktion homeassistant.stop) → aus bleiben
                    AppLog.i("Home Assistant wurde heruntergefahren")
                    stopping = true
                    zigbee?.stop()
                    EspHome.stopAll()
                    Remote.stop()
                    main.post { releaseLocks(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
                    break
                }
                AppLog.e("Home Assistant beendet (Code $code) nach ${ranFor}s")
                crashes = if (ranFor > CrashPause.STABLE_S) 0 else crashes + 1
                if (crashes >= 3 && swap.hasOld()) {
                    rollBack(swap, proot)
                    crashes = 0
                    continue
                }
                val wait = CrashPause.seconds(crashes)
                if (crashes >= CrashPause.MANY) {
                    val at = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(System.currentTimeMillis() + wait * 1000))
                    AppLog.setStatus(tr("Home Assistant stürzt immer wieder ab – neuer Versuch um $at", "Home Assistant keeps crashing – next attempt at $at"))
                    notifyCrashes()
                } else AppLog.i("Neustart in ${wait}s")
                waitForRetry(wait)
                if (!stopping) killLeftovers()   // sonst verweigert HA den Start
            }
        } catch (e: InterruptedException) {
            AppLog.i("Abgebrochen")
        } catch (e: java.io.InterruptedIOException) {
            AppLog.i("Abgebrochen")
        } catch (e: Throwable) {
            AppLog.e("Fehler im Ablauf", e)
            AppLog.setStatus(Requirements.explain(e))
        } finally {
            if (stopping && AppLog.status != St.STOPPED) AppLog.setStatus(St.STOPPED)
            if (updateRequested) { updateRequested = false; updating = false }
            running = false
        }
    }

    private fun runHa(proot: Proot): Int {
        val cmd = proot.command(listOf("python3", "-m", "homeassistant", "--config", "/config"))
        AppLog.i("Starte: python3 -m homeassistant --config /config")
        val pb = ProcessBuilder(cmd).redirectErrorStream(true).directory(paths.files)
        pb.environment().putAll(proot.hostEnv())
        val p = pb.start()
        process = p
        watchReady(p)
        p.inputStream.bufferedReader().useLines { lines -> for (line in lines) AppLog.raw(line) }
        return p.waitFor()
    }

    /** Meldet "Home Assistant läuft", sobald die Oberfläche antwortet (HA schreibt das nicht ins Protokoll). */
    private fun watchReady(p: Process) {
        Thread({
            while (p.isAlive && !stopping) {
                try {
                    val c = java.net.URL("http://127.0.0.1:8123/manifest.json").openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 2000; c.readTimeout = 4000
                    val code = c.responseCode
                    c.disconnect()
                    if (code in 200..499) {
                        if (p.isAlive && !stopping) {
                            AppLog.setStatus(St.RUNNING)
                            // Die Version läuft: eine nach dem Update aufgehobene vorige wird nicht mehr gebraucht
                            try { SystemSwap(paths.files).confirm() } catch (e: Exception) { AppLog.e("Vorige Version konnte nicht gelöscht werden", e) }
                            // Erst wenn es auch stabil läuft, ist der Hinweis auf Abstürze erledigt
                            try { Thread.sleep(CrashPause.STABLE_S * 1000) } catch (_: InterruptedException) { return@Thread }
                            if (p.isAlive) clearCrashNote()
                        }
                        return@Thread
                    }
                } catch (_: Exception) {}
                try { Thread.sleep(3000) } catch (_: InterruptedException) { return@Thread }
            }
        }, "ha-ready").apply { isDaemon = true; start() }
    }

    @Volatile private var retryNow = false

    /** Wartet bis zum nächsten Versuch; „Start“, ein Update oder das Stoppen beenden die Pause sofort. */
    private fun waitForRetry(seconds: Long) {
        retryNow = false
        val end = android.os.SystemClock.elapsedRealtime() + seconds * 1000
        while (!stopping && !updateRequested && !retryNow && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(500)
    }

    /** Hinweis am Gerät, dass Home Assistant nicht hochkommt. Bleibt, bis es wieder stabil läuft. */
    private fun notifyCrashes() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CRASH_CHANNEL, tr("Home Assistant ausgefallen", "Home Assistant down"), NotificationManager.IMPORTANCE_HIGH))
            nm.notify(CRASH_NOTIF_ID, Notification.Builder(this, CRASH_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_hapocket)
                .setContentTitle(tr("Home Assistant stürzt immer wieder ab", "Home Assistant keeps crashing"))
                .setContentText(tr("HA-Pocket versucht es weiter. Tippen für das Protokoll.", "HA-Pocket keeps trying. Tap for the log."))
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .setOnlyAlertOnce(true)
                .build())
        } catch (e: Exception) { AppLog.e("Hinweis auf Abstürze nicht möglich", e) }
    }

    private fun clearCrashNote() {
        try { getSystemService(NotificationManager::class.java).cancel(CRASH_NOTIF_ID) } catch (_: Exception) {}
    }

    /** Beendet eine übrig gebliebene HA-Instanz (z. B. nach App-Update), sonst verweigert HA den Start. */
    private fun killLeftovers() {
        if (haPids().isEmpty()) return
        AppLog.i("Alte Home-Assistant-Instanz läuft noch – wird beendet")
        haPids().forEach { android.os.Process.sendSignal(it, 15) }
        val end = System.currentTimeMillis() + 45_000
        while (haPids().isNotEmpty() && System.currentTimeMillis() < end) Thread.sleep(500)
        haPids().forEach { android.os.Process.sendSignal(it, 9) }
    }

    private fun shutdown() {
        stopping = true
        installer?.cancelled = true
        staged?.cancelled = true
        AppLog.setStatus(tr("Wird gestoppt…", "Stopping…"))
        clearCrashNote()
        Thread {
            process?.let { p ->
                // SIGTERM direkt an Python, damit HA sauber herunterfährt (Datenbank schließen usw.).
                // p.destroy() träfe nur proot, das Python dann hart beendet.
                val pids = haPids()
                pids.forEach { android.os.Process.sendSignal(it, 15) }
                AppLog.i("Stopp-Signal an Home Assistant gesendet (${pids.size} Prozess(e))")
                if (pids.isEmpty() || !p.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) {
                    p.destroy()
                    if (!p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
                }
                haPids().forEach { android.os.Process.sendSignal(it, 9) } // nichts darf übrig bleiben
            }
            try { zigbee?.stop() } catch (_: Exception) {}
            try { EspHome.stopAll() } catch (_: Exception) {}
            try { Remote.stop() } catch (_: Exception) {}
            worker?.interrupt()
            releaseLocks()
            running = false
            if (AppLog.status != St.STOPPED) AppLog.setStatus(St.STOPPED)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }.start()
    }

    /** Prozess-Nummern des laufenden Home Assistant (python3 -m homeassistant). */
    private fun haPids(): List<Int> =
        (java.io.File("/proc").listFiles() ?: emptyArray()).mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            val cmd = try { java.io.File(dir, "cmdline").readText().split('\u0000') } catch (_: Exception) { return@mapNotNull null }
            if (cmd.firstOrNull()?.contains("python") == true && "homeassistant" in cmd) pid else null
        }

    override fun onDestroy() {
        if (instance === this) instance = null
        try { api?.stop() } catch (_: Exception) {}
        try { WakeWord.stop() } catch (_: Exception) {}
        try { WriteMeter.save(this) } catch (_: Exception) {}
        try { Motion.stop() } catch (_: Exception) {}
        AppLog.unlistenStatus(statusListener)
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        val pm = getSystemService(PowerManager::class.java)
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HAPocket::ha").apply { setReferenceCounted(false); acquire() }
        val wm = applicationContext.getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION")
        wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "HAPocket::wifi").apply { setReferenceCounted(false); acquire() }
        multicast = wm.createMulticastLock("HAPocket::mdns").apply { setReferenceCounted(false); acquire() } // für Geräte-Erkennung
    }

    private fun releaseLocks() {
        try { wake?.release() } catch (_: Exception) {}
        try { wifi?.release() } catch (_: Exception) {}
        try { multicast?.release() } catch (_: Exception) {}
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("HA-Pocket")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_hapocket)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }
}
