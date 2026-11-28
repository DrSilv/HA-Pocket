package de.drsilv.hapocket

import android.content.Context
import java.io.File

/** Alle Ordner an einem Ort. Basis: /data/data/de.drsilv.hapocket/files */
class Paths(ctx: Context) {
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
}
