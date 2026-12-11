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

    companion object {
        /** Garde la liste en mémoire : le menu s'ouvre plein, même juste après le retour à l'accueil. */
        @Volatile var cachedApps: List<LApp> = emptyList()
        private const val REQ_BG = 77
    }

    private val main = Handler(Looper.getMainLooper())
    private var apps: List<LApp> = cachedApps
    private var loading = false
    private var drawerItems: List<LApp> = emptyList()
    private var hiddenMode = false
    private var query = ""
    private var drawerOpen = false

    private lateinit var homeContent: LinearLayout
    private lateinit var logo: ImageView
    private lateinit var bg: ImageView
    private lateinit var drawerCol: LinearLayout
    private lateinit var pill: LinearLayout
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
        goEdgeToEdge()
        setContentView(buildUi())
        logo.scaleX = 0.6f; logo.scaleY = 0.6f; logo.alpha = 0f
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450)
            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        updateBackground()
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
    // ===== Geste : glisser vers le haut n'importe où, même lentement, même depuis les favoris =====
    private var downX = 0f
    private var downY = 0f
    private var gestureDone = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY; gestureDone = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!gestureDone) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    val vertical = abs(dy) > abs(dx) * 1.3f
                    if (!drawerOpen && vertical && dy < -dpf(60f)) {
                        gestureDone = true
                        cancelChildren(ev)
                        openDrawer(false)
                        return true
                    }
                    if (drawerOpen && vertical && dy > dpf(110f) && !grid.canScrollVertically(-1)) {
                        gestureDone = true
                        cancelChildren(ev)
                        closeDrawer()
                        return true
                    }
                }
                if (gestureDone) return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gestureDone) { gestureDone = false; return true }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun cancelChildren(ev: MotionEvent) {
        val c = MotionEvent.obtain(ev)
        c.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(c)
        c.recycle()
    }

    override fun onBackPressed() {
        if (drawerOpen) closeDrawer()
        // Sur l'écran d'accueil, le bouton retour ne fait rien.
    }

    // ================= Interface =================

    private fun buildUi(): View {
        val root = FrameLayout(this)
        root.setOnApplyWindowInsetsListener { _, insets -> applyInsets(insets); insets }
        bg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        // Léger voile sombre sur tous les fonds d'écran
        root.addView(View(this).apply { setBackgroundColor(Color.argb(77, 0, 0, 0)) },
            FrameLayout.LayoutParams(-1, -1))

        // ---------- Accueil (style Samsung, sombre) ----------
        homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(26), dp(30), dp(26), dp(16))
        }

        clock = label("", 76f, Color.WHITE, F.medium).apply {
            letterSpacing = -0.02f
            setShadowLayer(dpf(6f), 0f, dpf(1f), Color.argb(90, 0, 0, 0))
            setOnLongClickListener { askPinThenShowHidden(); true }
        }
        date = label("", 16f, Color.argb(235, 255, 255, 255), F.medium).apply {
            setShadowLayer(dpf(4f), 0f, dpf(1f), Color.argb(90, 0, 0, 0))
        }
        greeting = label("", 14f, Color.argb(200, 255, 255, 255), F.regular).apply { setPadding(0, dp(2), 0, 0) }
        shieldChip = label("", 13f, Color.WHITE, F.medium).apply {
            setPadding(dp(14), dp(9), dp(16), dp(9))
            compoundDrawablePadding = dp(8)
            setOnClickListener { startActivity(Intent(this@HomeActivity, MainActivity::class.java)) }
            pressEffect()
        }
        homeContent.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        // Logo racines.ia en bas (appui long = apps cachées)
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
            setOnLongClickListener { askPinThenShowHidden(); true }
        }
        logo = ImageView(this).apply { setImageResource(R.drawable.racines_logo) }
        brand.addView(logo, LinearLayout.LayoutParams(dp(26), dp(26)))
        brand.addView(label("racines.ia", 14f, Color.WHITE, F.black).apply {
            setPadding(dp(8), 0, 0, 0)
            setShadowLayer(dpf(8f), 0f, dpf(2f), Color.argb(140, 0, 0, 0))
        })
        homeContent.addView(brand, LinearLayout.LayoutParams(-1, -2))

        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        homeContent.addView(dock, LinearLayout.LayoutParams(-1, -2))

        val handle = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(4))
            setOnClickListener { openDrawer(false) }
            addView(View(this@HomeActivity).apply {
                background = rounded(Color.argb(200, 255, 255, 255), dpf(99f))
            }, LinearLayout.LayoutParams(dp(34), dp(4)))
        }
        homeContent.addView(handle, LinearLayout.LayoutParams(-1, -2))
        root.addView(homeContent, FrameLayout.LayoutParams(-1, -1))

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy < -700 && abs(vy) > abs(vx)) { openDrawer(false); return true }
                return false
            }
        })
        homeContent.setOnTouchListener { _, e -> detector.onTouchEvent(e); true }
        if (false) detector.hashCode()

        // ---------- Menu des applications (comme Samsung) ----------
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(244, 14, 16, 20))
            visibility = View.GONE
            isClickable = true
        }
        val drawerFrame = FrameLayout(this)
        drawerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), 0)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        drawerTitle = label("", 22f, Color.WHITE, F.black)
        drawerCount = label("", 13f, Color.argb(150, 255, 255, 255), F.regular).apply { setPadding(dp(10), 0, 0, 0) }
        header.addView(drawerTitle)
        header.addView(drawerCount, LinearLayout.LayoutParams(0, -2, 1f))
        val more = label("\u22EE", 26f, Color.WHITE, F.black).apply {
            gravity = Gravity.CENTER
            setOnClickListener { showDrawerMenu(this) }
        }
        header.addView(more, LinearLayout.LayoutParams(dp(48), dp(48)))
        drawerCol.addView(header, LinearLayout.LayoutParams(-1, -2))

        val gridFrame = FrameLayout(this)
        grid = GridView(this).apply {
            numColumns = 4
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(20)
            selector = ColorDrawable(0)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(14), 0, dp(120))
            adapter = this@HomeActivity.adapter
            layoutAnimation = LayoutAnimationController(AnimationSet(true).apply {
                addAnimation(AlphaAnimation(0f, 1f))
                addAnimation(TranslateAnimation(0f, 0f, dpf(16f), 0f))
                duration = 300
                interpolator = DecelerateInterpolator(2f)
            }, 0.04f)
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
        emptyDrawer = label("", 14f, Color.argb(170, 255, 255, 255), F.regular).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(48), dp(24), 0)
            visibility = View.GONE
        }
        gridFrame.addView(emptyDrawer, FrameLayout.LayoutParams(-1, -2))
        drawerCol.addView(gridFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        drawerFrame.addView(drawerCol, FrameLayout.LayoutParams(-1, -1))

        // Barre de recherche flottante en bas (comme Samsung)
        pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            background = rounded(Color.argb(250, 42, 45, 51), dpf(999f), Color.argb(30, 255, 255, 255), dp(1))
            elevation = dpf(8f)
        }
        pill.addView(ImageView(this).apply { setImageResource(R.drawable.ic_search) }, LinearLayout.LayoutParams(dp(24), dp(24)))
        search = EditText(this).apply {
            hint = "Rechercher"
            setHintTextColor(Color.argb(190, 220, 225, 232))
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = F.medium
            setSingleLine(true)
            background = null
            setPadding(dp(12), 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    refreshDrawer(false)
                }
            })
        }
        pill.addView(search, LinearLayout.LayoutParams(0, -1, 1f))
        drawerFrame.addView(pill, FrameLayout.LayoutParams(-1, dp(58), Gravity.BOTTOM).apply {
            leftMargin = dp(36); rightMargin = dp(36); bottomMargin = dp(22)
        })
        drawer.addView(drawerFrame, LinearLayout.LayoutParams(-1, -1))
        root.addView(drawer, FrameLayout.LayoutParams(-1, -1))
        return root
    }

    // ================= Fond d'écran (noir et blanc en mode dessin) =================

    private fun bgFile() = java.io.File(filesDir, "fond.jpg")

    private fun updateBackground() {
        var d: android.graphics.drawable.Drawable? = null
        val f = bgFile()
        if (f.exists()) {
            try {
                val opts = android.graphics.BitmapFactory.Options()
                val b = android.graphics.BitmapFactory.decodeFile(f.absolutePath, opts)
                if (b != null) d = android.graphics.drawable.BitmapDrawable(resources, b)
            } catch (_: Throwable) {
            }
        }
        if (d == null) {
            // Fond du téléphone, si Android nous laisse le lire
            d = try { android.app.WallpaperManager.getInstance(this).drawable } catch (_: Throwable) { null }
        }
        if (d == null) {
            bg.visibility = View.GONE
            return
        }
        bg.setImageDrawable(d)
        if (LPrefs.iconStyle(this) == IconTheme.DESSIN) {
            val cm = android.graphics.ColorMatrix().apply { setSaturation(0f) }
            cm.postConcat(android.graphics.ColorMatrix(floatArrayOf(
                0.85f, 0f, 0f, 0f, 0f,
                0f, 0.85f, 0f, 0f, 0f,
                0f, 0f, 0.85f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )))
            bg.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
        } else {
            bg.clearColorFilter()
        }
        bg.visibility = View.VISIBLE
    }

    private fun pickBackground() {
        try {
            val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
            startActivityForResult(Intent.createChooser(i, "Choisis ta photo de fond"), REQ_BG)
        } catch (_: Exception) {
            toast("Impossible d'ouvrir la galerie")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_BG || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        toast("Préparation du fond…")
        Thread {
            val ok = saveBackground(uri)
            main.post {
                if (ok) updateBackground() else toast("Photo impossible à utiliser")
            }
        }.start()
    }

    /** Copie la photo, réduite à la taille de l'écran et remise à l'endroit. */
    private fun saveBackground(uri: Uri): Boolean {
        return try {
            val dm = resources.displayMetrics
            val target = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1280)
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            } ?: return false
            val rotation = try {
                contentResolver.openInputStream(uri)?.use {
                    when (android.media.ExifInterface(it).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Throwable) { 0f }
            if (rotation != 0f) {
                val m = android.graphics.Matrix().apply { postRotate(rotation) }
                bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            java.io.FileOutputStream(bgFile()).use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Fond d'écran sur tout l'écran, du haut jusqu'en bas, sans bandes. */
    private fun goEdgeToEdge() {
        val w = window
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        // Dessine sous la barre des 3 boutons : plus de bande noire
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        if (android.os.Build.VERSION.SDK_INT >= 28) w.navigationBarDividerColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            w.isNavigationBarContrastEnforced = false
            w.isStatusBarContrastEnforced = false
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun sysDimen(name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun applyInsets(insets: android.view.WindowInsets) {
        var top: Int
        var bottom: Int
        var ime = 0
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
            top = bars.top
            bottom = bars.bottom
            ime = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
        } else {
            @Suppress("DEPRECATION")
            top = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            bottom = insets.systemWindowInsetBottom
        }
        if (top == 0) top = sysDimen("status_bar_height")
        if (bottom == 0) bottom = sysDimen("navigation_bar_height")
        homeContent.setPadding(dp(26), top + dp(20), dp(26), bottom + dp(10))
        drawerCol.setPadding(dp(14), top + dp(6), dp(14), 0)
        val lp = pill.layoutParams as FrameLayout.LayoutParams
        lp.bottomMargin = maxOf(bottom, ime) + dp(18)
        pill.layoutParams = lp
        grid.setPadding(0, dp(14), 0, bottom + dp(120))
    }

    private fun showDrawerMenu(anchor: View) {
        val style = LPrefs.iconStyle(this)
        val m = PopupMenu(this, anchor)
        if (hiddenMode) m.menu.add(0, 1, 0, "Toutes les applications")
        m.menu.add(0, 2, 1, if (style == IconTheme.DESSIN) "Icônes en couleur" else "Icônes en dessin")
        m.menu.add(0, 4, 2, "Fond d'écran : choisir une photo")
        if (bgFile().exists()) m.menu.add(0, 5, 3, "Fond d'écran : celui du téléphone")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> openDrawer(false)
                2 -> {
                    LPrefs.setIconStyle(this, if (style == IconTheme.DESSIN) IconTheme.COULEUR else IconTheme.DESSIN)
                    IconTheme.clear()
                    updateBackground()
                    buildDock()
                    adapter.notifyDataSetChanged()
                }
                4 -> pickBackground()
                5 -> { bgFile().delete(); updateBackground() }
            }
            true
        }
        m.show()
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
        if (loading) return
        loading = true
        Thread {
            val list = try { AppsRepo.load(this) } catch (_: Throwable) { emptyList() }
            // 1) La liste s'affiche tout de suite
            main.post {
                if (list.isNotEmpty()) {
                    apps = list
                    cachedApps = list
                }
                if (!LPrefs.favoritesInitialized(this)) {
                    LPrefs.setFavorites(this, AppsRepo.defaultFavorites(this, list))
                }
                buildDock()
                if (drawerOpen) refreshDrawer(false)
            }
            // 2) Les icônes en dessin se préparent ensuite, sans bloquer
            for (a in list) {
                try { IconTheme.get(this, a, dp(60)) } catch (_: Throwable) {}
            }
            main.post {
                loading = false
                if (drawerOpen) adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun buildDock() {
        dock.removeAllViews()
        val hiddenKeys = LPrefs.hidden(this)
        val favs = LPrefs.favorites(this).filter { !hiddenKeys.contains(it) }
            .mapNotNull { k -> apps.firstOrNull { it.key == k } }
        if (favs.isEmpty()) return
        val blocked = Prefs.blocked(this)
        for (a in favs) {
            val frame = FrameLayout(this)
            val icon = ImageView(this).apply { setImageDrawable(IconTheme.get(this@HomeActivity, a, dp(58))) }
            frame.addView(icon, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER))
            if (blocked.contains(a.pkg)) frame.addView(blockedDot(), FrameLayout.LayoutParams(dp(13), dp(13), Gravity.TOP or Gravity.END))
            frame.setOnClickListener { launch(a) }
            frame.setOnLongClickListener { showMenu(frame, a); true }
            frame.pressEffect()
            dock.addView(frame, LinearLayout.LayoutParams(0, dp(64), 1f))
        }
    }

    private fun blockedDot() = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(C.DANGER)
            setStroke(dp(2), Color.rgb(14, 16, 20))
        }
    }

    // ================= Menu des apps =================

    private fun openDrawer(hidden: Boolean) {
        if (drawerOpen && hiddenMode == hidden) return
        hiddenMode = hidden
        drawerOpen = true
        search.setText("")
        query = ""
        drawerTitle.text = if (hidden) "Apps cachées" else ""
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
        drawerCount.text = if (hiddenMode) "${drawerItems.size}" else ""
        if (apps.isEmpty()) {
            emptyDrawer.text = "Chargement des applications…"
            emptyDrawer.visibility = View.VISIBLE
        } else if (drawerItems.isEmpty()) {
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
        if (a.user == null && a.pkg == packageName) {
            startActivity(Intent(this, MainActivity::class.java))
            return
        }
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
        m.menu.add(0, 4, 3, "Infos de l'application")
        m.menu.add(0, 5, 4, "Désinstaller")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleFavorite(a, isFav)
                2 -> if (isHidden) unhide(a) else hide(a)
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
                frame.addView(icon, FrameLayout.LayoutParams(dp(60), dp(60)))
                val dot = blockedDot()
                frame.addView(dot, FrameLayout.LayoutParams(dp(13), dp(13), Gravity.TOP or Gravity.END))
                view.addView(frame, LinearLayout.LayoutParams(dp(62), dp(62)))
                val name = label("", 13f, Color.WHITE, F.medium).apply {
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
            cell.icon.setImageDrawable(IconTheme.get(this@HomeActivity, a, dp(60)))
            cell.name.text = a.label
            cell.dot.visibility = if (Prefs.blocked(this@HomeActivity).contains(a.pkg)) View.VISIBLE else View.GONE
            view.setOnClickListener { launch(a) }
            view.setOnLongClickListener { showMenu(view, a); true }
            return view
        }
    }
}
