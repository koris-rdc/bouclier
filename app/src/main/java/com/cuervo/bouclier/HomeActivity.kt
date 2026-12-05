package com.cuervo.bouclier

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AlphaAnimation
import android.view.animation.AnimationSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LayoutAnimationController
import android.view.animation.TranslateAnimation
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Écran d'accueil Bouclier : horloge, favoris, menu d'apps avec apps cachées par code. */
class HomeActivity : Activity() {

    private val main = Handler(Looper.getMainLooper())
    private var apps: List<LApp> = emptyList()
    private var drawerItems: List<LApp> = emptyList()
    private var hiddenMode = false
    private var query = ""
    private var drawerOpen = false

    private lateinit var homeContent: LinearLayout
    private lateinit var logo: PetalLogo
    private lateinit var greeting: TextView
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var shieldChip: TextView
    private lateinit var dock: LinearLayout
    private lateinit var drawer: LinearLayout
    private lateinit var drawerTitle: TextView
    private lateinit var drawerCount: TextView
    private lateinit var search: EditText
    private lateinit var grid: GridView
    private lateinit var emptyDrawer: TextView
    private val adapter = GridAdapter()

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            val now = System.currentTimeMillis()
            main.postDelayed(this, 60_000 - (now % 60_000) + 50)
        }
    }

    private val shieldListener: () -> Unit = { updateShieldChip() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        logo.intro()
        reloadApps()
    }

    override fun onResume() {
        super.onResume()
        main.removeCallbacks(tick)
        tick.run()
        Shield.addListener(shieldListener)
        updateShieldChip()
        reloadApps()
    }

    override fun onPause() {
        main.removeCallbacks(tick)
        Shield.removeListener(shieldListener)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Bouton d'accueil : on revient à l'écran principal
        if (drawerOpen) closeDrawer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen) closeDrawer()
        // Sur l'écran d'accueil, le bouton retour ne fait rien.
    }

    // ================= Interface =================

    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(170, 4, 20, 12), Color.argb(70, 4, 20, 12), Color.argb(230, 4, 20, 12))
        )

        // ---------- Accueil ----------
        homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(40), dp(28), dp(20))
        }
        greeting = label("", 15f, Color.argb(220, 255, 255, 255), F.medium)
        clock = label("", 84f, Color.WHITE, android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)).apply {
            setLineSpacing(0f, 0.9f)
            setOnLongClickListener { askPinThenShowHidden(); true }
        }
        date = label("", 17f, Color.argb(230, 255, 255, 255), F.regular)
        shieldChip = label("", 13f, Color.WHITE, F.medium).apply {
            setPadding(dp(14), dp(9), dp(16), dp(9))
            compoundDrawablePadding = dp(8)
            setOnClickListener { startActivity(Intent(this@HomeActivity, MainActivity::class.java)) }
            pressEffect()
        }
        // Marque racines.ia
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { logo.intro() }
        }
        logo = PetalLogo(this)
        brand.addView(logo, LinearLayout.LayoutParams(dp(40), dp(40)))
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brandText.addView(label("racines.ia", 19f, Color.WHITE, F.black).apply { letterSpacing = 0.01f })
        brandText.addView(label("Moderniser le système éducatif.", 11f, RC.MUTED, F.regular))
        brand.addView(brandText)
        homeContent.addView(brand, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(34) })
        homeContent.addView(greeting)
        homeContent.addView(clock, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
        homeContent.addView(date)
        homeContent.addView(shieldChip, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18) })
        homeContent.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        val handle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(14))
            setOnClickListener { openDrawer(false) }
            addView(View(this@HomeActivity).apply {
                background = rounded(RC.YELLOW, dpf(99f))
            }, LinearLayout.LayoutParams(dp(36), dp(4)))
            addView(label("Applications", 12f, Color.argb(200, 255, 255, 255), F.medium).apply {
                setPadding(0, dp(8), 0, 0)
                letterSpacing = 0.08f
            })
        }
        homeContent.addView(handle, LinearLayout.LayoutParams(-1, -2))

        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = rounded(Color.argb(160, 14, 36, 26), dpf(30f), Color.argb(70, 140, 203, 62), dp(1))
        }
        homeContent.addView(dock, LinearLayout.LayoutParams(-1, -2))
        root.addView(homeContent, FrameLayout.LayoutParams(-1, -1))

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy < -700 && abs(vy) > abs(vx)) { openDrawer(false); return true }
                return false
            }
        })
        homeContent.setOnTouchListener { _, e -> detector.onTouchEvent(e); true }

        // ---------- Menu des applications ----------
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(248, 6, 21, 14))
            setPadding(dp(18), dp(22), dp(18), 0)
            visibility = View.GONE
            isClickable = true
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        drawerTitle = label("Applications", 26f, C.TEXT, F.black)
        drawerCount = label("", 13f, RC.MUTED, F.regular).apply { setPadding(dp(10), 0, 0, dp(5)) }
        header.addView(drawerTitle)
        header.addView(drawerCount, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("Fermer", 13f, RC.YELLOW, F.medium).apply {
            setPadding(dp(12), dp(8), dp(4), dp(8))
            setOnClickListener { closeDrawer() }
        })
        drawer.addView(header, LinearLayout.LayoutParams(-1, -2))

        search = EditText(this).apply {
            hint = "Rechercher"
            setHintTextColor(RC.MUTED)
            setTextColor(C.TEXT)
            textSize = 15f
            typeface = F.regular
            setSingleLine(true)
            background = rounded(RC.SURFACE, dpf(999f), RC.STROKE, dp(1))
            setPadding(dp(20), 0, dp(20), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    refreshDrawer(false)
                }
            })
        }
        drawer.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(16); bottomMargin = dp(10) })

        val gridFrame = FrameLayout(this)
        grid = GridView(this).apply {
            numColumns = 4
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(14)
            selector = ColorDrawable(0)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(40))
            adapter = this@HomeActivity.adapter
            layoutAnimation = LayoutAnimationController(AnimationSet(true).apply {
                addAnimation(AlphaAnimation(0f, 1f))
                addAnimation(TranslateAnimation(0f, 0f, dpf(18f), 0f))
                duration = 320
                interpolator = DecelerateInterpolator(2f)
            }, 0.05f)
        }
        val closeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy > 900 && abs(vy) > abs(vx) && !grid.canScrollVertically(-1)) {
                    closeDrawer(); return true
                }
                return false
            }
        })
        grid.setOnTouchListener { _, e -> closeDetector.onTouchEvent(e); false }
        gridFrame.addView(grid, FrameLayout.LayoutParams(-1, -1))
        emptyDrawer = label("", 14f, RC.MUTED, F.regular).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(48), dp(24), 0)
            visibility = View.GONE
        }
        gridFrame.addView(emptyDrawer, FrameLayout.LayoutParams(-1, -2))
        drawer.addView(gridFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(drawer, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    private fun label(s: String, size: Float, color: Int, tf: android.graphics.Typeface): TextView =
        TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            typeface = tf
        }

    private fun updateClock() {
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm", Locale.FRENCH).format(now)
        val d = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(now)
        date.text = d.replaceFirstChar { it.uppercase() }
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        greeting.text = when {
            h < 12 -> "Bonjour, Chrimos"
            h < 18 -> "Bon après-midi, Chrimos"
            else -> "Bonsoir, Chrimos"
        }
    }

    private fun updateShieldChip() {
        val on = Prefs.isEnabled(this)
        val n = Prefs.blocked(this).size
        shieldChip.text = if (on) "Bouclier actif · $n app${if (n > 1) "s" else ""} coupée${if (n > 1) "s" else ""}"
        else "Bouclier désactivé"
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (on) RC.LIME else RC.MUTED)
            setSize(dp(8), dp(8))
        }
        shieldChip.setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null)
        shieldChip.background = rounded(Color.argb(130, 14, 36, 26), dpf(999f),
            if (on) Color.argb(130, 140, 203, 62) else Color.argb(50, 255, 255, 255), dp(1))
    }

    // ================= Données =================

    private fun reloadApps() {
        Thread {
            val list = AppsRepo.load(this)
            main.post {
                apps = list
                if (!LPrefs.favoritesInitialized(this)) {
                    LPrefs.setFavorites(this, AppsRepo.defaultFavorites(this, list))
                }
                buildDock()
                if (drawerOpen) refreshDrawer(false)
            }
        }.start()
    }

    private fun buildDock() {
        dock.removeAllViews()
        val favs = LPrefs.favorites(this).mapNotNull { k -> apps.firstOrNull { it.key == k } }
        if (favs.isEmpty()) {
            dock.addView(label("Appui long sur une app pour l'ajouter ici", 13f, Color.argb(200, 255, 255, 255), F.regular).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        for (a in favs) {
            val frame = FrameLayout(this)
            val icon = ImageView(this).apply { setImageDrawable(a.icon) }
            frame.addView(icon, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
            if (Prefs.blocked(this).contains(a.pkg)) frame.addView(blockedDot(), FrameLayout.LayoutParams(dp(12), dp(12), Gravity.TOP or Gravity.END))
            frame.setOnClickListener { launch(a) }
            frame.setOnLongClickListener { showMenu(frame, a); true }
            frame.pressEffect()
            dock.addView(frame, LinearLayout.LayoutParams(0, dp(58), 1f))
        }
    }

    private fun blockedDot() = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(C.DANGER)
            setStroke(dp(2), RC.DEEP)
        }
    }

    // ================= Menu des apps =================

    private fun openDrawer(hidden: Boolean) {
        hiddenMode = hidden
        drawerOpen = true
        search.setText("")
        query = ""
        drawerTitle.text = if (hidden) "Apps cachées" else "Applications"
        refreshDrawer(true)
        drawer.visibility = View.VISIBLE
        drawer.alpha = 0f
        drawer.translationY = dpf(60f)
        drawer.animate().alpha(1f).translationY(0f).setDuration(300)
            .setInterpolator(DecelerateInterpolator(2.2f)).start()
        homeContent.animate().alpha(0f).setDuration(200).start()
    }

    private fun closeDrawer() {
        drawerOpen = false
        hideKeyboard()
        drawer.animate().alpha(0f).translationY(dpf(60f)).setDuration(220)
            .setInterpolator(DecelerateInterpolator()).withEndAction {
                if (!drawerOpen) drawer.visibility = View.GONE
            }.start()
        homeContent.animate().alpha(1f).setDuration(260).start()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(search.windowToken, 0)
            search.clearFocus()
        } catch (_: Exception) {
        }
    }

    private fun refreshDrawer(animate: Boolean) {
        val hidden = LPrefs.hidden(this)
        val q = query.lowercase()
        drawerItems = apps.filter { a ->
            (if (hiddenMode) hidden.contains(a.key) else !hidden.contains(a.key)) &&
                (q.isEmpty() || a.label.lowercase().contains(q))
        }
        adapter.notifyDataSetChanged()
        if (animate) grid.scheduleLayoutAnimation()
        drawerCount.text = "${drawerItems.size}"
        if (drawerItems.isEmpty() && apps.isNotEmpty()) {
            emptyDrawer.text = when {
                q.isNotEmpty() -> "Aucune app ne correspond à « $query »"
                hiddenMode -> "Aucune app cachée.\nFais un appui long sur une app puis « Cacher l'application »."
                else -> "Aucune application"
            }
            emptyDrawer.visibility = View.VISIBLE
        } else {
            emptyDrawer.visibility = View.GONE
        }
    }

    private fun launch(a: LApp) {
        if (a.user != null) {
            try {
                val la = getSystemService(LAUNCHER_APPS_SERVICE) as android.content.pm.LauncherApps
                la.startMainActivity(a.component(), a.user, null, null)
            } catch (_: Exception) {
                toast("Impossible d'ouvrir ${a.label}")
            }
            return
        }
        try {
            val i = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(a.component())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(i)
        } catch (_: Exception) {
            toast("Impossible d'ouvrir ${a.label}")
        }
    }

    // ================= Appui long =================

    private fun showMenu(anchor: View, a: LApp) {
        val favs = LPrefs.favorites(this)
        val isFav = favs.contains(a.key)
        val isHidden = LPrefs.hidden(this).contains(a.key)
        val isBlocked = Prefs.blocked(this).contains(a.pkg)
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, if (isFav) "Retirer des favoris" else "Ajouter aux favoris")
        m.menu.add(0, 2, 1, if (isHidden) "Ne plus cacher" else "Cacher l'application")
        m.menu.add(0, 3, 2, if (isBlocked) "Rétablir internet" else "Couper internet")
        m.menu.add(0, 4, 3, "Infos de l'application")
        m.menu.add(0, 5, 4, "Désinstaller")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleFavorite(a, isFav)
                2 -> if (isHidden) unhide(a) else hide(a)
                3 -> toggleInternet(a, isBlocked)
                4 -> if (a.user != null) {
                    try {
                        val la = getSystemService(LAUNCHER_APPS_SERVICE) as android.content.pm.LauncherApps
                        la.startAppDetailsActivity(a.component(), a.user, null, null)
                    } catch (_: Exception) { toast("Action impossible") }
                } else openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)))
                5 -> openSettings(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)))
            }
            true
        }
        m.show()
    }

    private fun toggleFavorite(a: LApp, isFav: Boolean) {
        val favs = LPrefs.favorites(this)
        if (isFav) {
            favs.remove(a.key)
        } else {
            if (favs.size >= 5) {
                toast("5 favoris maximum : retire-en un d'abord")
                return
            }
            favs.add(a.key)
        }
        LPrefs.setFavorites(this, favs)
        buildDock()
        toast(if (isFav) "Retiré des favoris" else "Ajouté aux favoris")
    }

    private fun hide(a: LApp) {
        val doHide = {
            LPrefs.setHidden(this, a.key, true)
            val favs = LPrefs.favorites(this)
            if (favs.remove(a.key)) LPrefs.setFavorites(this, favs)
            buildDock()
            refreshDrawer(false)
            toast("${a.label} est cachée · appui long sur l'heure pour la revoir")
        }
        if (LPrefs.hasPin(this)) doHide() else createPin { doHide() }
    }

    private fun unhide(a: LApp) {
        LPrefs.setHidden(this, a.key, false)
        refreshDrawer(false)
        toast("${a.label} est de nouveau visible")
    }

    private fun toggleInternet(a: LApp, isBlocked: Boolean) {
        Prefs.setBlocked(this, a.pkg, !isBlocked)
        if (!isBlocked && !Prefs.isEnabled(this)) {
            if (VpnService.prepare(this) != null) {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ACTIVATE, true))
            } else {
                Shield.activate(this)
            }
        } else {
            Shield.reload(this)
        }
        toast(if (isBlocked) "Internet rétabli pour ${a.label}" else "Internet coupé pour ${a.label}")
        buildDock()
        adapter.notifyDataSetChanged()
        updateShieldChip()
    }

    private fun openSettings(i: Intent) {
        try { startActivity(i) } catch (_: Exception) { toast("Action impossible") }
    }

    // ================= Code secret =================

    private fun pinField(): EditText = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(InputFilter.LengthFilter(6))
        gravity = Gravity.CENTER
        textSize = 26f
        letterSpacing = 0.4f
        setTextColor(Color.WHITE)
    }

    private fun pinDialog(title: String, message: String, onOk: (String) -> Unit) {
        val field = pinField()
        val box = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(field, FrameLayout.LayoutParams(-1, -2))
        }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setView(box)
            .setPositiveButton("Valider") { _, _ -> onOk(field.text.toString()) }
            .setNegativeButton("Annuler", null)
            .create()
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        field.requestFocus()
    }

    private fun createPin(then: () -> Unit) {
        pinDialog("Crée ton code secret", "4 à 6 chiffres. Il protège tes apps cachées.") { pin ->
            if (pin.length < 4) {
                toast("Le code doit avoir au moins 4 chiffres")
                return@pinDialog
            }
            pinDialog("Confirme ton code", "Tape le même code encore une fois.") { again ->
                if (again == pin) {
                    LPrefs.setPin(this, pin)
                    toast("Code secret enregistré")
                    then()
                } else {
                    toast("Les deux codes ne sont pas pareils")
                }
            }
        }
    }

    private fun askPinThenShowHidden() {
        if (!LPrefs.hasPin(this)) {
            toast("Aucune app cachée pour l'instant")
            return
        }
        pinDialog("Apps cachées", "Tape ton code secret.") { pin ->
            if (LPrefs.checkPin(this, pin)) openDrawer(true) else toast("Code incorrect")
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ================= Grille =================

    private class Cell(val icon: ImageView, val dot: View, val name: TextView)

    inner class GridAdapter : BaseAdapter() {
        override fun getCount() = drawerItems.size
        override fun getItem(position: Int) = drawerItems[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view: LinearLayout
            val cell: Cell
            if (convertView == null) {
                view = LinearLayout(this@HomeActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(2), dp(6), dp(2), dp(6))
                }
                val frame = FrameLayout(this@HomeActivity)
                val icon = ImageView(this@HomeActivity)
                frame.addView(icon, FrameLayout.LayoutParams(dp(54), dp(54)))
                val dot = blockedDot()
                frame.addView(dot, FrameLayout.LayoutParams(dp(13), dp(13), Gravity.TOP or Gravity.END))
                view.addView(frame, LinearLayout.LayoutParams(dp(56), dp(56)))
                val name = label("", 12f, C.TEXT, F.regular).apply {
                    gravity = Gravity.CENTER
                    setSingleLine(true)
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(6), 0, 0)
                }
                view.addView(name, LinearLayout.LayoutParams(-1, -2))
                view.pressEffect()
                cell = Cell(icon, dot, name)
                view.tag = cell
            } else {
                view = convertView as LinearLayout
                cell = view.tag as Cell
            }
            val a = drawerItems[position]
            cell.icon.setImageDrawable(a.icon)
            cell.name.text = a.label
            cell.dot.visibility = if (Prefs.blocked(this@HomeActivity).contains(a.pkg)) View.VISIBLE else View.GONE
            view.setOnClickListener { launch(a) }
            view.setOnLongClickListener { showMenu(view, a); true }
            return view
        }
    }
}
