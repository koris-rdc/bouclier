package com.cuervo.bouclier

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** Design system « bouclier sombre ». */
object C {
    val BG = Color.parseColor("#0B0F0E")
    val SURFACE = Color.parseColor("#141A18")
    val SURFACE2 = Color.parseColor("#1C2421")
    val STROKE = Color.parseColor("#26312D")
    val TEXT = Color.parseColor("#F2F5F3")
    val MUTED = Color.parseColor("#8E9C97")
    val ACCENT = Color.parseColor("#3DDC97")
    val DANGER = Color.parseColor("#FF5C5C")
    val DANGER_SOFT = Color.parseColor("#2A1517")
}

object F {
    val black: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun rounded(color: Int, radius: Float, strokeColor: Int? = null, strokePx: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (strokeColor != null && strokePx > 0) setStroke(strokePx, strokeColor)
    }

/** Effet « appui » : léger rétrécissement puis retour en ressort. */
fun View.pressEffect() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(120)
                    .setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(3f)).start()
        }
        false
    }
}

/** Interrupteur pilule : vert = internet autorisé, rouge = coupé. */
class PillSwitch(ctx: Context) : View(ctx) {
    var checked = true
        private set
    private var pos = 1f
    private var anim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    fun setChecked(value: Boolean, animate: Boolean) {
        anim?.cancel()
        checked = value
        val target = if (value) 1f else 0f
        if (!animate) {
            pos = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(pos, target).apply {
            duration = 180
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                pos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(50), context.dp(30))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        track.color = evaluator.evaluate(pos, C.DANGER, C.ACCENT) as Int
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h / 2, h / 2, track)
        val r = h / 2 - context.dpf(3f)
        val cx = h / 2 + (w - h) * pos
        canvas.drawCircle(cx, h / 2, r, thumb)
    }
}

/** Gros bouton d'alimentation rond. */
class PowerButton(ctx: Context) : View(ctx) {
    private var level = 0f
    private var anim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arc = RectF()

    fun setOn(on: Boolean, animate: Boolean) {
        anim?.cancel()
        val target = if (on) 1f else 0f
        if (!animate) {
            level = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(level, target).apply {
            duration = 320
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                level = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dp(76), context.dp(76))
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = width / 2f
        halo.color = Color.argb((60 * level).toInt(), 61, 220, 151)
        canvas.drawCircle(cx, cy, outer, halo)
        fill.color = evaluator.evaluate(level, C.SURFACE2, C.ACCENT) as Int
        val inner = outer - context.dpf(7f)
        canvas.drawCircle(cx, cy, inner, fill)

        glyph.color = evaluator.evaluate(level, C.MUTED, C.BG) as Int
        glyph.strokeWidth = context.dpf(3f)
        val r = inner * 0.42f
        arc.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(arc, -60f, 300f, false, glyph)
        canvas.drawLine(cx, cy - r - context.dpf(3f), cx, cy - context.dpf(1f), glyph)
    }
}


/** Couleurs du hub racines.ia (vert → jaune). */
object RC {
    val GREEN = Color.parseColor("#1F9D55")
    val LIME = Color.parseColor("#8CCB3E")
    val YELLOW = Color.parseColor("#E6D93A")
    val DEEP = Color.parseColor("#06150E")
    val SURFACE = Color.parseColor("#0E241A")
    val STROKE = Color.parseColor("#1C3A2B")
    val MUTED = Color.parseColor("#9DB5A8")
}

/** Logo racines.ia : symbole circulaire de 7 pétales, dégradé vert → jaune. */
class PetalLogo(ctx: Context) : View(ctx) {
    private val evaluator = ArgbEvaluator()
    private val petal = Paint(Paint.ANTI_ALIAS_FLAG)
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()
    private var spin = 0f

    fun intro() {
        ValueAnimator.ofFloat(-60f, 0f).apply {
            duration = 900
            interpolator = DecelerateInterpolator(2.5f)
            addUpdateListener { spin = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f
        val pw = r * 0.26f
        for (i in 0 until 7) {
            val t = i / 6f
            val c = if (t < 0.5f) evaluator.evaluate(t * 2f, RC.GREEN, RC.LIME) as Int
            else evaluator.evaluate((t - 0.5f) * 2f, RC.LIME, RC.YELLOW) as Int
            petal.color = c
            petal.alpha = 235
            canvas.save()
            canvas.rotate(spin + i * (360f / 7f), cx, cy)
            oval.set(cx - pw, cy - r, cx + pw, cy - r * 0.12f)
            canvas.drawOval(oval, petal)
            canvas.restore()
        }
        core.color = RC.DEEP
        canvas.drawCircle(cx, cy, r * 0.2f, core)
        core.color = RC.YELLOW
        canvas.drawCircle(cx, cy, r * 0.09f, core)
    }
}
