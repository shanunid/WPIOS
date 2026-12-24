package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.schema.ConfigSchema
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.WeakHashMap

/**
 * Injects WPIOS Settings directly into WhatsApp:
 * 1) HomeActivity three-dots overflow menu
 * 2) SettingsTabActivity overflow menu + compact quick-access banner pill
 *
 * All UI is clean-room programmatic Android views (no copied assets, no XML resources).
 */
object WpiosInAppSettings {
    const val WPIOS_MENU_ID = 0x5A575049
    private const val SETTINGS_BANNER_TAG = "wpios_settings_banner"

    private val openDialogs = WeakHashMap<Activity, AlertDialog>()
    private val trackedActivities = WeakHashMap<Activity, View>()

    private data class Labels(
        val menuTitle: String,
        val bannerText: String,
        val dialogTitle: String,
        val sectionCore: String,
        val masterSwitch: String,
        val sectionUi: String,
        val iosTheme: String,
        val darkTheme: String,
        val statusBlur: String,
        val chatPreview: String,
        val editedBadge: String,
        val fontLabel: String,
        val sectionPrivacy: String,
        val hideOnline: String,
        val freezeLastSeen: String,
        val hideBlueContacts: String,
        val hideBlueGroups: String,
        val hideBlueBroadcasts: String,
        val hideSecondContacts: String,
        val hideSecondGroups: String,
        val hideSecondBroadcasts: String,
        val blueAfterReply: String,
        val hideTyping: String,
        val antiDeleteMessages: String,
        val antiDeleteStatus: String,
        val hideViewStatus: String,
        val blockCalls: String,
        val aeroplaneMode: String,
        val resetOverrides: String,
        val openAppSync: String,
        val close: String,
        val resetDone: String,
        val appNotFound: String,
        val syncTokenMissing: String,
    )

