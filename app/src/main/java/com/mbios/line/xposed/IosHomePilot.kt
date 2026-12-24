package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.mbios.line.data.schema.ConfigSchema
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * iOS home pilot: view-hierarchy dump + injected bottom tab bar on HomeActivity.
 *
 * Clean-room: every view here is built in code; nothing is copied from MBWhatsApp.
 * WhatsApp resource entry names are stripped, so the stock bottom navigation is
 * located structurally (geometry + contentDescription/text), never by resource ID.
 *
 * Fail-open contract: any failure removes partial injection, restores stock views,
 * logs once per process, and leaves the stock UI untouched.
 */
object IosHomePilot {
    private const val TAB_BAR_TAG = "wpios_ios_tab_bar"
    private const val DIAG_TAG = "wpios_ios_diag_pill"
    private const val MAX_DUMP_DEPTH = 12
    private const val MAX_DUMP_NODES = 400
    private const val MAX_SEARCH_NODES = 8000
    private const val DUMP_LINES_PER_LOG = 40
    private val RETRY_DELAYS_MS = longArrayOf(150L, 350L, 700L, 1200L)

    private data class TabSpec(val label: String, val keywords: List<String>, val iconKind: Int)

    private data class NavLookupResult(val nav: View?, val visited: Int, val source: String)

    // Fallback labels match stock WhatsApp's Indonesian locale; when the stock
    // tab target carries visible text, that text is reused instead. Keywords
    // cover English + Indonesian locales, including the optional 5th Settings tab.
    private val TABS = listOf(
        TabSpec("Chat", listOf("chat", "chats", "obrolan"), TabIconView.KIND_CHAT),
        TabSpec("Pembaruan", listOf("pembaruan", "updates", "status"), TabIconView.KIND_UPDATES),
        TabSpec("Komunitas", listOf("komunitas", "communities"), TabIconView.KIND_COMMUNITIES),
        TabSpec("Panggilan", listOf("panggilan", "calls", "telepon"), TabIconView.KIND_CALLS),
        TabSpec("Pengaturan", listOf("pengaturan", "setelan", "settings", "alat", "tools"), TabIconView.KIND_SETTINGS),
    )

    private class PilotState(val dark: Boolean) {
        var bar: View? = null
        var pending: Boolean = false
        var retryAttempt: Int = 0
        var retryRunnable: Runnable? = null
        var stockNav: WeakReference<View>? = null
        var stockNavOriginalVisibility: Int = View.VISIBLE
        var selectedIndex: Int = 0
        var barBottomOffset: Int = 0
        var stockHidden: Boolean = false
        var switchVerified: Boolean = false
        var activeSpecs: List<TabSpec> = TABS.take(4)
        val tabViews = mutableListOf<Pair<TabIconView, TextView>>()
        val tabTargets = HashMap<Int, WeakReference<View>>()
    }

    private val states = WeakHashMap<Activity, PilotState>()
    private val dumpedClasses = mutableSetOf<String>()
    private val failureLogged = AtomicBoolean(false)

    fun onActivityResumed(activity: Activity, cfg: ConfigSchema, ctx: HookInstallContext) {
        val className = activity.javaClass.name
        val isHome = className == SignatureScanner.WA_HOME_ACTIVITY
        val isConversation = className == SignatureScanner.WA_CONVERSATION
        if (!isHome && !isConversation) return
        val enabled = cfg.masterEnabled == true && cfg.interfaceConfig?.iosThemeEnabled == true
        if (!enabled) {
            if (isHome) cleanup(activity)
            return
        }
        dumpHierarchyOnce(activity, ctx)
        if (isHome) {
            runCatching { ensureTabBar(activity, cfg, ctx) }
                .onFailure { err -> failOpen(activity, ctx, err) }
        }
    }

    /** Removes injected views for one activity and restores the stock navigation. */
    fun cleanup(activity: Activity) {
        removeDiagnostic(activity)
        val state = synchronized(states) { states.remove(activity) } ?: run {
            removeStrayBar(activity)
            return
        }
        runCatching {
            state.retryRunnable?.let { r -> activity.window?.decorView?.removeCallbacks(r) }
        }
        state.retryRunnable = null
        state.pending = false
        runCatching { (state.bar?.parent as? ViewGroup)?.removeView(state.bar) }
        runCatching { state.stockNav?.get()?.visibility = state.stockNavOriginalVisibility }
        state.bar = null
        state.tabViews.clear()
        state.tabTargets.clear()
    }

