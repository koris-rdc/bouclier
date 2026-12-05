package com.cuervo.bouclier

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import java.security.MessageDigest

data class LApp(
    val key: String,
    val pkg: String,
    val cls: String,
    val label: String,
    val icon: Drawable
) {
    fun component() = ComponentName(pkg, cls)
}

/** Réglages de l'écran d'accueil : apps cachées, favoris, code secret. */
object LPrefs {
    private const val FILE = "accueil"
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun hidden(ctx: Context): Set<String> =
        HashSet(sp(ctx).getStringSet("hidden", emptySet()) ?: emptySet())

    fun setHidden(ctx: Context, key: String, hide: Boolean) {
        val s = hidden(ctx).toMutableSet()
        if (hide) s.add(key) else s.remove(key)
        sp(ctx).edit().putStringSet("hidden", HashSet(s)).apply()
    }

    fun favorites(ctx: Context): MutableList<String> {
        val raw = sp(ctx).getString("favorites", null) ?: return mutableListOf()
        return raw.split("|").filter { it.isNotBlank() }.toMutableList()
    }

    fun setFavorites(ctx: Context, list: List<String>) {
        sp(ctx).edit().putString("favorites", list.joinToString("|")).putBoolean("favInit", true).apply()
    }

    fun favoritesInitialized(ctx: Context) = sp(ctx).getBoolean("favInit", false)

    fun hasPin(ctx: Context) = sp(ctx).getString("pin", null) != null
    fun setPin(ctx: Context, pin: String) { sp(ctx).edit().putString("pin", hash(pin)).apply() }
    fun checkPin(ctx: Context, pin: String) = sp(ctx).getString("pin", null) == hash(pin)

    private fun hash(pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(("bouclier:" + pin).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }
}

object AppsRepo {
    private val iconCache = HashMap<String, Drawable>()

    fun load(ctx: Context): List<LApp> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val ris = pm.queryIntentActivities(intent, 0)
        val out = ArrayList<LApp>()
        val seen = HashSet<String>()
        for (ri in ris) {
            val ai = ri.activityInfo ?: continue
            val key = ComponentName(ai.packageName, ai.name).flattenToString()
            if (!seen.add(key)) continue
            val label = try { ri.loadLabel(pm).toString() } catch (_: Exception) { ai.packageName }
            val cached = synchronized(iconCache) { iconCache[key] }
            val icon = cached ?: (try { ri.loadIcon(pm) } catch (_: Exception) { pm.defaultActivityIcon })
                .also { synchronized(iconCache) { iconCache[key] = it } }
            out.add(LApp(key, ai.packageName, ai.name, label, icon))
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    /** Favoris de départ : téléphone, messages, WhatsApp, navigateur, appareil photo. */
    fun defaultFavorites(ctx: Context, apps: List<LApp>): List<String> {
        val pm = ctx.packageManager
        val pkgs = ArrayList<String>()
        fun resolve(i: Intent) {
            try {
                @Suppress("DEPRECATION")
                val r = pm.resolveActivity(i, 0)?.activityInfo?.packageName
                if (r != null && r != "android" && !pkgs.contains(r)) pkgs.add(r)
            } catch (_: Exception) {
            }
        }
        resolve(Intent(Intent.ACTION_DIAL))
        resolve(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")))
        if (apps.any { it.pkg == "com.whatsapp" }) pkgs.add("com.whatsapp")
        resolve(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com")))
        resolve(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
        val keys = ArrayList<String>()
        for (p in pkgs) {
            val a = apps.firstOrNull { it.pkg == p } ?: continue
            if (!keys.contains(a.key)) keys.add(a.key)
            if (keys.size == 5) break
        }
        return keys
    }
}
