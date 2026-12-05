package com.cuervo.bouclier

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService

/** Préférences : bouclier actif + liste des apps coupées. */
object Prefs {
    private const val FILE = "bouclier"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_BLOCKED = "blocked"

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_ENABLED, false)
    fun setEnabled(ctx: Context, value: Boolean) {
        sp(ctx).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun blocked(ctx: Context): Set<String> =
        HashSet(sp(ctx).getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet())

    fun setBlocked(ctx: Context, pkg: String, block: Boolean) {
        val set = blocked(ctx).toMutableSet()
        if (block) set.add(pkg) else set.remove(pkg)
        sp(ctx).edit().putStringSet(KEY_BLOCKED, HashSet(set)).apply()
    }
}

/** Point d'entrée unique pour piloter le bouclier. */
object Shield {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    fun activate(ctx: Context) {
        Prefs.setEnabled(ctx, true)
        send(ctx, ShieldVpnService.ACTION_START)
    }

    fun deactivate(ctx: Context) {
        Prefs.setEnabled(ctx, false)
        send(ctx, ShieldVpnService.ACTION_STOP)
    }

    /** Ré-applique la liste après un changement. */
    fun reload(ctx: Context) {
        if (Prefs.isEnabled(ctx)) send(ctx, ShieldVpnService.ACTION_START) else notifyChanged(ctx)
    }

    private fun send(ctx: Context, action: String) {
        try {
            ctx.startService(Intent(ctx, ShieldVpnService::class.java).setAction(action))
        } catch (_: Exception) {
        }
        notifyChanged(ctx)
    }

    fun notifyChanged(ctx: Context) {
        val app = ctx.applicationContext
        main.post {
            listeners.toList().forEach { it() }
            try {
                TileService.requestListeningState(app, ComponentName(app, ShieldTile::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
