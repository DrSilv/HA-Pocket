package de.drsilv.hapocket

import java.util.Locale

/**
 * Zweisprachige Texte der App: Deutsch auf deutschen Geräten, sonst Englisch.
 * Bewusst ohne strings.xml – der deutsche Text steht so direkt neben dem englischen.
 * Gilt auch für Protokollzeilen (AppLog.i/e) und Fehlermeldungen: neue Texte immer mit tr(…) anlegen.
 */
object I18n {
    val de: Boolean get() = Locale.getDefault().language == "de"
}

fun tr(de: String, en: String): String = if (I18n.de) de else en

/** Zustände, die an mehreren Stellen verglichen werden. */
object St {
    val RUNNING: String get() = tr("Home Assistant läuft", "Home Assistant is running")
    val STOPPED: String get() = tr("Gestoppt", "Stopped")
}
