package com.cuervo.bouclier

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService

/** Relance le bouclier après un redémarrage du téléphone ou une mise à jour. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs.isEnabled(context)) return
        if (VpnService.prepare(context) != null) return
        try {
            context.startService(
                Intent(context, ShieldVpnService::class.java).setAction(ShieldVpnService.ACTION_START)
            )
        } catch (_: Exception) {
        }
    }
}