    /** Hot-reload / teardown path: clean every tracked activity. */
    fun cleanupAll() {
        val activities = synchronized(states) { states.keys.toList() }
        activities.forEach { cleanup(it) }
    }

    private fun failOpen(activity: Activity, ctx: HookInstallContext, err: Throwable) {
        runCatching { cleanup(activity) }
        ctx.logWarn(
            "ios pilot state=failed reason=exception:${err.javaClass.simpleName}",
            err,
        )
        if (activity.javaClass.name == SignatureScanner.WA_HOME_ACTIVITY) {
            showDiagnostic(activity, "WPIOS UI: error ${err.javaClass.simpleName}")
        }
        failureLogged.set(true)
    }

    /**
     * Overlays go into window.decorView, a real FrameLayout, never into
     * android.R.id.content: WhatsApp's content root is not guaranteed to be a
     * FrameLayout, and converted LayoutParams lose gravity, dropping the bar
     * into WhatsApp's layout flow where it can cover/push the bottom
     * navigation and swallow its touches (unpressable Home menu report).
     */
    private fun overlayRoot(activity: Activity): FrameLayout? =
        activity.window?.decorView as? FrameLayout

    private fun removeStrayBar(activity: Activity) {
        runCatching {
            // Same parent the bar is added to (decorView), plus the legacy
            // content root for bars left by an older generation.
            overlayRoot(activity)?.let { root ->
                root.findViewWithTag<View>(TAB_BAR_TAG)?.let { root.removeView(it) }
            }
            activity.findViewById<ViewGroup>(android.R.id.content)?.let { root ->
                root.findViewWithTag<View>(TAB_BAR_TAG)?.let { root.removeView(it) }
            }
        }
    }

