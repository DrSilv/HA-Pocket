package de.drsilv.hapocket

import android.content.Context
import java.io.File

/** Alle Ordner an einem Ort. Basis: /data/data/de.drsilv.hapocket/files */
class Paths(ctx: Context) {
    private val appCtx: Context = ctx.applicationContext
    val files: File = ctx.filesDir
    val nativeLibs = File(ctx.applicationInfo.nativeLibraryDir)
    val proot = File(nativeLibs, "libproot.so")
    val prootLoader = File(nativeLibs, "libproot-loader.so")

    val rootfs = File(files, "rootfs")
    val config = File(files, "config")          // Home-Assistant-Konfiguration (/config im Linux)
    val downloads = File(ctx.cacheDir, "layers")
    val prootTmp = File(files, "proot-tmp")
    val shm = File(files, "shm")
    val fakeProc = File(files, "fakeproc")
    val bin = File(files, "bin")                // Hilfsskripte für die Diagnose per adb

    val stateFile = File(files, "install-state.json")
    val envFile = File(files, "image-env.txt")
    val installedMarker = File(files, "installed.txt")

    // ESPHome Builder: eigenes kleines Linux (offizielles ESPHome-Image, Debian), getrennt von Home Assistant.
    // Die Geräte-Dateien (*.yaml) liegen in /config/esphome und kommen so mit ins HA-Backup; Werkzeuge und
    // Bau-Ergebnisse (mehrere hundert MB) liegen außerhalb von /config, damit die Backups klein bleiben.
    val esphomeRootfs = File(files, "esphome-rootfs")
    val esphomeData = File(files, "esphome-data")       // /cache (Werkzeuge) und /build (Bau-Ergebnisse)
    val esphomeConfig = File(config, "esphome")         // /config im ESPHome-Linux
    val esphomeState = File(files, "esphome-install-state.json")
    val esphomeEnv = File(files, "esphome-image-env.txt")
    val esphomeInstalled = File(files, "esphome-installed.txt")
    val esphomeEnabled = File(files, "esphome-enabled")

    /**
     * Backup-Ordner auf einer eingelegten SD-Karte (App-eigener Bereich, braucht keine Erlaubnis), oder null.
     * Im Linux erscheint er als [SD_MOUNT]. Achtung: Android löscht den Ordner beim Deinstallieren der App.
     */
    fun sdBackupDir(): File? = try {
        appCtx.getExternalFilesDirs(null).filterNotNull().firstOrNull {
            android.os.Environment.isExternalStorageRemovable(it) &&
                android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED
        }?.let { File(it, "backups").apply { mkdirs() } }?.takeIf { it.isDirectory && it.canWrite() }
    } catch (_: Exception) { null }

    companion object {
        const val SD_MOUNT = "/media/hapocket_sd"
    }
}
