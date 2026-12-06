package com.cuervo.bouclier

import android.animation.ObjectAnimator
import android.app.Activity
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.util.TypedValue

/** Écran de verrouillage de Bouclier : clavier à code, création du code la 1re fois. */
class LockScreen(private val a: Activity, private val onUnlocked: () -> Unit) {

    private enum class Stage { UNLOCK, CREATE, CONFIRM }

    val view: FrameLayout = FrameLayout(a)
    private val title: TextView
    private val subtitle: TextView
    private val dots = LinearLayout(a)
    private val entry = StringBuilder()
    private var stage = Stage.UNLOCK
    private var firstPin = ""

    init {
        view.setBackgroundColor(C.BG)
        view.isClickable = true
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(a.dp(24), a.dp(70), a.dp(24), a.dp(30))
        }
        col.addView(ImageView(a).apply { setImageResource(R.drawable.ic_launcher) },
            LinearLayout.LayoutParams(a.dp(68), a.dp(68)))
        title = tv("", 24f, C.TEXT, F.black).apply { setPadding(0, a.dp(18), 0, 0) }
        subtitle = tv("", 14f, C.MUTED, F.regular).apply {
            gravity = Gravity.CENTER
            setPadding(0, a.dp(6), 0, 0)
        }
        col.addView(title)
        col.addView(subtitle)

        dots.orientation = LinearLayout.HORIZONTAL
        dots.gravity = Gravity.CENTER
        col.addView(dots, LinearLayout.LayoutParams(-1, a.dp(24)).apply { topMargin = a.dp(30) })
        col.addView(View(a), LinearLayout.LayoutParams(1, 0, 1f))

        val keys = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
        for (row in keys) {
            val r = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (k in row) {
                val key = tv(k, if (k == "OK") 18f else 26f, if (k == "OK") C.ACCENT else C.TEXT, F.medium).apply {
                    gravity = Gravity.CENTER
                    background = rounded(if (k == "OK" || k == "⌫") 0 else C.SURFACE, a.dpf(999f))
                    setOnClickListener { press(k) }
                    pressEffect()
                }
                r.addView(key, LinearLayout.LayoutParams(a.dp(74), a.dp(74)).apply {
                    leftMargin = a.dp(12); rightMargin = a.dp(12)
                })
            }
            col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(14) })
        }
        view.addView(col, FrameLayout.LayoutParams(-1, -1))
    }

    private fun tv(s: String, size: Float, color: Int, tf: android.graphics.Typeface) = TextView(a).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        typeface = tf
    }

    fun show() {
        entry.setLength(0)
        firstPin = ""
        stage = if (LPrefs.hasPin(a)) Stage.UNLOCK else Stage.CREATE
        refreshTexts()
        view.animate().cancel()
        view.alpha = 1f
        view.translationY = 0f
        view.visibility = View.VISIBLE
    }

    val isShowing get() = view.visibility == View.VISIBLE

    private fun refreshTexts() {
        when (stage) {
            Stage.UNLOCK -> { title.text = "Bouclier verrouillé"; subtitle.text = "Tape ton code secret" }
            Stage.CREATE -> { title.text = "Crée ton code"; subtitle.text = "4 à 6 chiffres, puis OK.\nIl protège Bouclier et tes apps cachées." }
            Stage.CONFIRM -> { title.text = "Confirme ton code"; subtitle.text = "Tape le même code, puis OK" }
        }
        drawDots()
    }

    private fun drawDots() {
        dots.removeAllViews()
        val n = maxOf(4, entry.length)
        for (i in 0 until n) {
            val d = View(a).apply {
                background = if (i < entry.length) rounded(C.ACCENT, a.dpf(99f))
                else rounded(0, a.dpf(99f), C.MUTED, a.dp(2))
            }
            dots.addView(d, LinearLayout.LayoutParams(a.dp(14), a.dp(14)).apply {
                leftMargin = a.dp(8); rightMargin = a.dp(8)
            })
        }
    }

    private fun press(k: String) {
        when (k) {
            "⌫" -> if (entry.isNotEmpty()) entry.deleteCharAt(entry.length - 1)
            "OK" -> { validate(); return }
            else -> if (entry.length < 6) entry.append(k)
        }
        drawDots()
        if (stage == Stage.UNLOCK && entry.length >= 4 && LPrefs.checkPin(a, entry.toString())) unlock()
        else if (stage == Stage.UNLOCK && entry.length == 6) fail("Code incorrect")
    }

    private fun validate() {
        val pin = entry.toString()
        when (stage) {
            Stage.UNLOCK -> if (LPrefs.checkPin(a, pin)) unlock() else fail("Code incorrect")
            Stage.CREATE -> if (pin.length < 4) fail("Au moins 4 chiffres") else {
                firstPin = pin; entry.setLength(0); stage = Stage.CONFIRM; refreshTexts()
            }
            Stage.CONFIRM -> if (pin == firstPin) {
                LPrefs.setPin(a, pin); unlock()
            } else {
                stage = Stage.CREATE; entry.setLength(0); refreshTexts(); fail("Les deux codes ne sont pas pareils")
            }
        }
    }

    private fun fail(msg: String) {
        subtitle.text = msg
        subtitle.setTextColor(C.DANGER)
        ObjectAnimator.ofFloat(dots, "translationX", 0f, 24f, -24f, 16f, -16f, 8f, 0f).apply {
            duration = 380
            start()
        }
        entry.setLength(0)
        dots.postDelayed({
            subtitle.setTextColor(C.MUTED)
            refreshTexts()
        }, 900)
    }

    private fun unlock() {
        onUnlocked()
        view.animate().alpha(0f).translationY(-a.dpf(40f)).setDuration(260)
            .setInterpolator(DecelerateInterpolator()).withEndAction { view.visibility = View.GONE }.start()
    }
}