    /**
     * Visible fail-open diagnostic: silent no-injection looks identical to
     * "module not loaded" on device, so say why on screen. Same overlay rules
     * as the tab bar (decorView, own height only, above the stock nav, never
     * covering it) and non-clickable so it cannot swallow menu touches.
     */
    @SuppressLint("SetTextI18n")
    private fun showDiagnostic(activity: Activity, text: String) {
        runCatching {
            val root = overlayRoot(activity) ?: return
            val density = activity.resources.displayMetrics.density
            val existing = root.findViewWithTag<TextView>(DIAG_TAG)
            if (existing != null) {
                existing.text = text
                existing.bringToFront()
                return
            }
            val pill = TextView(activity).apply {
                tag = DIAG_TAG
                this.text = text
                textSize = 11f
                gravity = Gravity.CENTER
                isClickable = false
                isFocusable = false
                setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(
                    (14 * density).toInt(), (7 * density).toInt(),
                    (14 * density).toInt(), (7 * density).toInt(),
                )
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(Color.parseColor("#CCFF3B30"))
                    setStroke(
                        (1 * density).toInt().coerceAtLeast(1),
                        Color.argb(90, 255, 255, 255),
                    )
                }
                elevation = 12f * density
            }
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                // Above stock nav (~56dp) + system inset clearance.
                bottomMargin = (120 * density).toInt()
            }
            root.addView(pill, lp)
            pill.bringToFront()
        }
    }

    private fun removeDiagnostic(activity: Activity) {
        runCatching {
            overlayRoot(activity)?.let { root ->
                root.findViewWithTag<View>(DIAG_TAG)?.let { root.removeView(it) }
            }
        }
    }

    /** How many of the four tab labels exist anywhere in the hierarchy. */
    private fun countTabLabels(root: View): Int =
        TABS.count { findTabTarget(root, it) != null }

    // ------------------------------------------------------------------ dump

    private fun dumpHierarchyOnce(activity: Activity, ctx: HookInstallContext) {
        val className = activity.javaClass.name
        val first = synchronized(dumpedClasses) { dumpedClasses.add(className) }
        if (!first) return
        val decor = activity.window?.decorView ?: return
        // Post so the hierarchy is laid out and bounds are meaningful.
        decor.post {
            runCatching {
                val lines = mutableListOf<String>()
                var nodes = 0
                fun walk(view: View, depth: Int) {
                    if (depth > MAX_DUMP_DEPTH || nodes >= MAX_DUMP_NODES) return
                    nodes++
                    lines.add(describe(view, depth))
                    if (view is ViewGroup) {
                        for (i in 0 until view.childCount) walk(view.getChildAt(i), depth + 1)
                    }
                }
                walk(decor, 0)
                ctx.logInfo("viewdump begin class=$className nodes=$nodes")
                lines.chunked(DUMP_LINES_PER_LOG).forEach { chunk ->
                    ctx.logInfo("viewdump\n" + chunk.joinToString("\n"))
                }
                ctx.logInfo("viewdump end class=$className")
            }.onFailure { err ->
                if (failureLogged.compareAndSet(false, true)) {
                    ctx.logWarn("viewdump failed: ${err.javaClass.simpleName}", err)
                }
            }
        }
    }

    private fun describe(view: View, depth: Int): String {
        val indent = "  ".repeat(depth)
        val idName = if (view.id != View.NO_ID) {
            runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() ?: view.id.toString()
        } else {
            "-"
        }
        val loc = IntArray(2)
        runCatching { view.getLocationOnScreen(loc) }
        val desc = view.contentDescription?.toString()?.replace('\n', ' ')?.take(48).orEmpty()
        val text = (view as? TextView)?.text?.toString()?.replace('\n', ' ')?.take(40).orEmpty()
        val vis = when (view.visibility) {
            View.VISIBLE -> "V"
            View.INVISIBLE -> "I"
            else -> "G"
        }
        return "$indent${view.javaClass.name} id=$idName vis=$vis click=${view.isClickable} " +
            "bounds=[${loc[0]},${loc[1]} ${view.width}x${view.height}] desc=\"$desc\" text=\"$text\""
    }

    // -------------------------------------------------------------- tab bar

    private fun isDark(activity: Activity, cfg: ConfigSchema): Boolean {
        val explicit = cfg.interfaceConfig?.darkThemeEnabled
        if (explicit != null) return explicit
        return (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun ensureTabBar(activity: Activity, cfg: ConfigSchema, ctx: HookInstallContext) {
        val dark = isDark(activity, cfg)
        val existing = synchronized(states) { states[activity] }
        if (existing != null && existing.dark == dark &&
            (existing.pending || existing.bar?.isAttachedToWindow == true)
        ) {
            return
        }
        if (existing != null) cleanup(activity)

        val state = PilotState(dark)
        state.pending = true
        synchronized(states) { states[activity] = state }
        val decor = activity.window?.decorView ?: run {
            synchronized(states) { states.remove(activity) }
            return
        }
        val activityRef = WeakReference(activity)
        decor.post {
            val act = activityRef.get() ?: return@post
            if (act.isFinishing || act.isDestroyed) return@post
            runCatching { injectTabBar(act, state, ctx) }
                .onFailure { err -> failOpen(act, ctx, err) }
            if (state.retryRunnable == null) {
                state.pending = false
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun injectTabBar(activity: Activity, state: PilotState, ctx: HookInstallContext) {
        val root = overlayRoot(activity)
            ?: throw IllegalStateException("decorView is not a FrameLayout")
        val density = activity.resources.displayMetrics.density

        // A tagged bar without tracked state means a previous hot-reload generation
        // left it behind; remove it and un-hide the stock nav before re-detecting.
        val stray = root.findViewWithTag<View>(TAB_BAR_TAG)
        if (stray != null) {
            root.removeView(stray)
            findStockNav(root, density).nav?.let { nav ->
                if (nav.visibility == View.INVISIBLE) nav.visibility = View.VISIBLE
            }
        }

        // Fail-open: without a located stock nav we cannot know what our bar
        // would cover, so retry across lazy inflation/layout passes before showing
        // a diagnostic and leaving the stock UI untouched.
        val lookup = findStockNav(root, density)
        val stockNav = lookup.nav ?: run {
            if (state.retryAttempt < RETRY_DELAYS_MS.size && !activity.isFinishing && !activity.isDestroyed) {
                val delayMs = RETRY_DELAYS_MS[state.retryAttempt]
                state.retryAttempt++
                state.pending = true
                val actRef = WeakReference(activity)
                val retry = Runnable {
                    val act = actRef.get() ?: return@Runnable
                    if (act.isFinishing || act.isDestroyed) return@Runnable
                    val current = synchronized(states) { states[act] }
                    if (current !== state) return@Runnable
                    state.retryRunnable = null
                    runCatching { injectTabBar(act, state, ctx) }
                        .onFailure { err -> failOpen(act, ctx, err) }
                    if (state.bar != null) state.pending = false
                }
                state.retryRunnable = retry
                root.postDelayed(retry, delayMs)
                return
            }
            val labels = countTabLabels(root)
            ctx.logWarn(
                "ios pilot state=failed reason=nav_not_found labelsFound=$labels/${TABS.size} " +
                    "visited=${lookup.visited} attempts=${state.retryAttempt + 1}; tab bar not injected",
            )
            showDiagnostic(activity, "WPIOS UI: nav not found ($labels, n=${lookup.visited})")
            synchronized(states) { states.remove(activity) }
            state.pending = false
            return
        }
        state.retryRunnable = null
        state.pending = false
        state.stockNav = WeakReference(stockNav)
        state.stockNavOriginalVisibility = stockNav.visibility
        cacheTabTargets(state, stockNav)
        val activeTabs = state.activeSpecs
        state.selectedIndex = detectSelectedIndex(state, stockNav)
        // Hide the stock nav only if every tab has a clickable stock target to
        // forward to. Otherwise keep it visible and park our bar above it, so
        // the Home menu stays pressable no matter what.
        val canSwitchAll = activeTabs.isNotEmpty() && activeTabs.indices.all { index ->
            state.tabTargets[index]?.get()?.let { clickableSelfOrAncestor(it) } != null
        }
        state.stockHidden = canSwitchAll
        state.barBottomOffset = if (canSwitchAll) 0 else stockNav.height

        val dark = state.dark
        val selectedColor = Color.parseColor(if (dark) "#0A84FF" else "#007AFF")
        val unselectedColor = Color.parseColor(if (dark) "#98989F" else "#8E8E93")

        // Exact bar height everywhere. Device bug 2026-12-24: a MATCH_PARENT
        // background inside WRAP_CONTENT ancestors expanded the bar full-screen,
        // dimming WhatsApp and parking the tabs at the top over the status bar.
        // No ancestor of the background may be wrap-content height again.
        val barHeight = (53 * density).toInt()
        val hairlineHeight = (0.6f * density).toInt().coerceAtLeast(1)
        val bar = LinearLayout(activity).apply {
            tag = TAB_BAR_TAG
            orientation = LinearLayout.VERTICAL
            elevation = 12f * density
        }
        // Background layer: solid translucent iOS material only. A RenderEffect
        // blur here would blur its own solid colour (pointless) and true
        // backdrop blur is unavailable for an in-window overlay.
        val background = View(activity).apply {
            setBackgroundColor(Color.parseColor(if (dark) "#E61C1C1E" else "#E6F2F2F7"))
        }
        val hairline = View(activity).apply {
            setBackgroundColor(Color.argb(if (dark) 70 else 45, 142, 142, 147))
        }
        val tabsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val activityRef = WeakReference(activity)
        activeTabs.forEachIndexed { index, spec ->
            val icon = TabIconView(activity, spec.iconKind).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val labelText = stockLabelText(state, index, spec)
            val label = TextView(activity).apply {
                text = labelText
                textSize = 10f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val tab = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = labelText
                setPadding(0, (5 * density).toInt(), 0, (3 * density).toInt())
                setOnClickListener {
                    val act = activityRef.get() ?: return@setOnClickListener
                    onTabClicked(act, index, ctx)
                }
            }
            tab.addView(
                icon,
                LinearLayout.LayoutParams((25 * density).toInt(), (25 * density).toInt()),
            )
            tab.addView(
                label,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            tabsRow.addView(
                tab,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
            )
            state.tabViews.add(icon to label)
        }
        applySelectionColors(state, selectedColor, unselectedColor)

        val frame = FrameLayout(activity)
        frame.addView(
            background,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        column.addView(
            hairline,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hairlineHeight),
        )
        column.addView(
            tabsRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                barHeight - hairlineHeight,
            ),
        )
        frame.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        bar.addView(
            frame,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                barHeight,
            ),
        )

        // The bar occupies exactly barHeight at the decor bottom; it is never
        // a full-screen layer, so touches outside it reach WhatsApp untouched.
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            barHeight,
        ).apply { gravity = Gravity.BOTTOM }
        root.addView(bar, lp)
        bar.bringToFront()
        state.bar = bar

        // Hide (INVISIBLE, layout-preserving) the stock nav only when every
        // tab can forward its tap; otherwise it stays visible below our bar.
        if (state.stockHidden) {
            stockNav.visibility = View.INVISIBLE
        }
        bar.setOnApplyWindowInsetsListener { _, insets ->
            activityRef.get()?.let { act -> adjustBottomMargin(act, state) }
            insets
        }
        bar.post {
            adjustBottomMargin(activity, state)
            // Post-layout self-check: proves on device that the bar is a
            // bottom strip of barHeight, not a full-screen layer again.
            bar.post {
                val loc = IntArray(2)
                runCatching { bar.getLocationOnScreen(loc) }
                val margin = (bar.layoutParams as? FrameLayout.LayoutParams)?.bottomMargin ?: -1
                ctx.logInfo(
                    "ios pilot bar bounds top=${loc[1]} height=${bar.height} " +
                        "expectedHeight=$barHeight bottomMargin=$margin",
                )
            }
        }
        removeDiagnostic(activity)
        ctx.registry.incrementIntercept("interface.ios_theme")
        ctx.logInfo(
            "ios pilot state=${if (state.stockHidden) "active" else "parked"} " +
                "source=${lookup.source} visited=${lookup.visited} dark=$dark " +
                "targets=${state.tabTargets.size}/${activeTabs.size} " +
                "stockHidden=${state.stockHidden}",
        )
    }

    private fun applySelectionColors(state: PilotState, selected: Int, unselected: Int) {
        state.tabViews.forEachIndexed { index, (icon, label) ->
            val color = if (index == state.selectedIndex) selected else unselected
            icon.setIconColor(color)
            label.setTextColor(color)
        }
    }

    private fun onTabClicked(activity: Activity, index: Int, ctx: HookInstallContext) {
        val state = synchronized(states) { states[activity] } ?: return
        runCatching {
            var target = state.tabTargets[index]?.get()
            if (target == null || !target.isAttachedToWindow) {
                val root = overlayRoot(activity)
                val nav = state.stockNav?.get()
                if (nav != null) cacheTabTargets(state, nav)
                if (state.tabTargets[index]?.get() == null && root != null) {
                    // Stock nav may have been rebuilt; search the whole hierarchy once.
                    val spec = state.activeSpecs.getOrNull(index)
                    if (spec != null) {
                        findTabTarget(root, spec)?.let {
                            state.tabTargets[index] = WeakReference(it)
                        }
                    }
                }
                target = state.tabTargets[index]?.get()
            }
            val clickable = target?.let { clickableSelfOrAncestor(it) }
            val dispatched = clickable?.performClick() == true
            if (dispatched) {
                state.selectedIndex = index
                val dark = state.dark
                applySelectionColors(
                    state,
                    Color.parseColor(if (dark) "#0A84FF" else "#007AFF"),
                    Color.parseColor(if (dark) "#98989F" else "#8E8E93"),
                )
                ctx.registry.incrementIntercept("interface.ios_theme")
                verifySwitchOrRestoreStock(activity, state, index, target, clickable, ctx)
            } else if (failureLogged.compareAndSet(false, true)) {
                ctx.logWarn("ios pilot tab target not found index=$index; tap ignored")
            }
        }.onFailure { err -> failOpen(activity, ctx, err) }
    }

    /**
     * First forwarded tap is verified: if the stock item does not become
     * selected shortly after performClick, switching is not actually working,
     * so the stock nav is restored and our bar parks above it (fail-open:
     * the Home menu must always remain pressable).
     */
    private fun verifySwitchOrRestoreStock(
        activity: Activity,
        state: PilotState,
        index: Int,
        target: View?,
        clickable: View?,
        ctx: HookInstallContext,
    ) {
        if (state.switchVerified || !state.stockHidden) return
        val bar = state.bar ?: return
        bar.postDelayed({
            runCatching {
                if (state.switchVerified) return@runCatching
                val selected = isTabViewSelected(target, clickable, state.stockNav?.get()) ||
                    run {
                        val desc = target?.contentDescription?.toString()?.lowercase().orEmpty()
                        "selected" in desc || "dipilih" in desc
                    }
                if (selected) {
                    state.switchVerified = true
                    ctx.logInfo("ios pilot tab switching verified index=$index")
                } else {
                    val nav = state.stockNav?.get()
                    if (nav != null) {
                        nav.visibility = state.stockNavOriginalVisibility
                        state.barBottomOffset = nav.height
                        state.stockHidden = false
                        adjustBottomMargin(activity, state)
                    }
                    ctx.logWarn(
                        "ios pilot tab switch unverified index=$index; stock nav restored",
                    )
                }
            }
        }, 400L)
    }

    private fun adjustBottomMargin(activity: Activity, state: PilotState) {
        runCatching {
            val bar = state.bar ?: return
            val decor = activity.window?.decorView ?: return
            val insets = decor.rootWindowInsets ?: return
            val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            // Bar lives in decorView (full window), so it must clear the system
            // navigation inset itself, plus the stock nav height when that nav
            // is kept visible below it.
            val margin = navBottom + state.barBottomOffset
            val lp = bar.layoutParams as? FrameLayout.LayoutParams ?: return
            if (lp.bottomMargin != margin) {
                lp.bottomMargin = margin
                bar.layoutParams = lp
            }
        }
    }

    // ------------------------------------------------------- stock nav hunt

    /**
     * Iterative BFS over decorView (no recursion limit, up to MAX_SEARCH_NODES).
     * Prefers verified WhatsApp 2.27.1.71 bottom-bar classes (WDSBottomBar /
     * HomeLegacyBottomNavigationView / X.1N4 / X.1N2) before falling back to
     * bottom-docked structural/keyword matching.
     */
    private fun findStockNav(root: ViewGroup, density: Float): NavLookupResult {
        val queue = ArrayDeque<View>()
        queue.add(root)
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val rootBottom = rootLoc[1] + root.height
        var bestFallback: View? = null
        var bestScore = 0
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_SEARCH_NODES) {
            val view = queue.removeFirst()
            visited++
            if (view !== root && view.tag == TAB_BAR_TAG) continue
            if (view is ViewGroup && view !== root && view.visibility != View.GONE) {
                if (SignatureScanner.isBottomBarViewClass(view.javaClass) &&
                    view.width > root.width * 0.5f &&
                    view.height > 0
                ) {
                    return NavLookupResult(view, visited, "class:${view.javaClass.simpleName}")
                }
                if (view.width > root.width * 0.7f &&
                    view.height in (40 * density).toInt()..(130 * density).toInt()
                ) {
                    val loc = IntArray(2)
                    view.getLocationOnScreen(loc)
                    val bottomGap = rootBottom - (loc[1] + view.height)
                    if (bottomGap in 0..(160 * density).toInt()) {
                        val kwScore = TABS.count { findTabTarget(view, it) != null }
                        val directCount = extractDirectTabChildren(view).size
                        val score = maxOf(kwScore, if (directCount in 3..6) directCount else 0)
                        if (score >= 3 && score > bestScore) {
                            bestFallback = view
                            bestScore = score
                        }
                    }
                }
            }
            if (view is ViewGroup && view.visibility != View.GONE) {
                for (i in 0 until view.childCount) {
                    queue.add(view.getChildAt(i))
                }
            }
        }
        return NavLookupResult(bestFallback, visited, if (bestFallback != null) "fallback:$bestScore" else "none")
    }

    /**
     * Extracts the ordered clickable tab item views (`X.1Ql` children inside `X.1Ok`)
     * directly from a WDSBottomBar / NavigationBarView hierarchy, independent of locale.
     */
    private fun extractDirectTabChildren(nav: View): List<View> {
        // First try WDSBottomBar / X.1N2.getMenuView() via reflection.
        val menuView = runCatching {
            val m = nav.javaClass.getMethod("getMenuView")
            m.invoke(nav) as? ViewGroup
        }.getOrNull()
        // In WA 2.27.1.71 DEX, X.1Ok holds the ordered tab item array in field `A0J: [LX/1Ql;`.
        if (menuView != null) {
            val itemsField = SignatureScanner.readObjectField(
                menuView,
                SignatureScanner.WA_MENU_VIEW_ITEMS_FIELD,
            )
            if (itemsField is Array<*>) {
                val directViews = itemsField.mapNotNull { it as? View }
                    .filter { it.visibility != View.GONE }
                if (directViews.size in 3..6) {
                    return directViews
                }
            }
        }
        val searchRoot = menuView ?: (nav as? ViewGroup) ?: return emptyList()

        val queue = ArrayDeque<ViewGroup>()
        queue.add(searchRoot)
        var hops = 0
        while (queue.isNotEmpty() && hops < 16) {
            val group = queue.removeFirst()
            hops++
            val clickableChildren = mutableListOf<View>()
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.visibility != View.GONE && child.isClickable) {
                    clickableChildren.add(child)
                }
            }
            if (clickableChildren.size in 3..6) {
                return clickableChildren
            }
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is ViewGroup && child.visibility != View.GONE) {
                    queue.add(child)
                }
            }
        }
        return emptyList()
    }

    private fun extractViewTexts(root: View): List<String> {
        val texts = mutableListOf<String>()
        val queue = ArrayDeque<View>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 40) {
            val v = queue.removeFirst()
            visited++
            (v as? TextView)?.text?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() && it.any { ch -> ch.isLetter() } }
                ?.let { texts.add(it) }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) queue.add(v.getChildAt(i))
            }
        }
        return texts
    }

    private fun matchTabSpec(view: View, fallbackIndex: Int): TabSpec {
        val desc = view.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val texts = extractViewTexts(view).map { it.lowercase() }
        for (spec in TABS) {
            if (spec.keywords.any { kw ->
                    desc == kw || desc.startsWith("$kw ") || desc.startsWith("$kw,") ||
                        texts.any { t -> t == kw || t.startsWith("$kw ") }
                }
            ) {
                return spec
            }
        }
        return TABS.getOrElse(fallbackIndex) {
            TabSpec(
                label = "Tab ${fallbackIndex + 1}",
                keywords = emptyList(),
                iconKind = fallbackIndex.coerceAtMost(TabIconView.KIND_SETTINGS),
            )
        }
    }

    private fun cacheTabTargets(state: PilotState, nav: View) {
        state.tabTargets.clear()
        val directChildren = extractDirectTabChildren(nav)
        if (directChildren.size >= 3) {
            val specs = mutableListOf<TabSpec>()
            directChildren.forEachIndexed { idx, child ->
                specs.add(matchTabSpec(child, idx))
                state.tabTargets[idx] = WeakReference(child)
            }
            state.activeSpecs = specs
            return
        }
        val matched = mutableListOf<TabSpec>()
        TABS.forEach { spec ->
            val target = findTabTarget(nav, spec)
            if (target != null) {
                state.tabTargets[matched.size] = WeakReference(target)
                matched.add(spec)
            }
        }
        state.activeSpecs = if (matched.size >= 3) matched else TABS.take(4)
    }

    /**
     * Visible label for our tab: reuse the stock target's own text when it has
     * any (locale always matches WhatsApp), else the Indonesian fallback.
     * Badge counts (pure digits) are never labels.
     */
    private fun stockLabelText(state: PilotState, index: Int, spec: TabSpec): String {
        val target = state.tabTargets[index]?.get() ?: return spec.label
        val texts = extractViewTexts(target)
        return texts.firstOrNull { text ->
            spec.keywords.any { keyword -> text.lowercase() == keyword }
        } ?: texts.firstOrNull { it.length in 2..24 } ?: spec.label
    }

    private fun isTabViewSelected(target: View?, clickable: View?, stockNav: View?): Boolean {
        if (target?.isSelected == true || target?.isActivated == true ||
            clickable?.isSelected == true || clickable?.isActivated == true
        ) {
            return true
        }
        val selectedId = runCatching {
            stockNav?.javaClass?.getMethod("getSelectedItemId")?.invoke(stockNav) as? Int
        }.getOrNull() ?: return false
        val itemId = runCatching {
            val itemData = target?.javaClass?.getMethod("getItemData")?.invoke(target)
                ?: clickable?.javaClass?.getMethod("getItemData")?.invoke(clickable)
            itemData?.javaClass?.getMethod("getItemId")?.invoke(itemData) as? Int
        }.getOrNull()
        return itemId != null && itemId == selectedId
    }

    private fun detectSelectedIndex(state: PilotState, stockNav: View?): Int {
        for ((index, ref) in state.tabTargets) {
            val view = ref.get() ?: continue
            val desc = view.contentDescription?.toString()?.lowercase().orEmpty()
            if (isTabViewSelected(view, clickableSelfOrAncestor(view), stockNav) ||
                "selected" in desc || "dipilih" in desc
            ) {
                return index
            }
        }
        return 0
    }

    private fun findTabTarget(scope: View, spec: TabSpec): View? {
        var exact: View? = null
        var partial: View? = null
        var visited = 0
        fun matches(view: View): Int {
            val desc = view.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val text = (view as? TextView)?.text?.toString()?.trim()?.lowercase().orEmpty()
            for (keyword in spec.keywords) {
                if (desc == keyword || text == keyword) return 2
            }
            for (keyword in spec.keywords) {
                if (desc.startsWith("$keyword ") || desc.startsWith("$keyword,") ||
                    text.startsWith("$keyword ")
                ) {
                    return 1
                }
            }
            return 0
        }
        fun walk(view: View) {
            if (visited >= MAX_SEARCH_NODES) return
            visited++
            if (view.tag != TAB_BAR_TAG) {
                when (matches(view)) {
                    2 -> if (exact == null) exact = view
                    1 -> if (partial == null) partial = view
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(scope)
        return exact ?: partial
    }

    private fun clickableSelfOrAncestor(view: View): View? {
        var current: View? = view
        var hops = 0
        while (current != null && hops <= 3) {
            if (current.isClickable) return current
            current = current.parent as? View
            hops++
        }
        return null
    }

    // ------------------------------------------------------------- icon view

    /** Simple stroke icons drawn in code; no copied assets. */
    @SuppressLint("ViewConstructor")
    class TabIconView(context: Context, private val kind: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val rect = RectF()
        private val path = Path()

        fun setIconColor(color: Int) {
            paint.color = color
            fillPaint.color = color
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            paint.strokeWidth = (w * 0.075f).coerceAtLeast(1.5f)
            when (kind) {
                KIND_CHAT -> {
                    rect.set(w * 0.14f, h * 0.16f, w * 0.86f, h * 0.68f)
                    canvas.drawRoundRect(rect, w * 0.16f, w * 0.16f, paint)
                    path.reset()
                    path.moveTo(w * 0.30f, h * 0.68f)
                    path.lineTo(w * 0.28f, h * 0.86f)
                    path.lineTo(w * 0.48f, h * 0.68f)
                    canvas.drawPath(path, paint)
                }
                KIND_UPDATES -> {
                    canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.34f, paint)
                    canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.11f, fillPaint)
                }
                KIND_COMMUNITIES -> {
                    canvas.drawCircle(w * 0.38f, h * 0.36f, w * 0.15f, paint)
                    canvas.drawCircle(w * 0.66f, h * 0.40f, w * 0.12f, paint)
                    rect.set(w * 0.14f, h * 0.52f, w * 0.62f, h * 0.92f)
                    canvas.drawArc(rect, 180f, 180f, false, paint)
                    rect.set(w * 0.46f, h * 0.58f, w * 0.88f, h * 0.94f)
                    canvas.drawArc(rect, 180f, 180f, false, paint)
                }
                KIND_SETTINGS -> {
                    canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.16f, paint)
                    canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.30f, paint)
                    for (angleDeg in 0 until 360 step 45) {
                        val rad = Math.toRadians(angleDeg.toDouble())
                        val cos = Math.cos(rad).toFloat()
                        val sin = Math.sin(rad).toFloat()
                        canvas.drawLine(
                            w * 0.5f + cos * w * 0.30f,
                            h * 0.5f + sin * h * 0.30f,
                            w * 0.5f + cos * w * 0.40f,
                            h * 0.5f + sin * h * 0.40f,
                            paint,
                        )
                    }
                }
                else -> {
                    // Phone handset: thick arc with end caps.
                    rect.set(w * 0.16f, h * 0.10f, w * 0.84f, h * 0.78f)
                    canvas.drawArc(rect, 115f, 150f, false, paint)
                    canvas.drawCircle(w * 0.24f, h * 0.30f, w * 0.10f, fillPaint)
                    canvas.drawCircle(w * 0.76f, h * 0.30f, w * 0.10f, fillPaint)
                }
            }
        }

        companion object {
            const val KIND_CHAT = 0
            const val KIND_UPDATES = 1
            const val KIND_COMMUNITIES = 2
            const val KIND_CALLS = 3
            const val KIND_SETTINGS = 4
        }
    }
}
