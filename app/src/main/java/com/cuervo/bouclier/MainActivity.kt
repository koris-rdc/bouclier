package com.cuervo.bouclier

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.AnimationSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.LayoutAnimationController
import android.view.animation.TranslateAnimation
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue

class MainActivity : Activity() {

    companion object {
        const val EXTRA_ACTIVATE = "activate"
        private const val REQ_VPN = 42
    }

    data class AppItem(val pkg: String, val label: String, val icon: Drawable, val system: Boolean)

    private val main = Handler(Looper.getMainLooper())
    private var all: List<AppItem> = emptyList()
    private var shown: List<AppItem> = emptyList()
    private var blocked: MutableSet<String> = mutableSetOf()
    private var query = ""
    private var onlyBlocked = false
    private var showSystem = false

    private lateinit var power: PowerButton
    private lateinit var statusCard: LinearLayout
    private lateinit var statusTitle: TextView
    private lateinit var statusDetail: TextView
    private lateinit var silenceCard: LinearLayout
    private lateinit var silenceTitle: TextView
    private lateinit var silenceDetail: TextView
    private lateinit var chipAll: TextView
    private lateinit var chipBlocked: TextView
    private lateinit var chipSystem: TextView
    private lateinit var list: ListView
    private lateinit var loading: LinearLayout
    private lateinit var empty: TextView
    private val adapter = AppsAdapter()
    private lateinit var lock: LockScreen
    private var skipNextLock = false

