package com.cuervo.bouclier

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream

/**
 * VPN local : seules les applications coupées sont envoyées dans ce tunnel,
 * et tout ce qui y entre est jeté. Résultat : plus aucune connexion
 * (Wi-Fi ET données mobiles) pour ces apps. Les autres apps ne passent
 * pas par le tunnel et gardent internet normalement.
 */
class ShieldVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.cuervo.bouclier.START"
        const val ACTION_STOP = "com.cuervo.bouclier.STOP"

        @Volatile
        var tunnelUp = false
            private set
    }

    private var iface: ParcelFileDescriptor? = null

    @Volatile
    private var readerToken: Any? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Prefs.isEnabled(this)) {
            closeTunnel()
            stopSelf()
            Shield.notifyChanged(this)
            return START_NOT_STICKY
        }
        applyRules()
        Shield.notifyChanged(this)
        return START_STICKY
    }

    private fun applyRules() {
        val blocked = Prefs.blocked(this).filter { it != packageName }
        if (blocked.isEmpty()) {
            // Rien à couper : pas besoin de tunnel.
            closeTunnel()
            return
        }

        val builder = Builder()
            .setSession("Bouclier")
            .setMtu(1500)
            .addAddress("10.215.173.1", 32)
            .addRoute("0.0.0.0", 0)
        try {
            builder.addAddress("fd00:1:fd00:1::1", 128)
            builder.addRoute("::", 0)
        } catch (_: Exception) {
        }

        var added = 0
        for (pkg in blocked) {
            try {
                builder.addAllowedApplication(pkg)
                added++
            } catch (_: PackageManager.NameNotFoundException) {
                // App désinstallée entre-temps
            }
        }
        if (added == 0) {
            // Sans app ajoutée, Android enverrait TOUT le téléphone dans le tunnel.
            closeTunnel()
            return
        }

        val open = Intent(this, MainActivity::class.java)
        builder.setConfigureIntent(
            PendingIntent.getActivity(
                this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val fresh = try {
            builder.establish()
        } catch (_: Exception) {
            null
        }
        if (fresh == null) {
            // Autorisation VPN retirée
            closeTunnel()
            Prefs.setEnabled(this, false)
            return
        }

        val old = iface
        iface = fresh
        startReader(fresh)
        tunnelUp = true
        try { old?.close() } catch (_: Exception) {}
    }

    /** Lit et jette tous les paquets des apps coupées. */
    private fun startReader(pfd: ParcelFileDescriptor) {
        val token = Any()
        readerToken = token
        Thread({
            val input = FileInputStream(pfd.fileDescriptor)
            val buffer = ByteArray(32767)
            try {
                while (readerToken === token) {
                    val n = input.read(buffer)
                    if (n <= 0) Thread.sleep(100)
                }
            } catch (_: Throwable) {
            }
        }, "bouclier-tunnel").start()
    }

    private fun closeTunnel() {
        readerToken = null
        try { iface?.close() } catch (_: Exception) {}
        iface = null
        tunnelUp = false
    }

    override fun onRevoke() {
        // Un autre VPN a pris la place, ou l'utilisateur a coupé dans les réglages.
        Prefs.setEnabled(this, false)
        closeTunnel()
        Shield.notifyChanged(this)
        stopSelf()
    }

    override fun onDestroy() {
        closeTunnel()
        super.onDestroy()
    }
}
