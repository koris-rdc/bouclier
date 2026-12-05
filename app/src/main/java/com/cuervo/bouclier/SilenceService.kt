package com.cuervo.bouclier

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Silence total : supprime aussitôt les notifications et appels
 * des applications coupées (y compris leur version « Messagerie double »),
 * et coupe la sonnerie le temps d'un appel entrant de ces apps.
 */
class SilenceService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        if (!Prefs.isEnabled(this)) return
        if (!Prefs.blocked(this).contains(sbn.packageName)) return
        if (isCall(sbn)) Muter.muteFor(this, 45_000)
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {
        }
    }

    private fun isCall(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        if (n.category == Notification.CATEGORY_CALL) return true
        if (n.fullScreenIntent != null) return true
        val ch = if (android.os.Build.VERSION.SDK_INT >= 26) (n.channelId ?: "") else ""
        val c = ch.lowercase()
        return c.contains("call") || c.contains("voip") || c.contains("appel")
    }

    companion object {
        fun isEnabled(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.contains(ctx.packageName)
        }

        fun hasDndAccess(ctx: Context): Boolean {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            return android.os.Build.VERSION.SDK_INT < 23 || nm.isNotificationPolicyAccessGranted
        }
    }
}

/** Coupe la sonnerie quelques secondes, puis la remet comme avant. */
object Muter {
    private val main = Handler(Looper.getMainLooper())
    private var saved: Int? = null
    private var appCtx: Context? = null

    private val restore = Runnable {
        val ctx = appCtx ?: return@Runnable
        val mode = saved ?: return@Runnable
        try {
            (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode = mode
        } catch (_: Exception) {
        }
        saved = null
    }

    fun muteFor(ctx: Context, ms: Long) {
        main.post {
            appCtx = ctx.applicationContext
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (saved == null) {
                val current = am.ringerMode
                if (current != AudioManager.RINGER_MODE_SILENT) {
                    var done = false
                    try {
                        am.ringerMode = AudioManager.RINGER_MODE_SILENT
                        done = true
                    } catch (_: Exception) {
                    }
                    if (!done) {
                        try {
                            am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                            done = true
                        } catch (_: Exception) {
                        }
                    }
                    if (done) saved = current
                }
            }
            main.removeCallbacks(restore)
            main.postDelayed(restore, ms)
        }
    }
}
