package de.drsilv.hapocket

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Startet Home Assistant nach dem Einschalten des Handys automatisch (wenn schon eingerichtet). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Paths(ctx).installedMarker.exists()) {
            HaService.start(ctx)
        }
    }
}