    private val listener: () -> Unit = { refreshStatus(true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blocked = Prefs.blocked(this).toMutableSet()
        setContentView(buildUi())
        refreshStatus(false)
        loadApps()
        if (intent?.getBooleanExtra(EXTRA_ACTIVATE, false) == true) requestActivation()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_ACTIVATE, false) == true) requestActivation()
    }

    override fun onResume() {
        super.onResume()
        Shield.addListener(listener)
        refreshStatus(false)
    }

    override fun onPause() {
        Shield.removeListener(listener)
        super.onPause()
    }

    // ---------- Interface ----------

    private fun buildUi(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), 0)
        }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        // En-tête
        col.addView(text("Bouclier", 30f, C.TEXT, F.black))
        col.addView(text("Coupe internet application par application", 14f, C.MUTED, F.regular).apply {
            setPadding(0, dp(2), 0, dp(18))
        })

        // Carte d'état
        statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(16), dp(14), dp(16))
            isClickable = true
            setOnClickListener { onPowerTapped() }
            pressEffect()
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        statusTitle = text("", 20f, C.TEXT, F.medium)
        statusDetail = text("", 13f, C.MUTED, F.regular).apply { setPadding(0, dp(4), 0, 0) }
        texts.addView(statusTitle)
        texts.addView(statusDetail)
        statusCard.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        power = PowerButton(this)
        statusCard.addView(power)
        col.addView(statusCard, LinearLayout.LayoutParams(-1, -2))

        // Silence total (appels et notifications des apps coupées)
        silenceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isClickable = true
            setOnClickListener { onSilenceTapped() }
            pressEffect()
        }
        silenceTitle = text("", 15f, C.TEXT, F.medium)
        silenceDetail = text("", 12.5f, C.MUTED, F.regular).apply { setPadding(0, dp(3), 0, 0) }
        silenceCard.addView(silenceTitle)
        silenceCard.addView(silenceDetail)
        col.addView(silenceCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // Apps cachées (protégées par code)
        val hiddenCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = rounded(C.SURFACE, dpf(20f), C.STROKE, dp(1))
            isClickable = true
            setOnClickListener { pickHiddenApps() }
            pressEffect()
        }
        hiddenCard.addView(text("Apps cachées", 15f, C.TEXT, F.medium))
        hiddenCard.addView(text("Choisis les apps à retirer de l'écran d'accueil. Protégé par ton code.", 12.5f, C.MUTED, F.regular).apply {
            setPadding(0, dp(3), 0, 0)
        })
        col.addView(hiddenCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // Recherche
        val search = EditText(this).apply {
            hint = "Rechercher une application"
            setHintTextColor(C.MUTED)
            setTextColor(C.TEXT)
            textSize = 15f
            typeface = F.regular
            setSingleLine(true)
            background = rounded(C.SURFACE, dpf(999f))
            setPadding(dp(20), 0, dp(20), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    applyFilter(false)
                }
            })
        }
        col.addView(search, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(16) })

        // Filtres
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(8))
        }
        chipAll = chip("Toutes") { onlyBlocked = false; applyFilter(true) }
        chipBlocked = chip("Coupées") { onlyBlocked = true; applyFilter(true) }
        chipSystem = chip("Apps système") { showSystem = !showSystem; applyFilter(true) }
        chips.addView(chipAll)
        chips.addView(chipBlocked, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        chips.addView(chipSystem, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        col.addView(chips)

        // Liste + états
        val listFrame = FrameLayout(this)
        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            dividerHeight = 0
            selector = ColorDrawable(0)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, 0, dp(24))
            layoutAnimation = cascade()
        }
        listFrame.addView(list, FrameLayout.LayoutParams(-1, -1))

        loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(ProgressBar(this@MainActivity))
            addView(text("Lecture des applications…", 14f, C.MUTED, F.regular).apply {
                setPadding(0, dp(12), 0, 0)
            })
        }
        listFrame.addView(loading, FrameLayout.LayoutParams(-1, -1))

        empty = text("", 14f, C.MUTED, F.regular).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(24), dp(48), dp(24), 0)
        }
        listFrame.addView(empty, FrameLayout.LayoutParams(-1, -2))
        col.addView(listFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        // Liens bas de page
        val links = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(16))
        }
        links.addView(text("VPN permanent  ›", 13f, C.ACCENT, F.medium).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener { openVpnSettings() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        links.addView(text("Écran d'accueil  ›", 13f, C.ACCENT, F.medium).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener { openHomeSettings() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(links, LinearLayout.LayoutParams(-1, -2))
        lock = LockScreen(this) { }
        root.addView(lock.view, FrameLayout.LayoutParams(-1, -1))
        lock.show()
        return root
    }

    override fun onStart() {
        super.onStart()
        if (skipNextLock) skipNextLock = false else if (::lock.isInitialized && !lock.isShowing) lock.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::lock.isInitialized && lock.isShowing) finish() else super.onBackPressed()
    }

    private fun cascade(): LayoutAnimationController {
        val set = AnimationSet(true).apply {
            addAnimation(AlphaAnimation(0f, 1f))
            addAnimation(TranslateAnimation(0f, 0f, dpf(16f), 0f))
            duration = 360
            interpolator = DecelerateInterpolator(2f)
        }
        return LayoutAnimationController(set, 0.12f)
    }

    private fun text(s: String, size: Float, color: Int, tf: android.graphics.Typeface): TextView =
        TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            typeface = tf
        }

    private fun chip(label: String, onClick: () -> Unit): TextView =
        text(label, 13f, C.TEXT, F.medium).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onClick() }
            pressEffect()
        }

    private fun styleChip(v: TextView, selected: Boolean) {
        v.background = if (selected) rounded(C.ACCENT, dpf(999f))
        else rounded(C.SURFACE, dpf(999f), C.STROKE, dp(1))
        v.setTextColor(if (selected) C.BG else C.TEXT)
    }

    private fun refreshStatus(animate: Boolean) {
        val on = Prefs.isEnabled(this)
        val n = blocked.size
        power.setOn(on, animate)
        statusTitle.text = if (on) "Bouclier actif" else "Bouclier désactivé"
        statusDetail.text = when {
            !on && n == 0 -> "Touche une app pour lui couper internet"
            !on -> "$n app${pl(n)} en attente · touche pour activer"
            n == 0 -> "Aucune app coupée pour l'instant"
            else -> "$n app${pl(n)} sans internet · Wi-Fi + données"
        }
        statusCard.background = if (on) rounded(C.SURFACE, dpf(24f), withAlpha(C.ACCENT, 110), dp(1))
        else rounded(C.SURFACE, dpf(24f), C.STROKE, dp(1))
        val listener = SilenceService.isEnabled(this)
        val dnd = SilenceService.hasDndAccess(this)
        when {
            !listener -> {
                silenceTitle.text = "Silence total : à activer"
                silenceDetail.text = "Empêche les appels et notifications des apps coupées de sonner. Touche pour autoriser."
                silenceCard.background = rounded(C.DANGER_SOFT, dpf(20f), withAlpha(C.DANGER, 90), dp(1))
            }
            !dnd -> {
                silenceTitle.text = "Silence total : dernière étape"
                silenceDetail.text = "Autorise « Ne pas déranger » pour couper aussi la sonnerie des appels."
                silenceCard.background = rounded(C.SURFACE, dpf(20f), withAlpha(C.ACCENT, 110), dp(1))
            }
            else -> {
                silenceTitle.text = "Silence total : actif"
                silenceDetail.text = "Aucun appel ni message des apps coupées ne sonnera."
                silenceCard.background = rounded(C.SURFACE, dpf(20f), C.STROKE, dp(1))
            }
        }
        chipAll.text = "Toutes · ${all.count { visible(it) }}"
        chipBlocked.text = "Coupées · $n"
        styleChip(chipAll, !onlyBlocked)
        styleChip(chipBlocked, onlyBlocked)
        styleChip(chipSystem, showSystem)
    }

    private fun pl(n: Int) = if (n > 1) "s" else ""
    private fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

    // ---------- Données ----------

    private fun loadApps() {
        loading.visibility = View.VISIBLE
        Thread {
            val pm = packageManager
            val items = ArrayList<AppItem>()
            @Suppress("DEPRECATION")
            val apps = pm.getInstalledApplications(0)
            for (info in apps) {
                val pkg = info.packageName
                if (pkg == packageName) continue
                if (pm.checkPermission(Manifest.permission.INTERNET, pkg) != PackageManager.PERMISSION_GRANTED) continue
                val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val hasLauncher = try { pm.getLaunchIntentForPackage(pkg) != null } catch (_: Exception) { false }
                val label = try { info.loadLabel(pm).toString() } catch (_: Exception) { pkg }
                val icon = try { info.loadIcon(pm) } catch (_: Exception) { pm.defaultActivityIcon }
                items.add(AppItem(pkg, label, icon, isSystem && !hasLauncher))
            }
            items.sortBy { it.label.lowercase() }
            main.post {
                all = items
                loading.visibility = View.GONE
                applyFilter(true)
                refreshStatus(false)
            }
        }.start()
    }

    private fun visible(a: AppItem) = showSystem || !a.system || blocked.contains(a.pkg)

    private fun applyFilter(animate: Boolean) {
        val q = query.lowercase()
        shown = all.filter { a ->
            visible(a) &&
                (!onlyBlocked || blocked.contains(a.pkg)) &&
                (q.isEmpty() || a.label.lowercase().contains(q) || a.pkg.contains(q))
        }
        adapter.notifyDataSetChanged()
        if (animate) list.scheduleLayoutAnimation()
        if (all.isNotEmpty() && shown.isEmpty()) {
            empty.text = when {
                q.isNotEmpty() -> "Aucune application ne correspond à « $query »"
                onlyBlocked -> "Aucune application coupée.\nTouche l'interrupteur d'une app pour lui retirer internet."
                else -> "Aucune application trouvée"
            }
            empty.visibility = View.VISIBLE
        } else {
            empty.visibility = View.GONE
        }
        refreshStatus(false)
    }

    // ---------- Actions ----------

    private fun toggleApp(item: AppItem, sw: PillSwitch, statusView: TextView) {
        val block = !blocked.contains(item.pkg)
        if (block) blocked.add(item.pkg) else blocked.remove(item.pkg)
        Prefs.setBlocked(this, item.pkg, block)
        sw.setChecked(!block, true)
        bindStatus(statusView, block)

        if (block && !Prefs.isEnabled(this)) {
            requestActivation()
        } else {
            Shield.reload(this)
        }
        refreshStatus(true)
        if (onlyBlocked && !block) main.postDelayed({ applyFilter(false) }, 220)
    }

    private fun onPowerTapped() {
        if (Prefs.isEnabled(this)) {
            Shield.deactivate(this)
            toast("Bouclier désactivé : toutes les apps ont internet")
        } else {
            requestActivation()
        }
        refreshStatus(true)
    }

    private fun requestActivation() {
        val consent = VpnService.prepare(this)
        if (consent != null) {
            toast("Accepte la demande pour que le bouclier puisse couper internet")
            try {
                skipNextLock = true
                startActivityForResult(consent, REQ_VPN)
            } catch (_: Exception) {
                toast("Impossible d'ouvrir l'autorisation VPN")
            }
        } else {
            Shield.activate(this)
            refreshStatus(true)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                Shield.activate(this)
                toast("Bouclier activé")
            } else {
                toast("Autorisation refusée : le bouclier ne peut pas couper internet")
            }
            refreshStatus(true)
        }
    }

    private fun openVpnSettings() {
        skipNextLock = true
        toast("Choisis « Bouclier » puis active « VPN permanent »")
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } catch (_: Exception) {}
        }
    }

    private fun pickHiddenApps() {
        toast("Chargement des applications…")
        Thread {
            val list = AppsRepo.load(this).filter { it.pkg != packageName }
            main.post {
                val hidden = LPrefs.hidden(this)
                val labels = list.map { it.label }.toTypedArray()
                val checked = BooleanArray(list.size) { hidden.contains(list[it].key) }
                android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Coche les apps à cacher")
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
                    .setPositiveButton("Enregistrer") { _, _ ->
                        list.forEachIndexed { i, a -> LPrefs.setHidden(this, a.key, checked[i]) }
                        val n = checked.count { it }
                        toast(if (n == 0) "Aucune app cachée" else "$n app${pl(n)} cachée${pl(n)}")
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
        }.start()
    }

    private fun onSilenceTapped() {
        try {
            if (!SilenceService.isEnabled(this)) {
                toast("Active « Bouclier » dans la liste")
                skipNextLock = true
                startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
            } else if (!SilenceService.hasDndAccess(this)) {
                toast("Active « Bouclier » dans la liste")
                skipNextLock = true
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } else {
                toast("Le silence total est déjà actif")
            }
        } catch (_: Exception) {
            toast("Impossible d'ouvrir le réglage")
        }
    }

    private fun openHomeSettings() {
        skipNextLock = true
        toast("Choisis « racines.ia Hub » comme écran d'accueil")
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun bindStatus(v: TextView, isBlocked: Boolean) {
        v.text = if (isBlocked) "Internet coupé" else "Internet autorisé"
        v.setTextColor(if (isBlocked) C.DANGER else C.MUTED)
    }

    // ---------- Liste ----------

    private class Holder(
        val icon: ImageView,
        val name: TextView,
        val status: TextView,
        val sw: PillSwitch,
        val row: LinearLayout
    )

    inner class AppsAdapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder: Holder
            val view: View
            if (convertView == null) {
                val wrap = FrameLayout(this@MainActivity).apply { setPadding(0, dp(4), 0, dp(4)) }
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                }
                val icon = ImageView(this@MainActivity)
                row.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))
                val texts = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, dp(10), 0)
                }
                val name = text("", 16f, C.TEXT, F.medium).apply {
                    setSingleLine(true)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                val status = text("", 12f, C.MUTED, F.regular).apply { setPadding(0, dp(2), 0, 0) }
                texts.addView(name)
                texts.addView(status)
                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                val sw = PillSwitch(this@MainActivity)
                row.addView(sw)
                row.pressEffect()
                wrap.addView(row, FrameLayout.LayoutParams(-1, -2))
                holder = Holder(icon, name, status, sw, row)
                wrap.tag = holder
                view = wrap
            } else {
                view = convertView
                holder = convertView.tag as Holder
            }

            val item = shown[position]
            val isBlocked = blocked.contains(item.pkg)
            holder.icon.setImageDrawable(item.icon)
            holder.name.text = item.label
            bindStatus(holder.status, isBlocked)
            holder.sw.setChecked(!isBlocked, false)
            holder.row.background = rounded(
                if (isBlocked) C.DANGER_SOFT else C.SURFACE, dpf(18f)
            )
            holder.icon.alpha = if (isBlocked) 0.55f else 1f
            holder.row.setOnClickListener {
                toggleApp(item, holder.sw, holder.status)
                val nowBlocked = blocked.contains(item.pkg)
                holder.row.background = rounded(if (nowBlocked) C.DANGER_SOFT else C.SURFACE, dpf(18f))
                holder.icon.animate().alpha(if (nowBlocked) 0.55f else 1f).setDuration(180).start()
            }
            return view
        }
    }
}
