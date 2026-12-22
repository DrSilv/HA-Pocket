package de.drsilv.hapocket

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Startet Home Assistant nach dem Einschalten des Handys und nach einem App-Update automatisch (wenn schon eingerichtet). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val wanted = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        // Auch ohne Markierung starten, wenn ein Update abgebrochen ist – der Dienst bringt es dann zu Ende
        if (wanted && Paths(ctx).let { it.installedMarker.exists() || it.wasSetUp() }) {
            HaService.start(ctx)
        }
    }
}
