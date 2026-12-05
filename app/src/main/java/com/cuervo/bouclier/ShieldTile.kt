package com.cuervo.bouclier

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Bouton dans le volet rapide (glisser du haut de l'écran). */
class ShieldTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        if (Prefs.isEnabled(this)) {
            Shield.deactivate(this)
        } else if (VpnService.prepare(this) != null) {
            openApp()
        } else {
            Shield.activate(this)
        }
        refresh()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_ACTIVATE, true)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = Prefs.isEnabled(this)
        val count = Prefs.blocked(this).size
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Bouclier"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (on) "$count app${if (count > 1) "s" else ""} coupée${if (count > 1) "s" else ""}" else "Désactivé"
        }
        tile.updateTile()
    }
}
