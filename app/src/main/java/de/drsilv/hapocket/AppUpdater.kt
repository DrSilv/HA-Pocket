package de.drsilv.hapocket

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Update der App selbst (nicht von Home Assistant).
 *
 * Quelle: GitHub-Release "aktuell" mit HA-Pocket.apk und version.json (Nummer + SHA-256).
 * Vor dem Installieren wird geprüft: Prüfsumme stimmt UND die neue APK ist mit demselben Schlüssel
 * signiert wie die installierte App. Android verlangt bei Apps außerhalb eines Stores immer eine
 * Bestätigung am Gerät – die App öffnet dafür den System-Dialog (oder eine Benachrichtigung).
 *
 * Solange das Repository privat ist, ist die Quelle nicht erreichbar ([lastError]).
 */
object AppUpdater {
    private const val BASE = "https://github.com/DrSilv/HA-Pocket/releases/download/aktuell"
    private const val CHANNEL = "update"
    private const val NOTIF_ID = 7
    private const val ACTION_RESULT = "de.drsilv.hapocket.UPDATE_RESULT"

    @Volatile var latestCode: Long = 0; private set
    @Volatile var latestName: String = ""; private set
    @Volatile var lastError: String? = null; private set
    @Volatile var busy = false; private set
    private var latestSha = ""

    fun installedCode(ctx: Context): Long {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }

    fun installedName(ctx: Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }

    fun updateAvailable(ctx: Context) = latestCode > installedCode(ctx)

    /** Kleine Abfrage: gibt es eine neuere Version? (blockiert – nicht im UI-Thread aufrufen) */
    fun check(ctx: Context): Boolean {
        return try {
            // Wechselnde Zahl + no-cache: GitHub gibt version.json nach einem neuen Bau sonst noch
            // einige Minuten in der alten Fassung aus (02.12. am Lenovo gesehen).
            val j = JSONObject(httpGet("$BASE/version.json?t=${System.currentTimeMillis()}", noCache = true)
                .toString(Charsets.UTF_8))
            latestCode = j.getLong("versionCode")
            latestName = j.optString("versionName", "0.1.$latestCode")
            latestSha = j.getString("sha256").lowercase()
            lastError = null
            if (updateAvailable(ctx)) AppLog.i(tr("App-Update verfügbar: ${installedName(ctx)} → $latestName", "App update available: ${installedName(ctx)} → $latestName"))
            updateAvailable(ctx)
        } catch (e: Exception) {
            lastError = if (e is IOException && e.message?.contains("404") == true)
                tr("Update-Server nicht erreichbar (Repository privat?)", "Update server not reachable (repository private?)") else tr("Update-Prüfung fehlgeschlagen: ", "Update check failed: ") + e.message
            false
        }
    }

    /** Lädt, prüft und übergibt an den Android-Installer. Läuft im Hintergrund. */
    fun downloadAndInstall(ctx: Context) {
        if (busy) return
        busy = true
        Thread({
            try {
                if (!check(ctx)) { AppLog.i(lastError ?: tr("App ist aktuell", "App is up to date")); return@Thread }
                if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                    AppLog.i(tr("Update: bitte „Unbekannte Apps installieren“ für HA-Pocket erlauben", "Update: please allow “Install unknown apps” for HA-Pocket"))
                    notify(ctx, tr("Update: Erlaubnis nötig", "Update: permission needed"), tr("Tippen und „Unbekannte Apps installieren“ für HA-Pocket erlauben.", "Tap and allow “Install unknown apps” for HA-Pocket."),
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                    return@Thread
                }
                AppLog.i(tr("Update: lade HA-Pocket $latestName …", "Update: downloading HA-Pocket $latestName …"))
                val f = File(ctx.cacheDir, "update.apk")
                f.writeBytes(httpGet("$BASE/HA-Pocket.apk"))
                val sha = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
                if (sha != latestSha) throw IOException(tr("Prüfsumme stimmt nicht – Update verworfen", "Checksum does not match – update discarded"))
                if (!sameSigner(ctx, f)) throw IOException(tr("Signatur passt nicht zur installierten App – Update verworfen", "Signature does not match the installed app – update discarded"))
                AppLog.i(tr("Update: geprüft, übergebe an Android", "Update: verified, handing over to Android"))
                install(ctx, f)
            } catch (e: Exception) {
                AppLog.e(tr("Update fehlgeschlagen", "Update failed"), e)
            } finally {
                busy = false
            }
        }, "app-update").start()
    }

    private fun httpGet(url: String, noCache: Boolean = false): ByteArray {
        var u = url
        repeat(5) {
            val c = (URL(u).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15000; readTimeout = 60000
                setRequestProperty("User-Agent", "HA-Pocket")
                if (noCache) { useCaches = false; setRequestProperty("Cache-Control", "no-cache") }
            }
            val code = c.responseCode
            if (code in 300..399) { u = URL(URL(u), c.getHeaderField("Location")).toString(); c.disconnect(); return@repeat }
            if (code != 200) { c.disconnect(); throw IOException("HTTP $code") }
            return c.inputStream.use { it.readBytes() }.also { c.disconnect() }
        }
        throw IOException(tr("Zu viele Weiterleitungen", "Too many redirects"))
    }

