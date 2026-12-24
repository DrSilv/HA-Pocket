package de.drsilv.hapocket

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * Tauscht das Home-Assistant-Linux beim Update aus, ohne dass zwischendurch keines da ist.
 *
 * Die neue Version wird komplett nach `rootfs-new` geladen, während die alte weiterläuft. Erst dann wird
 * umbenannt: `rootfs` → `rootfs-old`, `rootfs-new` → `rootfs`. Die alte Version bleibt liegen, bis die neue
 * einmal geantwortet hat ([confirm]); startet die neue nicht, geht es mit [rollback] zurück.
 *
 * Geht das Gerät mitten im Umbenennen aus, macht [recover] beim nächsten Start dort weiter
 * (die Datei `system-swap` sagt, wohin getauscht wird).
 */
class SystemSwap(private val dir: File) {

    companion object {
        private const val ENV = "image-env.txt"
        private const val STATE = "install-state.json"
        private const val MARKER = "installed.txt"
        /** Reihenfolge zählt: Die Markierung kommt zuletzt. */
        private val NAMES = listOf(ENV, STATE, MARKER)
        private const val GB = 1024L * 1024 * 1024

        /** Ordner löschen, ohne Verknüpfungen zu folgen (deleteRecursively von Kotlin folgt ihnen). */
        fun deleteTree(f: File) {
            if (!Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
            Files.walkFileTree(f.toPath(), object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(d: Path, a: BasicFileAttributes): FileVisitResult {
                    d.toFile().setWritable(true); d.toFile().setExecutable(true)
                    return FileVisitResult.CONTINUE
                }
                override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                    Files.deleteIfExists(p); return FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(d: Path, e: IOException?): FileVisitResult {
                    Files.deleteIfExists(d); return FileVisitResult.CONTINUE
                }
            })
        }
    }

    private val rootfs = File(dir, "rootfs")
    private val old = File(dir, "rootfs-old")
    private val trash = File(dir, "rootfs-trash")
    private val flag = File(dir, "system-swap")

    val newRootfs = File(dir, "rootfs-new")
    val newEnv = File(dir, "$ENV.new")
    val newState = File(dir, "$STATE.new")
    val newMarker = File(dir, "$MARKER.new")

    /** Reicht der Platz für zwei Versionen nebeneinander? Ein angefangener Download zählt mit. */
    fun fits(freeBytes: Long): Boolean = freeBytes >= if (newState.exists()) 3 * GB / 2 else 3 * GB

    /** Angefangene neue Version verwerfen. */
    fun dropNew() {
        newMarker.delete(); newState.delete(); newEnv.delete()
        deleteTree(newRootfs)
    }

    /** Neue Version einsetzen. Kein Programm darf mehr aus dem alten Ordner laufen. */
    fun activate() {
        check(newMarker.exists() && newRootfs.isDirectory) { tr("Die neue Version ist nicht vollständig", "The new version is incomplete") }
        deleteTree(old)
        flag.writeText("new")
        finish()
    }

    /** Liegt die vorige Version noch da (die neue hat also noch nie geantwortet)? */
    fun hasOld(): Boolean = old.isDirectory && File(dir, "$MARKER.old").exists()

    /** Zurück zur vorigen Version. */
    fun rollback() {
        check(hasOld()) { tr("Keine vorige Version vorhanden", "No previous version available") }
        deleteTree(trash)
        flag.writeText("old")
        finish()
        deleteTree(trash)
    }

    /** Die neue Version läuft: vorige löschen. */
    fun confirm() {
        if (flag.exists()) return
        if (old.exists()) { deleteTree(trash); move(old, trash) }
        NAMES.forEach { File(dir, "$it.old").delete() }
        deleteTree(trash)
    }

    /** Beim Start der App: einen unterbrochenen Tausch zu Ende bringen. */
    fun recover() { if (flag.exists()) finish() }

    private fun finish() {
        if (flag.readText().trim() == "old") {
            if (old.exists()) {
                if (rootfs.exists()) { deleteTree(trash); move(rootfs, trash) }
                move(old, rootfs)
            }
            take("old")
        } else {
            if (newRootfs.exists()) {
                if (rootfs.exists()) {
                    NAMES.forEach { n -> File(dir, n).let { if (it.exists()) it.copyTo(File(dir, "$n.old"), overwrite = true) } }
                    move(rootfs, old)
                }
                move(newRootfs, rootfs)
            }
            take("new")
        }
        flag.delete()
    }

    private fun take(suffix: String) =
        NAMES.forEach { n -> File(dir, "$n.$suffix").let { if (it.exists()) move(it, File(dir, n)) } }

    private fun move(from: File, to: File) {
        if (from.isDirectory) Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
        else Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
