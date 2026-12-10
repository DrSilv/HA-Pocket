package de.drsilv.hapocket

import java.io.File
import java.util.TimeZone

/**
 * Baut den Befehl, mit dem ein Programm im Linux-Ordner gestartet wird (über proot).
 * Die Optionen entsprechen dem, was proot-distro in Termux verwendet.
 */
class Proot(
    private val p: Paths,
    // Standard: das Home-Assistant-Linux. Für ESPHome siehe [forEsphome].
    private val rootfs: File = p.rootfs,
    private val envFile: File = p.envFile,
    private val configDir: File = p.config,
    private val extraBinds: List<Pair<File, String>> = emptyList(),
    private val withSd: Boolean = true,
) {
    companion object {
        /**
         * ESPHome-Linux: /config = config/esphome (Geräte-Dateien, kommen mit ins HA-Backup),
         * /cache und /build außerhalb von /config (Werkzeuge und Bau-Ergebnisse, mehrere hundert MB).
         * Das entrypoint.sh des Images nimmt /cache und /build von selbst, wenn es die Ordner gibt.
         */
        fun forEsphome(p: Paths) = Proot(
            p, p.esphomeRootfs, p.esphomeEnv, p.esphomeConfig,
            listOf(File(p.esphomeData, "cache") to "/cache", File(p.esphomeData, "build") to "/build"),
            withSd = false,
        )
    }


    fun hostEnv(): Map<String, String> {
        val env = linkedMapOf(
            "LD_LIBRARY_PATH" to p.nativeLibs.path,
            "PROOT_LOADER" to p.prootLoader.path,
            "PROOT_TMP_DIR" to p.prootTmp.path,
        )
        // Auf alten Kerneln (vor 4.8, z. B. Android 8 mit 3.18) stürzt proot mit eingeschalteter
        // seccomp-Beschleunigung ab: assertion "IS_IN_SYSENTER(tracee)" failed. Ohne ist es
        // langsamer, läuft aber stabil.
        if (oldKernel()) env["PROOT_NO_SECCOMP"] = "1"
        return env
    }

    private fun oldKernel(): Boolean {
        val v = (System.getProperty("os.version") ?: "").split('.', '-')
        val major = v.getOrNull(0)?.toIntOrNull() ?: return false
        val minor = v.getOrNull(1)?.toIntOrNull() ?: 0
        return major < 4 || (major == 4 && minor < 8)
    }

    /** Programm-Umgebung im Linux: aus dem Image plus ein paar Ergänzungen. */
    fun guestEnv(): List<String> {
        val env = linkedMapOf<String, String>()
        if (envFile.exists()) envFile.readLines().filter { '=' in it }.forEach {
            env[it.substringBefore('=')] = it.substringAfter('=')
        }
        env.putIfAbsent("PATH", "/usr/local/bin:/usr/local/sbin:/usr/sbin:/usr/bin:/sbin:/bin")
        env["HOME"] = "/root"
        env["LANG"] = env["LANG"] ?: "C.UTF-8"
        env["TZ"] = TimeZone.getDefault().id
        env["TMPDIR"] = "/tmp"
        // Pakete, die HA für Zusatz-Integrationen nachlädt, als echte Kopien ablegen: uv legt sonst
        // harte Links auf seinen Zwischenordner an, proot (--link2symlink) macht daraus Verknüpfungen,
        // und nach dem Aufräumen des Zwischenordners sind sie tot (gefunden beim Leffi-Umzug 02.12.).
        env["UV_LINK_MODE"] = "copy"
        return env.map { "${it.key}=${it.value}" }
    }

    fun command(inner: List<String>, cwd: String = "/config"): List<String> {
        prepare()
        val args = mutableListOf(
            p.proot.path,
            "--kill-on-exit",
            "--link2symlink",
            "--sysvipc",
            "-L",
            "--kernel-release=\\Linux\\localhost\\6.2.1-HAPocket\\#1 SMP PREEMPT_DYNAMIC\\aarch64\\localdomain\\-1\\",
            "-0",
            "--rootfs=${rootfs.path}",
            "--cwd=$cwd",
            "--bind=/dev",
            "--bind=/proc",
            "--bind=/sys",
            "--bind=/dev/urandom:/dev/random",
            "--bind=/proc/self/fd:/dev/fd",
            "--bind=/proc/self/fd/0:/dev/stdin",
            "--bind=/proc/self/fd/1:/dev/stdout",
            "--bind=/proc/self/fd/2:/dev/stderr",
            "--bind=${p.shm.path}:/dev/shm",
            "--bind=${configDir.path}:/config",
        )
        for ((dir, target) in extraBinds) { dir.mkdirs(); args += "--bind=${dir.path}:$target" }
        // SD-Karte (falls eingelegt) für Backups einblenden – die Erweiterung bietet sie als Speicherort an
        if (withSd) p.sdBackupDir()?.let { args += "--bind=${it.path}:${Paths.SD_MOUNT}" }
        // Android sperrt einige /proc-Dateien – dann Ersatzdateien einblenden
        for ((name, content) in fakeProcFiles()) {
            val real = File("/proc/$name")
            val readable = try { real.readText().isNotEmpty() } catch (_: Exception) { false }
            if (!readable) {
                val f = File(p.fakeProc, name.replace('/', '_'))
                if (!f.exists()) f.writeText(content)
                args += "--bind=${f.path}:/proc/$name"
            }
        }
        args += "/usr/bin/env"
        args += "-i"
        args += guestEnv()
        args += inner
        return args
    }

    fun prepare() {
        listOf(p.prootTmp, p.shm, p.fakeProc, p.config, configDir, p.bin).forEach { it.mkdirs() }
        try { android.system.Os.chmod(p.shm.path, 0x3ff) } catch (_: Exception) {}
    }

    /** Schreibt files/bin/ha-shell: damit kann man per `adb shell run-as` ins Linux. */
    fun writeHelperScripts() {
        prepare()
        val q = { s: String -> "'" + s.replace("'", "'\\''") + "'" }
        // export statt "env VAR=… programm": Der App-Pfad enthält "==", das hält env für eine Zuweisung
        val env = hostEnv().entries.joinToString("") { "export ${it.key}=${q(it.value)}\n" }
        val base = command(emptyList()).joinToString(" ") { q(it) }
        val script = File(p.bin, "ha-shell")
        script.writeText(
            "#!/system/bin/sh\n" +
            "# Startet einen Befehl im HA-Pocket-Linux. Ohne Argumente: Shell.\n" +
            "if [ \$# -eq 0 ]; then set -- /bin/sh -l; fi\n" +
            env +
            "exec $base \"\$@\"\n"
        )
        script.setExecutable(true, false)
    }

    private fun fakeProcFiles(): Map<String, String> = mapOf(
        "loadavg" to "0.12 0.07 0.02 2/165 765\n",
        "uptime" to "124.08 932.80\n",
        "version" to "Linux version 6.2.1-HAPocket (proot@hapocket) #1 SMP PREEMPT_DYNAMIC\n",
        "stat" to buildString {
            val n = Runtime.getRuntime().availableProcessors()
            append("cpu  ${31 * n} 0 ${226 * n} ${12027 * n} 82 10 4 9 0 0\n")
            for (i in 0 until n) append("cpu$i 31 0 226 12027 82 10 4 9 0 0\n")
            append("intr 0\nctxt 140223\nbtime 1680020856\nprocesses 772\nprocs_running 2\nprocs_blocked 0\nsoftirq 0 0 0 0 0 0 0 0 0 0 0\n")
        },
        "vmstat" to "nr_free_pages 1743136\nnr_inactive_anon 179281\nnr_active_anon 7183\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n",
        "sys/kernel/cap_last_cap" to "40\n",
        "sys/fs/inotify/max_user_watches" to "4096\n",
        // HA prüft im offiziellen Image, ob diese Datei existiert, um "Host-Netzwerk" zu erkennen.
        // Android sperrt sie für Apps → falsche Reparaturmeldung "docker_host_network".
        // Wir nutzen das Netz des Handys direkt, also ist Host-Netzwerk korrekt.
        "sys/net/ipv4/ip_forward" to "0\n",
        // pyroute2 liest das beim Import; ohne die Datei gibt es bei jedem Start zwei Warnungen
        "net/psched" to "000003e8 00000040 000f4240 3b9aca00\n",
    )
}
