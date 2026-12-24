package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.TextView
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.schema.ConfigSchema
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference

/**
 * Clean-room iOS 18 UI styling hooks built on libxposed API 101/102 Hookers.
 * Targets verified stock WhatsApp 2.27.1.71 activities and fragments.
 */
object InterfaceHooks {
    private const val SHORTCUT_TAG = "wpios_quick_entry_pill"
    private const val BLUR_TOGGLE_TAG = "wpios_status_blur_pill"

    private val EDITED_TOKENS = setOf("edited", "diedit", "editado", "تم التعديل", "संपादित")

    private val typefaceGuard = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    fun install(classLoader: ClassLoader, ctx: HookInstallContext) {
        installActivityChromeHook(classLoader, ctx)
        installStatusBlurHook(classLoader, ctx)
        installChatPeekHook(classLoader, ctx)
        installTypographyHook(ctx)
        installEditedBadgeHook(ctx)
    }

    private fun installActivityChromeHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val candidateNames = listOf(
            SignatureScanner.WA_HOME_ACTIVITY,
            SignatureScanner.WA_CONVERSATION,
            SignatureScanner.WA_SETTINGS_TAB,
            SignatureScanner.WA_SETTINGS_NOTIF,
            SignatureScanner.WA_PRESENCE_PRIVACY,
        )
        var hookedCount = 0
        candidateNames.forEach { name ->
            val clazz = SignatureScanner.loadClassOrNull(classLoader, name) ?: return@forEach
            val onResume = SignatureScanner.findDeclaredMethodOrNull(clazz, "onResume")
                ?: runCatching { clazz.getMethod("onResume") }.getOrNull()
                ?: return@forEach
            val handle = ctx.hookExecutable(
                hookId = "interface.chrome.$name",
                executable = onResume,
                hooker = XposedInterface.Hooker { chain ->
                    val res = chain.proceed()
                    val activity = chain.thisObject as? Activity ?: return@Hooker res
                    val cfg = ctx.config().normalized()
                    if (cfg.masterEnabled == true) {
                        applyIosChrome(activity, cfg)
                        if (activity.javaClass.name == SignatureScanner.WA_HOME_ACTIVITY &&
                            cfg.interfaceConfig?.iosThemeEnabled != true
                        ) {
                            // While the iOS pilot tab bar is active the pill is
                            // removed entirely: it must never cover the FAB or
                            // the bottom navigation (unpressable-menu report).
                            ensureQuickSettingsPill(activity, cfg)
                        } else {
                            removeQuickSettingsPill(activity)
                        }
                    } else {
                        removeQuickSettingsPill(activity)
                    }
                    // iOS pilot handles its own gating (master + interface.ios_theme)
                    // and cleanup when disabled; no-op for other activities.
                    IosHomePilot.onActivityResumed(activity, cfg, ctx)
                    res
                },
            )
            if (handle != null) hookedCount++
            if (name == SignatureScanner.WA_HOME_ACTIVITY ||
                name == SignatureScanner.WA_CONVERSATION
            ) {
                val onDestroy = SignatureScanner.findDeclaredMethodOrNull(clazz, "onDestroy")
                    ?: runCatching { clazz.getMethod("onDestroy") }.getOrNull()
                if (onDestroy != null) {
                    ctx.hookExecutable(
                        hookId = "interface.ios_pilot.destroy.$name",
                        executable = onDestroy,
                        hooker = XposedInterface.Hooker { chain ->
                            (chain.thisObject as? Activity)?.let { IosHomePilot.cleanup(it) }
                            chain.proceed()
                        },
                    )
                }
            }
        }
        if (hookedCount > 0) {
            ctx.registry.record("interface.chrome", HookStatus.ACTIVE, "activities=$hookedCount")
            ctx.registry.record(
                "interface.ios_theme",
                HookStatus.ACTIVE,
                "pilot_tab_bar+viewdump",
            )
        } else {
            ctx.registry.record("interface.chrome", HookStatus.UNSUPPORTED, "activities_missing")
            ctx.registry.record("interface.ios_theme", HookStatus.UNSUPPORTED, "activities_missing")
        }
    }

    private fun installStatusBlurHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val statusClass = SignatureScanner.loadClassOrNull(
            classLoader,
            SignatureScanner.WA_STATUS_PLAYBACK_ACTIVITY,
        )
        if (statusClass == null) {
            ctx.registry.record("interface.status_blur", HookStatus.UNSUPPORTED, "status_activity_missing")
            return
        }
        val onCreate = SignatureScanner.findDeclaredMethodOrNull(statusClass, "onCreate", Bundle::class.java)
            ?: runCatching { statusClass.getMethod("onCreate", Bundle::class.java) }.getOrNull()
        val onResume = SignatureScanner.findDeclaredMethodOrNull(statusClass, "onResume")
            ?: runCatching { statusClass.getMethod("onResume") }.getOrNull()
        var hooked = 0
        if (onCreate != null) {
            if (ctx.hookExecutable(
                    hookId = "interface.status_blur.create",
                    executable = onCreate,
                    hooker = XposedInterface.Hooker { chain ->
                        val res = chain.proceed()
                        val activity = chain.thisObject as? Activity ?: return@Hooker res
                        val cfg = ctx.config().normalized()
                        if (cfg.masterEnabled == true) {
                            applyStatusBlurOverlay(activity, cfg, ctx)
                        }
                        res
                    },
                ) != null
            ) hooked++
        }
        if (onResume != null) {
            if (ctx.hookExecutable(
                    hookId = "interface.status_blur.resume",
                    executable = onResume,
                    hooker = XposedInterface.Hooker { chain ->
                        val res = chain.proceed()
                        val activity = chain.thisObject as? Activity ?: return@Hooker res
                        val cfg = ctx.config().normalized()
                        if (cfg.masterEnabled == true) {
                            applyStatusBlurOverlay(activity, cfg, ctx)
                        }
                        res
                    },
                ) != null
            ) hooked++
        }
        if (hooked > 0) {
            ctx.registry.record("interface.status_blur", HookStatus.ACTIVE, "hooks=$hooked")
        } else {
            ctx.registry.record("interface.status_blur", HookStatus.UNSUPPORTED, "lifecycle_missing")
        }
    }

    private fun installChatPeekHook(classLoader: ClassLoader, ctx: HookInstallContext) {
        val peekClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_CHAT_PEEK_FRAGMENT)
        if (peekClass == null) {
            ctx.registry.record("interface.conversation_preview", HookStatus.UNSUPPORTED, "chat_peek_missing")
            return
        }
        val onViewCreated = SignatureScanner.findDeclaredMethodOrNull(
            peekClass,
            "onViewCreated",
            View::class.java,
            Bundle::class.java,
        )
        if (onViewCreated == null) {
            ctx.registry.record("interface.conversation_preview", HookStatus.UNSUPPORTED, "onViewCreated_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "interface.conversation_preview",
            executable = onViewCreated,
            hooker = XposedInterface.Hooker { chain ->
                val res = chain.proceed()
                val cfg = ctx.config().normalized()
                if (cfg.masterEnabled == true && cfg.interfaceConfig?.conversationPreviewEnabled == true) {
                    val view = chain.getArg(0) as? View ?: return@Hooker res
                    val density = view.resources.displayMetrics.density
                    val dark = cfg.interfaceConfig.darkThemeEnabled == true
                    view.background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 22f * density
                        setColor(if (dark) Color.parseColor("#E61C1C1E") else Color.parseColor("#F2FFFFFF"))
                        setStroke((0.8f * density).toInt().coerceAtLeast(1), Color.argb(40, 142, 142, 147))
                    }
                    view.elevation = 16f * density
                    view.clipToOutline = true
                    ctx.registry.incrementIntercept("interface.conversation_preview")
                }
                res
            },
        )
        if (handle != null) {
            ctx.registry.record("interface.conversation_preview", HookStatus.ACTIVE, "chat_peek_hooked")
        }
    }

    private fun installTypographyHook(ctx: HookInstallContext) {
        val setTypeface = SignatureScanner.findDeclaredMethodOrNull(
            TextView::class.java,
            "setTypeface",
            Typeface::class.java,
            Int::class.javaPrimitiveType!!,
        )
        if (setTypeface == null) {
            ctx.registry.record("interface.font", HookStatus.UNSUPPORTED, "setTypeface_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "interface.font",
            executable = setTypeface,
            hooker = XposedInterface.Hooker { chain ->
                if (typefaceGuard.get() == true) {
                    return@Hooker chain.proceed()
                }
                val cfg = ctx.config().normalized()
                val iface = cfg.interfaceConfig
                if (cfg.masterEnabled != true || iface?.fontCustomizationEnabled != true) {
                    return@Hooker chain.proceed()
                }
                val family = when (iface.fontFamily) {
                    "sf_rounded" -> "sans-serif-medium"
                    "inter" -> "sans-serif-condensed"
                    "sf_pro" -> "sans-serif"
                    else -> return@Hooker chain.proceed()
                }
                val style = (chain.getArg(1) as? Int) ?: Typeface.NORMAL
                val resolved = runCatching { Typeface.create(family, style) }.getOrNull()
                    ?: return@Hooker chain.proceed()
                typefaceGuard.set(true)
                try {
                    chain.proceed(arrayOf(resolved, style))
                } finally {
                    typefaceGuard.set(false)
                }
            },
        )
        if (handle != null) {
            ctx.registry.record("interface.font", HookStatus.ACTIVE, "typeface_hook_ready")
        }
    }

    private fun installEditedBadgeHook(ctx: HookInstallContext) {
        val setText = SignatureScanner.findDeclaredMethodOrNull(
            TextView::class.java,
            "setText",
            CharSequence::class.java,
            TextView.BufferType::class.java,
        )
        if (setText == null) {
            ctx.registry.record("interface.edited_style", HookStatus.UNSUPPORTED, "setText_missing")
            return
        }
        val handle = ctx.hookExecutable(
            hookId = "interface.edited_style",
            executable = setText,
            hooker = XposedInterface.Hooker { chain ->
                val raw = chain.getArg(0) as? CharSequence ?: return@Hooker chain.proceed()
                // Fast-path length gate to avoid allocation overhead during chat scrolling.
                if (raw.length > 16 || raw.length < 4) return@Hooker chain.proceed()
                val cfg = ctx.config().normalized()
                val iface = cfg.interfaceConfig
                if (cfg.masterEnabled != true || iface?.editedMessageStylingEnabled != true) {
                    return@Hooker chain.proceed()
                }
                val text = raw.toString().trim()
                if (text.lowercase() !in EDITED_TOKENS) return@Hooker chain.proceed()
                val styled = SpannableStringBuilder(text)
                when (iface.editedMessageStyleVariant) {
                    "pill" -> {
                        styled.setSpan(
                            BackgroundColorSpan(Color.argb(56, 0, 122, 255)),
                            0,
                            styled.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                        styled.setSpan(
                            ForegroundColorSpan(Color.parseColor("#0A84FF")),
                            0,
                            styled.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                    "italic_badge" -> {
                        styled.setSpan(
                            StyleSpan(Typeface.BOLD_ITALIC),
                            0,
                            styled.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                    else -> {
                        styled.setSpan(
                            StyleSpan(Typeface.BOLD),
                            0,
                            styled.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                }
                ctx.registry.incrementIntercept("interface.edited_style")
                val bufferType = chain.getArg(1) ?: TextView.BufferType.NORMAL
                chain.proceed(arrayOf<Any>(styled, bufferType))
            },
        )
        if (handle != null) {
            ctx.registry.record("interface.edited_style", HookStatus.ACTIVE, "badge_span_ready")
        }
    }

    private fun applyIosChrome(activity: Activity, cfg: ConfigSchema) {
        val iface = cfg.interfaceConfig ?: return
        if (iface.iosThemeEnabled != true) return
        val window = activity.window ?: return
        val dark = iface.darkThemeEnabled == true || iface.activeThemeName == "ios_oled_black"
        val bg = when {
            iface.activeThemeName == "ios_oled_black" -> Color.parseColor("#000000")
            iface.activeThemeName == "ios_emerald" && dark -> Color.parseColor("#071410")
            iface.activeThemeName == "ios_emerald" -> Color.parseColor("#EDF7F2")
            iface.activeThemeName == "ios_minimal_gray" && dark -> Color.parseColor("#111216")
            iface.activeThemeName == "ios_minimal_gray" -> Color.parseColor("#EFEFF4")
            dark -> Color.parseColor("#000000")
            else -> Color.parseColor("#F2F2F7")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
    }

    /**
     * Overlays go into window.decorView, a real FrameLayout, never into
     * android.R.id.content: WhatsApp's content root is not guaranteed to be a
     * FrameLayout, and converted LayoutParams lose gravity, dropping the
     * overlay into WhatsApp's layout flow where it can cover/push the bottom
     * navigation and swallow its touches (unpressable Home menu report).
     */
    private fun overlayRoot(activity: Activity): FrameLayout? =
        activity.window?.decorView as? FrameLayout

    @SuppressLint("SetTextI18n")
    private fun applyStatusBlurOverlay(activity: Activity, cfg: ConfigSchema, ctx: HookInstallContext) {
        val iface = cfg.interfaceConfig ?: return
        val decor = activity.window?.decorView ?: return
        val root = overlayRoot(activity) ?: return
        val intensity = (iface.statusViewBlurIntensity ?: 40).coerceIn(0, 100)
        val initialBlurOn = iface.statusViewBlurEnabled == true && intensity > 0

        fun applyBlur(enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                decor.setRenderEffect(
                    if (enabled) {
                        val radius = (intensity / 4f).coerceAtLeast(2f)
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    } else {
                        null
                    },
                )
            } else {
                decor.alpha = if (enabled) 1f - (intensity / 360f) else 1f
            }
        }

        applyBlur(initialBlurOn)
        if (initialBlurOn) {
            ctx.registry.incrementIntercept("interface.status_blur")
        }

        if (root.findViewWithTag<View>(BLUR_TOGGLE_TAG) != null) return
        val density = activity.resources.displayMetrics.density
        var blurState = initialBlurOn
        val pill = TextView(activity).apply {
            tag = BLUR_TOGGLE_TAG
            text = if (blurState) "Blur ON" else "Blur OFF"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (7 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(if (blurState) Color.parseColor("#CC0A84FF") else Color.parseColor("#99000000"))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(90, 255, 255, 255))
            }
            elevation = 10f * density
            setOnClickListener {
                blurState = !blurState
                applyBlur(blurState)
                text = if (blurState) "Blur ON" else "Blur OFF"
                (background as? GradientDrawable)?.setColor(
                    if (blurState) Color.parseColor("#CC0A84FF") else Color.parseColor("#99000000"),
                )
            }
        }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = (52 * density).toInt()
            marginEnd = (16 * density).toInt()
        }
        root.addView(pill, lp)
        pill.bringToFront()
    }

    @SuppressLint("SetTextI18n")
    private fun ensureQuickSettingsPill(activity: Activity, cfg: ConfigSchema) {
        val root = overlayRoot(activity) ?: return
        if (root.findViewWithTag<View>(SHORTCUT_TAG) != null) return
        val ref = WeakReference(activity)
        val density = activity.resources.displayMetrics.density
        val accentHex = if (cfg.interfaceConfig?.activeThemeName == "ios_emerald") "#248A3D" else "#007AFF"
        val button = TextView(activity).apply {
            tag = SHORTCUT_TAG
            text = "WPIOS"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(accentHex))
                setStroke((1 * density).toInt().coerceAtLeast(1), Color.argb(110, 255, 255, 255))
            }
            elevation = 8f * density
            contentDescription = "Open WPIOS"
            setOnClickListener {
                val act = ref.get() ?: return@setOnClickListener
                val launch = act.packageManager.getLaunchIntentForPackage(ProviderContract.CONTROLLER_PACKAGE)
                    ?: act.packageManager.getLaunchIntentForPackage("${ProviderContract.CONTROLLER_PACKAGE}.debug")
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { act.startActivity(launch) }
                }
            }
        }
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.END or Gravity.BOTTOM
            marginEnd = (16 * density).toInt()
            // 148dp clears the bottom navigation (~56dp) and the FAB above it
            // (~72-128dp); the old 98dp sat on top of the FAB/menu area.
            bottomMargin = (148 * density).toInt()
        }
        root.addView(button, lp)
        button.bringToFront()
    }

    private fun removeQuickSettingsPill(activity: Activity) {
        // Search the parent overlays are added to (decorView), plus the legacy
        // content root so a pill left by an older generation is also removed.
        overlayRoot(activity)?.let { root ->
            root.findViewWithTag<View>(SHORTCUT_TAG)?.let { root.removeView(it) }
        }
        activity.findViewById<ViewGroup>(android.R.id.content)?.let { root ->
            root.findViewWithTag<View>(SHORTCUT_TAG)?.let { root.removeView(it) }
        }
    }
}