    @Suppress("DEPRECATION")
    private fun sameSigner(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        fun sigs(info: android.content.pm.PackageInfo?): Set<String> {
            if (info == null) return emptySet()
            val list = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.toList() ?: emptyList()
            else info.signatures?.toList() ?: emptyList()
            return list.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
        }
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val mine = sigs(pm.getPackageInfo(ctx.packageName, flag))
        val theirs = sigs(pm.getPackageArchiveInfo(apk.path, flag))
        val pkgOk = pm.getPackageArchiveInfo(apk.path, 0)?.packageName == ctx.packageName
        if (!pkgOk || mine.isEmpty()) return false
        // Android vor 13 liest bei einer heruntergeladenen APK, die nur nach Schema v2/v3 signiert ist,
        // keine Signatur aus (am Lenovo mit Android 10 gesehen, 02.12.). Dann bleibt die Prüfung bei
        // Android selbst: Es installiert ein Update nur mit demselben Schlüssel. Die SHA-256 aus
        // version.json ist zu diesem Zeitpunkt schon geprüft.
        if (theirs.isEmpty()) {
            AppLog.i(tr("Update: Signatur der neuen APK hier nicht lesbar – Android prüft sie beim Installieren", "Update: signature of the new APK cannot be read here – Android checks it during installation"))
            return true
        }
        return mine == theirs
    }

    private fun install(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("HA-Pocket.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(ctx, id, Intent(ACTION_RESULT).setPackage(ctx.packageName), flags)
            if (!receiverOn) { ctx.applicationContext.registerReceiver(ResultReceiver(), IntentFilter(ACTION_RESULT)); receiverOn = true }
            s.commit(pending.intentSender)
        }
    }

    private const val CONFIRM_WAIT_MS = 180_000L
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val giveUp = Runnable { HaService.resumeAfterInstall() }
    private var receiverOn = false
    @Volatile private var confirming = false
    /** Der Installations-Dialog von Android für die geladene Version. */
    @Volatile private var confirmDialog: Intent? = null

    /**
     * Installations-Dialog öffnen. Mit der Bestätigung beendet Android die ganze App – deshalb wird Home Assistant
     * vorher sauber heruntergefahren (sonst fehlen die letzten Werte, 23.12.2026). Wird nicht installiert, startet
     * es wieder: sofort bei „Abbrechen“, sonst nach [CONFIRM_WAIT_MS]. false = es wartet keine geladene Version.
     */
    fun confirm(ctx: Context): Boolean {
        val dialog = confirmDialog ?: return false
        if (confirming) return true
        confirming = true
        main.removeCallbacks(giveUp)
        Thread({
            try {
                HaService.pauseForInstall()
                ctx.startActivity(dialog)
            } catch (e: Exception) {
                AppLog.e(tr("Update: Installations-Dialog konnte nicht geöffnet werden", "Update: could not open the installation dialog"), e)
                HaService.resumeAfterInstall()
            } finally {
                main.postDelayed(giveUp, CONFIRM_WAIT_MS)
                confirming = false
            }
        }, "app-update-confirm").start()
        return true
    }

    /**
     * Android meldet "Bestätigung nötig" → ist die App gerade zu sehen, den Dialog öffnen. Sonst nur eine
     * Benachrichtigung: Home Assistant soll nicht ausgehen, solange niemand am Gerät ist.
     */
    private class ResultReceiver : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    confirmDialog = confirm
                    notify(ctx, tr("HA-Pocket-Update bereit", "HA-Pocket update ready"), tr("Tippen, um die neue Version zu installieren.", "Tap to install the new version."),
                        Intent(ctx, MainActivity::class.java).putExtra("app_update", true))
                    if (Screen.visible) AppUpdater.confirm(ctx.applicationContext)
                }
                PackageInstaller.STATUS_SUCCESS -> AppLog.i(tr("Update installiert", "Update installed"))
                else -> {
                    AppLog.i(tr("Update nicht installiert: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}", "Update not installed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}"))
                    confirmDialog = null
                    ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
                    main.removeCallbacks(giveUp)
                    HaService.resumeAfterInstall()
                }
            }
        }
    }

    /** Hinweis „neue App-Version“ – Antippen öffnet die App, dort kommt der Update-Dialog. */
    fun notifyAvailable(ctx: Context) {
        val i = Intent(ctx, MainActivity::class.java).putExtra("app_update", true)
        notify(ctx, tr("HA-Pocket $latestName ist da", "HA-Pocket $latestName is available"), tr("Tippen zum Aktualisieren.", "Tap to update."), i)
    }

    private fun notify(ctx: Context, title: String, text: String, target: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("App-Updates", "App updates"), NotificationManager.IMPORTANCE_HIGH))
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val pi = PendingIntent.getActivity(ctx, NOTIF_ID, target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        nm.notify(NOTIF_ID, Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_hapocket)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true).build())
    }
}