    private fun labelsFor(activity: Activity, cfg: ConfigSchema): Labels {
        val tag = cfg.interfaceConfig?.languageTag.orEmpty().lowercase(Locale.ROOT)
        val sys = activity.resources.configuration.locales.get(0)?.language.orEmpty().lowercase(Locale.ROOT)
        val isIndo = tag == "in" || tag == "id" || (tag == "system" && (sys == "in" || sys == "id"))
        return if (isIndo) {
            Labels(
                menuTitle = "Pengaturan WPIOS",
                bannerText = "Pengaturan WPIOS",
                dialogTitle = "WPIOS Kontrol Langsung",
                sectionCore = "UTAMA & STATUS HOOK",
                masterSwitch = "Aktifkan WPIOS (Master)",
                sectionUi = "TAMPILAN iOS",
                iosTheme = "Tema & Tab Bar iOS",
                darkTheme = "Mode Gelap",
                statusBlur = "Blur Tampilan Status",
                chatPreview = "Pratinjau Percakapan",
                editedBadge = "Gaya Badge Diedit",
                fontLabel = "Font",
                sectionPrivacy = "PRIVASI",
                hideOnline = "Sembunyikan Online",
                freezeLastSeen = "Bekukan Terakhir Dilihat",
                hideBlueContacts = "Sembunyikan Centang Biru (Kontak)",
                hideBlueGroups = "Sembunyikan Centang Biru (Grup)",
                hideBlueBroadcasts = "Sembunyikan Centang Biru (Siaran)",
                hideSecondContacts = "Sembunyikan Centang 2 (Kontak)",
                hideSecondGroups = "Sembunyikan Centang 2 (Grup)",
                hideSecondBroadcasts = "Sembunyikan Centang 2 (Siaran)",
                blueAfterReply = "Centang Biru Setelah Balas",
                hideTyping = "Sembunyikan Mengetik & Merekam",
                antiDeleteMessages = "Anti-Hapus Pesan",
                antiDeleteStatus = "Anti-Hapus Status",
                hideViewStatus = "Sembunyikan Lihat Status",
                blockCalls = "Blokir Panggilan Masuk",
                aeroplaneMode = "Mode Pesawat (WhatsApp)",
                resetOverrides = "Reset Override",
                openAppSync = "Buka & Sinkron WPIOS",
                close = "Tutup",
                resetDone = "Override lokal direset",
                appNotFound = "Aplikasi WPIOS tidak ditemukan",
                syncTokenMissing = "WPIOS dibuka (buka sekali lagi setelah aktif untuk sinkron)",
            )
        } else {
            Labels(
                menuTitle = "WPIOS Settings",
                bannerText = "WPIOS Settings",
                dialogTitle = "WPIOS Quick Control",
                sectionCore = "CORE & HOOK STATUS",
                masterSwitch = "Enable WPIOS (Master)",
                sectionUi = "iOS INTERFACE",
                iosTheme = "iOS Theme & Tab Bar",
                darkTheme = "Dark Mode",
                statusBlur = "Status View Blur",
                chatPreview = "Conversation Preview",
                editedBadge = "Edited Badge Style",
                fontLabel = "Font",
                sectionPrivacy = "PRIVACY",
                hideOnline = "Hide Online Status",
                freezeLastSeen = "Freeze Last Seen",
                hideBlueContacts = "Hide Blue Ticks (Contacts)",
                hideBlueGroups = "Hide Blue Ticks (Groups)",
                hideBlueBroadcasts = "Hide Blue Ticks (Broadcasts)",
                hideSecondContacts = "Hide 2nd Tick (Contacts)",
                hideSecondGroups = "Hide 2nd Tick (Groups)",
                hideSecondBroadcasts = "Hide 2nd Tick (Broadcasts)",
                blueAfterReply = "Blue Tick After Reply",
                hideTyping = "Hide Typing & Recording",
                antiDeleteMessages = "Anti-Delete Messages",
                antiDeleteStatus = "Anti-Delete Status",
                hideViewStatus = "Hide Status View",
                blockCalls = "Block Incoming Calls",
                aeroplaneMode = "Aeroplane Mode (WhatsApp)",
                resetOverrides = "Reset Overrides",
                openAppSync = "Open & Sync WPIOS",
                close = "Close",
                resetDone = "Local overrides reset",
                appNotFound = "WPIOS app not found",
                syncTokenMissing = "Opened WPIOS (sync requires active libxposed token)",
            )
        }
    }

