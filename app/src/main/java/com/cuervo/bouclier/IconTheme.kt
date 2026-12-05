package com.cuervo.bouclier

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * Style « Dessin » : chaque icône est redessinée en gris clair
 * sur une tuile sombre arrondie (style Samsung, ton sombre).
 * Utilise l'icône monochrome officielle de l'app quand elle existe (Android 13+).
 */
object IconTheme {
    const val DESSIN = "dessin"
    const val COULEUR = "couleur"

    private val cache = HashMap<String, Drawable>()
    private const val TILE = 0xFF24272E.toInt()
    private const val EDGE = 0x1FFFFFFF
    private const val GLYPH = 0xFFDDE2E9.toInt()

    fun clear() = synchronized(cache) { cache.clear() }

    fun get(ctx: Context, a: LApp, sizePx: Int): Drawable {
        val style = LPrefs.iconStyle(ctx)
        val k = a.key + "|" + style + "|" + sizePx
        synchronized(cache) { cache[k] }?.let { return it }
        val base: Drawable = if (style == COULEUR) a.icon
        else BitmapDrawable(ctx.resources, themed(ctx, a.icon, sizePx))
        val out = if (a.user != null) {
            try { ctx.packageManager.getUserBadgedIcon(base, a.user) } catch (_: Exception) { base }
        } else base
        synchronized(cache) { cache[k] = out }
        return out
    }

    private fun copy(ctx: Context, d: Drawable): Drawable =
        try { d.constantState?.newDrawable(ctx.resources)?.mutate() ?: d } catch (_: Exception) { d }

    fun themed(ctx: Context, d: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val radius = s * 0.32f
        val rect = RectF(0f, 0f, s, s)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TILE }
        c.drawRoundRect(rect, radius, radius, bg)

        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        c.save()
        c.clipPath(clip)
        val fresh = copy(ctx, d)
        val ext = (s * 0.25f).toInt()
        var drawn = false

        if (Build.VERSION.SDK_INT >= 33 && fresh is AdaptiveIconDrawable) {
            val mono = fresh.monochrome
            if (mono != null) {
                val m = mono.mutate()
                m.setBounds(-ext, -ext, size + ext, size + ext)
                m.colorFilter = PorterDuffColorFilter(GLYPH, PorterDuff.Mode.SRC_IN)
                m.draw(c)
                drawn = true
            }
        }
        if (!drawn) {
            // Rendu en gris dans une image à part, puis on vérifie qu'il se voit bien
            val tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val tc = Canvas(tmp)
            val gray = ColorMatrix().apply { setSaturation(0f) }
            val src: Drawable
            if (Build.VERSION.SDK_INT >= 26 && fresh is AdaptiveIconDrawable && fresh.foreground != null) {
                src = fresh.foreground.mutate()
                src.setBounds(-ext, -ext, size + ext, size + ext)
            } else {
                val inset = (s * 0.16f).toInt()
                src = fresh
                src.setBounds(inset, inset, size - inset, size - inset)
            }
            src.colorFilter = ColorMatrixColorFilter(gray)
            src.draw(tc)

            // Luminosité moyenne du dessin : trop sombre = on l'inverse (ex. Amazon)
            val px = IntArray(size * size)
            tmp.getPixels(px, 0, size, 0, 0, size, size)
            var sum = 0.0
            var wsum = 0.0
            for (p in px) {
                val a = (p ushr 24) and 0xFF
                if (a < 16) continue
                val lum = (p shr 16) and 0xFF
                sum += lum * a
                wsum += a.toDouble()
            }
            val avg = if (wsum > 0) sum / wsum else 255.0
            val finalMatrix = if (avg < 120) {
                // sombre -> clair
                ColorMatrix(floatArrayOf(
                    -1.05f, 0f, 0f, 0f, 255f,
                    0f, -1.05f, 0f, 0f, 255f,
                    0f, 0f, -1.05f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                ))
            } else {
                ColorMatrix(floatArrayOf(
                    1.1f, 0f, 0f, 0f, 14f,
                    0f, 1.1f, 0f, 0f, 14f,
                    0f, 0f, 1.1f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(finalMatrix)
            }
            c.drawBitmap(tmp, 0f, 0f, paint)
            tmp.recycle()
        }
        c.restore()

        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.018f
            color = EDGE
        }
        val h = edge.strokeWidth / 2
        c.drawRoundRect(RectF(h, h, s - h, s - h), radius, radius, edge)
        return bmp
    }
}