    fun install(classLoader: ClassLoader, ctx: HookInstallContext) {
        var menuHooks = 0
        val targets = listOf(
            SignatureScanner.WA_HOME_ACTIVITY,
            SignatureScanner.WA_SETTINGS_TAB,
        )
        targets.forEach { className ->
            val clazz = SignatureScanner.loadClassOrNull(classLoader, className) ?: return@forEach
            val onCreateMenu = SignatureScanner.findDeclaredMethodOrNull(
                clazz,
                "onCreateOptionsMenu",
                Menu::class.java,
            ) ?: runCatching { clazz.getMethod("onCreateOptionsMenu", Menu::class.java) }.getOrNull()
            if (onCreateMenu != null) {
                if (ctx.hookExecutable(
                        hookId = "settings_menu.create.$className",
                        executable = onCreateMenu,
                        hooker = XposedInterface.Hooker { chain ->
                            val res = chain.proceed()
                            val activity = chain.thisObject as? Activity ?: return@Hooker res
                            val menu = chain.getArg(0) as? Menu ?: return@Hooker res
                            ensureMenuItem(activity, menu, ctx.config())
                            (res as? Boolean) ?: true
                        },
                    ) != null
                ) menuHooks++
            }

            val onPrepareMenu = SignatureScanner.findDeclaredMethodOrNull(
                clazz,
                "onPrepareOptionsMenu",
                Menu::class.java,
            ) ?: runCatching { clazz.getMethod("onPrepareOptionsMenu", Menu::class.java) }.getOrNull()
            if (onPrepareMenu != null) {
                ctx.hookExecutable(
                    hookId = "settings_menu.prepare.$className",
                    executable = onPrepareMenu,
                    hooker = XposedInterface.Hooker { chain ->
                        val res = chain.proceed()
                        val activity = chain.thisObject as? Activity ?: return@Hooker res
                        val menu = chain.getArg(0) as? Menu ?: return@Hooker res
                        ensureMenuItem(activity, menu, ctx.config())
                        (res as? Boolean) ?: true
                    },
                )
            }

            val onItemSelected = SignatureScanner.findDeclaredMethodOrNull(
                clazz,
                "onOptionsItemSelected",
                MenuItem::class.java,
            ) ?: runCatching { clazz.getMethod("onOptionsItemSelected", MenuItem::class.java) }.getOrNull()
            if (onItemSelected != null) {
                if (ctx.hookExecutable(
                        hookId = "settings_menu.select.$className",
                        executable = onItemSelected,
                        hooker = XposedInterface.Hooker { chain ->
                            val item = chain.getArg(0) as? MenuItem
                            if (item?.itemId == WPIOS_MENU_ID) {
                                val activity = chain.thisObject as? Activity
                                if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                                    showControlDialog(activity, ctx)
                                }
                                return@Hooker true
                            }
                            chain.proceed()
                        },
                    ) != null
                ) menuHooks++
            }
        }
        if (menuHooks > 0) {
            ctx.registry.record("interface.inapp_settings", HookStatus.ACTIVE, "menu_hooks=$menuHooks")
        } else {
            ctx.registry.record("interface.inapp_settings", HookStatus.UNSUPPORTED, "menu_methods_missing")
        }
    }

    fun onActivityResumed(activity: Activity, cfg: ConfigSchema, ctx: HookInstallContext) {
        if (activity.javaClass.name != SignatureScanner.WA_SETTINGS_TAB) return
        ensureSettingsBanner(activity, cfg, ctx)
    }

    fun cleanup(activity: Activity) {
        synchronized(openDialogs) {
            runCatching { openDialogs.remove(activity)?.dismiss() }
        }
        synchronized(trackedActivities) {
            trackedActivities.remove(activity)?.let { v ->
                runCatching { (v.parent as? ViewGroup)?.removeView(v) }
            }
        }
        runCatching {
            (activity.window?.decorView as? FrameLayout)
                ?.findViewWithTag<View>(SETTINGS_BANNER_TAG)
                ?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
    }

    fun cleanupAll() {
        val acts = synchronized(trackedActivities) { trackedActivities.keys.toList() } +
            synchronized(openDialogs) { openDialogs.keys.toList() }
        acts.distinct().forEach { cleanup(it) }
    }

    private fun ensureMenuItem(activity: Activity, menu: Menu, cfg: ConfigSchema) {
        runCatching {
            val title = labelsFor(activity, cfg).menuTitle
            val existing = menu.findItem(WPIOS_MENU_ID)
            if (existing != null) {
                existing.isVisible = true
                existing.isEnabled = true
                existing.title = title
                return
            }
            val added = menu.add(Menu.NONE, WPIOS_MENU_ID, 999, title)
            added.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            added.isVisible = true
            added.isEnabled = true
        }
    }

    @SuppressLint("SetTextI18n")
    private fun ensureSettingsBanner(activity: Activity, cfg: ConfigSchema, ctx: HookInstallContext) {
        val root = activity.window?.decorView as? FrameLayout ?: return
        val existing = root.findViewWithTag<View>(SETTINGS_BANNER_TAG)
        val labels = labelsFor(activity, cfg)
        val dark = cfg.interfaceConfig?.darkThemeEnabled != false
        if (existing != null) {
            (existing as? TextView)?.text = "\u2699  ${labels.bannerText}"
            existing.bringToFront()
            return
        }
        val density = activity.resources.displayMetrics.density
        val ref = WeakReference(activity)
        val banner = TextView(activity).apply {
            tag = SETTINGS_BANNER_TAG
            text = "\u2699  ${labels.bannerText}"
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(
                (18 * density).toInt(),
                (10 * density).toInt(),
                (18 * density).toInt(),
                (10 * density).toInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(if (dark) "#E60A84FF" else "#E6007AFF"))
                setStroke(
                    (1 * density).toInt().coerceAtLeast(1),
                    Color.argb(90, 255, 255, 255),
                )
            }
            elevation = 12f * density
            setOnClickListener {
                val act = ref.get() ?: return@setOnClickListener
                showControlDialog(act, ctx)
            }
        }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = (24 * density).toInt()
        }
        root.addView(banner, lp)
        banner.bringToFront()
        fun applyBannerInset() {
            runCatching {
                val insets = root.rootWindowInsets ?: return@runCatching
                val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                } else {
                    @Suppress("DEPRECATION")
                    insets.systemWindowInsetBottom
                }
                val blp = banner.layoutParams as? FrameLayout.LayoutParams ?: return@runCatching
                val target = navBottom + (16 * density).toInt()
                if (blp.bottomMargin != target) {
                    blp.bottomMargin = target
                    banner.layoutParams = blp
                }
            }
        }
        banner.setOnApplyWindowInsetsListener { _, insets ->
            applyBannerInset()
            insets
        }
        banner.post { applyBannerInset() }
        synchronized(trackedActivities) { trackedActivities[activity] = banner }
    }

    @SuppressLint("SetTextI18n")
    fun showControlDialog(activity: Activity, ctx: HookInstallContext) {
        if (activity.isFinishing || activity.isDestroyed) return
        synchronized(openDialogs) {
            runCatching { openDialogs.remove(activity)?.dismiss() }
        }
        val density = activity.resources.displayMetrics.density
        val initial = ctx.config().normalized()
        val labels = labelsFor(activity, initial)
        val dark = initial.interfaceConfig?.darkThemeEnabled != false
        val bgCanvas = Color.parseColor(if (dark) "#0B0B0D" else "#F2F2F7")
        val bgCard = Color.parseColor(if (dark) "#1C1C1E" else "#FFFFFF")
        val inkPrimary = Color.parseColor(if (dark) "#FFFFFF" else "#000000")
        val inkSecondary = Color.parseColor(if (dark) "#98989F" else "#6E6E73")
        val dividerColor = Color.parseColor(if (dark) "#2C2C2E" else "#E5E5EA")
        val accent = Color.parseColor(if (dark) "#0A84FF" else "#007AFF")

        var working = initial
        lateinit var dialog: AlertDialog

        fun commit(next: ConfigSchema, refreshHomeUi: Boolean = false) {
            working = next.normalized()
            ctx.updateConfigFromInApp(activity, working)
            if (refreshHomeUi) {
                InterfaceHooks.applyIosChrome(activity, working)
                IosHomePilot.onActivityResumed(activity, working, ctx)
            }
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgCanvas)
            setPadding(
                (16 * density).toInt(),
                (16 * density).toInt(),
                (16 * density).toInt(),
                (12 * density).toInt(),
            )
        }

        val header = TextView(activity).apply {
            text = labels.dialogTitle
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(inkPrimary)
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        val statusSummary = TextView(activity).apply {
            text = ctx.registry.summaryLine(ctx.apiVersion(), ctx.revision())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(inkSecondary)
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        container.addView(header)
        container.addView(statusSummary)

        fun addSectionHeader(title: String) {
            val tv = TextView(activity).apply {
                text = title
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(inkSecondary)
                setPadding(
                    (8 * density).toInt(),
                    (12 * density).toInt(),
                    (8 * density).toInt(),
                    (6 * density).toInt(),
                )
            }
            container.addView(tv)
        }

        fun makeCard(): LinearLayout {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(bgCard)
                }
            }
            container.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            return card
        }

        fun addDivider(card: LinearLayout) {
            val d = View(activity).apply { setBackgroundColor(dividerColor) }
            card.addView(
                d,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (0.6f * density).toInt().coerceAtLeast(1),
                ).apply { marginStart = (14 * density).toInt() },
            )
        }

        fun addToggleRow(
            card: LinearLayout,
            withDivider: Boolean,
            label: String,
            initialChecked: Boolean,
            onToggle: (Boolean) -> Unit,
        ) {
            if (withDivider) addDivider(card)
            var checked = initialChecked
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    (14 * density).toInt(),
                    (10 * density).toInt(),
                    (14 * density).toInt(),
                    (10 * density).toInt(),
                )
                isClickable = true
                isFocusable = true
            }
            val tv = TextView(activity).apply {
                text = label
                textSize = 14f
                setTextColor(inkPrimary)
            }
            row.addView(
                tv,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            val toggle = createIosToggleView(activity, density, checked, accent)
            fun flip() {
                checked = !checked
                updateIosToggleView(toggle, density, checked, accent)
                onToggle(checked)
            }
            row.setOnClickListener { flip() }
            toggle.setOnClickListener { flip() }
            row.addView(
                toggle,
                LinearLayout.LayoutParams((46 * density).toInt(), (26 * density).toInt()),
            )
            card.addView(row)
        }

        // Section 1: Core
        addSectionHeader(labels.sectionCore)
        val coreCard = makeCard()
        addToggleRow(coreCard, false, labels.masterSwitch, working.masterEnabled == true) { v ->
            commit(working.copy(masterEnabled = v), refreshHomeUi = true)
        }

        // Section 2: Interface
        addSectionHeader(labels.sectionUi)
        val uiCard = makeCard()
        addToggleRow(uiCard, false, labels.iosTheme, working.interfaceConfig?.iosThemeEnabled == true) { v ->
            commit(working.copy(interfaceConfig = working.interfaceConfig!!.copy(iosThemeEnabled = v)), refreshHomeUi = true)
        }
        addToggleRow(uiCard, true, labels.darkTheme, working.interfaceConfig?.darkThemeEnabled == true) { v ->
            commit(working.copy(interfaceConfig = working.interfaceConfig!!.copy(darkThemeEnabled = v)), refreshHomeUi = true)
            dialog.dismiss()
            showControlDialog(activity, ctx)
        }
        addToggleRow(uiCard, true, labels.statusBlur, working.interfaceConfig?.statusViewBlurEnabled == true) { v ->
            commit(working.copy(interfaceConfig = working.interfaceConfig!!.copy(statusViewBlurEnabled = v)))
        }
        addToggleRow(uiCard, true, labels.chatPreview, working.interfaceConfig?.conversationPreviewEnabled == true) { v ->
            commit(working.copy(interfaceConfig = working.interfaceConfig!!.copy(conversationPreviewEnabled = v)))
        }
        addToggleRow(uiCard, true, labels.editedBadge, working.interfaceConfig?.editedMessageStylingEnabled == true) { v ->
            commit(working.copy(interfaceConfig = working.interfaceConfig!!.copy(editedMessageStylingEnabled = v)))
        }
        // Font cycle row
        addDivider(uiCard)
        val fontFamilies = listOf("sf_rounded", "sf_pro", "inter", "system")
        val fontRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                (14 * density).toInt(),
                (12 * density).toInt(),
                (14 * density).toInt(),
                (12 * density).toInt(),
            )
            isClickable = true
            isFocusable = true
        }
        val fontTitle = TextView(activity).apply {
            text = labels.fontLabel
            textSize = 14f
            setTextColor(inkPrimary)
        }
        val fontValue = TextView(activity).apply {
            text = working.interfaceConfig?.fontFamily ?: "sf_rounded"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(accent)
        }
        fontRow.addView(fontTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        fontRow.addView(fontValue)
        fontRow.setOnClickListener {
            val cur = working.interfaceConfig?.fontFamily ?: "sf_rounded"
            val nextFont = fontFamilies[(fontFamilies.indexOf(cur) + 1) % fontFamilies.size]
            fontValue.text = nextFont
            commit(
                working.copy(
                    interfaceConfig = working.interfaceConfig!!.copy(
                        fontCustomizationEnabled = nextFont != "system",
                        fontFamily = nextFont,
                    ),
                ),
            )
        }
        uiCard.addView(fontRow)

        // Section 3: Privacy
        addSectionHeader(labels.sectionPrivacy)
        val privCard = makeCard()
        addToggleRow(privCard, false, labels.hideOnline, working.privacy?.hideOnline == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideOnline = v)))
        }
        addToggleRow(privCard, true, labels.freezeLastSeen, working.privacy?.lastSeenFreezeEnabled == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(lastSeenFreezeEnabled = v)))
        }
        addToggleRow(privCard, true, labels.hideBlueContacts, working.privacy?.hideBlueTickContacts == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideBlueTickContacts = v)))
        }
        addToggleRow(privCard, true, labels.hideBlueGroups, working.privacy?.hideBlueTickGroups == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideBlueTickGroups = v)))
        }
        addToggleRow(privCard, true, labels.hideBlueBroadcasts, working.privacy?.hideBlueTickBroadcasts == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideBlueTickBroadcasts = v)))
        }
        addToggleRow(privCard, true, labels.hideSecondContacts, working.privacy?.hideSecondTickContacts == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideSecondTickContacts = v)))
        }
        addToggleRow(privCard, true, labels.hideSecondGroups, working.privacy?.hideSecondTickGroups == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideSecondTickGroups = v)))
        }
        addToggleRow(privCard, true, labels.hideSecondBroadcasts, working.privacy?.hideSecondTickBroadcasts == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideSecondTickBroadcasts = v)))
        }
        addToggleRow(privCard, true, labels.blueAfterReply, working.privacy?.showBlueTickAfterReply == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(showBlueTickAfterReply = v)))
        }
        addToggleRow(privCard, true, labels.hideTyping, working.privacy?.hideTypingTrigger == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideTypingTrigger = v)))
        }
        addToggleRow(privCard, true, labels.antiDeleteMessages, working.privacy?.antiDeleteMessages == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(antiDeleteMessages = v)))
        }
        addToggleRow(privCard, true, labels.antiDeleteStatus, working.privacy?.antiDeleteStatus == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(antiDeleteStatus = v)))
        }
        addToggleRow(privCard, true, labels.hideViewStatus, working.privacy?.hideViewStatus == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(hideViewStatus = v)))
        }
        addToggleRow(privCard, true, labels.blockCalls, working.privacy?.whoCanCallMe == "nobody") { v ->
            commit(working.copy(privacy = working.privacy!!.copy(whoCanCallMe = if (v) "nobody" else "everyone")))
        }
        addToggleRow(privCard, true, labels.aeroplaneMode, working.privacy?.aeroplaneMode == true) { v ->
            commit(working.copy(privacy = working.privacy!!.copy(aeroplaneMode = v)))
        }

        // Bottom actions row inside scroll container
        val actionsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (14 * density).toInt(), 0, (4 * density).toInt())
        }
        val resetBtn = TextView(activity).apply {
            text = labels.resetOverrides
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor("#FF453A"))
            setPadding(
                (12 * density).toInt(),
                (10 * density).toInt(),
                (12 * density).toInt(),
                (10 * density).toInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(bgCard)
            }
            setOnClickListener {
                ctx.resetInAppOverrides(activity)
                Toast.makeText(activity, labels.resetDone, Toast.LENGTH_SHORT).show()
                InterfaceHooks.applyIosChrome(activity, ctx.config().normalized())
                IosHomePilot.onActivityResumed(activity, ctx.config().normalized(), ctx)
                dialog.dismiss()
            }
        }
        val openAppBtn = TextView(activity).apply {
            text = labels.openAppSync
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(
                (12 * density).toInt(),
                (10 * density).toInt(),
                (12 * density).toInt(),
                (10 * density).toInt(),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(accent)
            }
            setOnClickListener {
                openControllerApp(activity, ctx, working, labels.appNotFound, labels.syncTokenMissing)
                dialog.dismiss()
            }
        }
        actionsRow.addView(
            resetBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * density).toInt()
            },
        )
        actionsRow.addView(
            openAppBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f),
        )
        container.addView(actionsRow)

        val scroll = ScrollView(activity).apply {
            setBackgroundColor(bgCanvas)
            addView(container)
        }

        dialog = AlertDialog.Builder(activity)
            .setView(scroll)
            .setNegativeButton(labels.close) { d, _ -> d.dismiss() }
            .create()
        dialog.setOnDismissListener {
            synchronized(openDialogs) { openDialogs.remove(activity) }
        }
        dialog.show()
        synchronized(openDialogs) { openDialogs[activity] = dialog }
    }

    private fun createIosToggleView(
        activity: Activity,
        density: Float,
        checked: Boolean,
        accent: Int,
    ): FrameLayout {
        val track = FrameLayout(activity)
        val thumb = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
        }
        val size = (22 * density).toInt()
        val lp = FrameLayout.LayoutParams(size, size).apply {
            gravity = Gravity.CENTER_VERTICAL or if (checked) Gravity.END else Gravity.START
            marginStart = (2 * density).toInt()
            marginEnd = (2 * density).toInt()
        }
        track.addView(thumb, lp)
        track.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            setColor(if (checked) accent else Color.parseColor("#3A3A3C"))
        }
        return track
    }

    private fun updateIosToggleView(
        track: FrameLayout,
        density: Float,
        checked: Boolean,
        accent: Int,
    ) {
        (track.background as? GradientDrawable)?.setColor(
            if (checked) accent else Color.parseColor("#3A3A3C"),
        )
        val thumb = track.getChildAt(0) ?: return
        val lp = thumb.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = Gravity.CENTER_VERTICAL or if (checked) Gravity.END else Gravity.START
        lp.marginStart = (2 * density).toInt()
        lp.marginEnd = (2 * density).toInt()
        thumb.layoutParams = lp
    }

    private fun openControllerApp(
        activity: Activity,
        ctx: HookInstallContext,
        cfg: ConfigSchema,
        notFoundMsg: String,
        tokenMissingMsg: String,
    ) {
        val packages = listOf(
            "${ProviderContract.CONTROLLER_PACKAGE}.debug",
            ProviderContract.CONTROLLER_PACKAGE,
        )
        val syncToken = ctx.syncToken()
        val hasToken = syncToken.isNotBlank()
        val candidates = mutableListOf<Intent>()
        packages.forEach { pkg ->
            activity.packageManager.getLaunchIntentForPackage(pkg)?.let { candidates.add(it) }
            // Android 11–17 package visibility hides getLaunchIntentForPackage inside WhatsApp
            // without <queries>, so fall back to the exported explicit MainActivity component.
            candidates.add(
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = ComponentName(pkg, "${ProviderContract.CONTROLLER_PACKAGE}.MainActivity")
                },
            )
        }
        for (launch in candidates) {
            if (hasToken) {
                launch.putExtra(ProviderContract.EXTRA_INAPP_CONFIG_JSON, ConfigSchema.encode(cfg.normalized()))
                launch.putExtra(ProviderContract.EXTRA_INAPP_SYNC_TOKEN, syncToken)
            }
            launch.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            if (runCatching { activity.startActivity(launch) }.isSuccess) {
                if (!hasToken) {
                    Toast.makeText(activity, tokenMissingMsg, Toast.LENGTH_LONG).show()
                }
                return
            }
        }
        Toast.makeText(activity, notFoundMsg, Toast.LENGTH_SHORT).show()
    }
}
