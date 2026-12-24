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
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.TextView
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.schema.ConfigSchema
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference

/**
 * Clean-room iOS UI styling hooks targeting observed stock WhatsApp activities and views.
 */
object InterfaceHooks {
    private const val SHORTCUT_TAG = "wpios_quick_entry_fab"

    fun install(
        classLoader: ClassLoader,
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        installActivityChromeHook(classLoader, registry, configSupplier)
        installTypographyHook(registry, configSupplier)
        installEditedBadgeHook(registry, configSupplier)
        installStatusBlurHook(registry, configSupplier)
    }

    private fun installActivityChromeHook(
        classLoader: ClassLoader,
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        val homeClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_HOME_ACTIVITY)
        val targets = listOfNotNull(
            homeClass,
            SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_CONVERSATION),
            SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_SETTINGS_TAB),
        )
        if (targets.isEmpty()) {
            registry.record("interface.chrome", HookStatus.UNSUPPORTED, "observed_activities_missing")
            return
        }

        targets.forEach { clazz ->
            runCatching {
                XposedHelpers.findAndHookMethod(
                    clazz,
                    "onResume",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val activity = param.thisObject as? Activity ?: return
                            val cfg = configSupplier().normalized()
                            if (cfg.masterEnabled != true) return
                            applyIosChrome(activity, cfg)
                            if (activity.javaClass.name == SignatureScanner.WA_HOME_ACTIVITY) {
                                ensureQuickSettingsButton(activity)
                            }
                        }
                    },
                )
            }
        }
        registry.record("interface.chrome", HookStatus.ACTIVE, "activities=${targets.size}")
    }

    private fun installTypographyHook(
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                TextView::class.java,
                "setTypeface",
                Typeface::class.java,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val cfg = configSupplier().normalized()
                        val iface = cfg.interfaceConfig ?: return
                        if (cfg.masterEnabled != true || iface.fontCustomizationEnabled != true) return
                        val style = param.args[1] as? Int ?: Typeface.NORMAL
                        val family = when (iface.fontFamily) {
                            "sf_rounded", "inter" -> "sans-serif-medium"
                            "sf_pro" -> "sans-serif"
                            else -> return
                        }
                        param.args[0] = Typeface.create(family, style)
                    }
                },
            )
            registry.record("interface.font", HookStatus.ACTIVE, "typeface_hook_ready")
        }.onFailure {
            registry.record("interface.font", HookStatus.ERROR, it.javaClass.simpleName)
        }
    }

    private fun installEditedBadgeHook(
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                TextView::class.java,
                "setText",
                CharSequence::class.java,
                TextView.BufferType::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val cfg = configSupplier().normalized()
                        val iface = cfg.interfaceConfig ?: return
                        if (cfg.masterEnabled != true || iface.editedMessageStylingEnabled != true) return
                        val raw = param.args[0] ?: return
                        val text = raw.toString()
                        if (!text.equals("Edited", ignoreCase = true) &&
                            !text.equals("Diedit", ignoreCase = true)
                        ) {
                            return
                        }
                        val styled = SpannableStringBuilder(text)
                        when (iface.editedMessageStyleVariant) {
                            "pill" -> {
                                styled.setSpan(
                                    BackgroundColorSpan(Color.argb(48, 0, 122, 255)),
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
                        param.args[0] = styled
                    }
                },
            )
            registry.record("interface.edited_style", HookStatus.ACTIVE, "badge_span_ready")
        }.onFailure {
            registry.record("interface.edited_style", HookStatus.ERROR, it.javaClass.simpleName)
        }
    }

    private fun installStatusBlurHook(
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onCreate",
                Bundle::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        val name = activity.javaClass.name.lowercase()
                        if (!name.contains("status")) return
                        val cfg = configSupplier().normalized()
                        val iface = cfg.interfaceConfig ?: return
                        if (cfg.masterEnabled != true || iface.statusViewBlurEnabled != true) return
                        val intensity = (iface.statusViewBlurIntensity ?: 40).coerceIn(0, 100)
                        if (intensity == 0) return
                        val decor = activity.window?.decorView ?: return
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val radius = (intensity / 4f).coerceAtLeast(1f)
                            val effect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                            decor.setRenderEffect(effect)
                        } else {
                            decor.alpha = 1f - (intensity / 400f)
                        }
                    }
                },
            )
            registry.record("interface.status_blur", HookStatus.ACTIVE, "render_effect_ready")
        }.onFailure {
            registry.record("interface.status_blur", HookStatus.ERROR, it.javaClass.simpleName)
        }
    }

    private fun applyIosChrome(activity: Activity, cfg: ConfigSchema) {
        val iface = cfg.interfaceConfig ?: return
        val window = activity.window ?: return
        val dark = iface.darkThemeEnabled == true
        val iosTheme = iface.iosThemeEnabled == true
        if (!iosTheme) return

        val bg = if (dark) Color.parseColor("#000000") else Color.parseColor("#F2F2F7")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
        } else {
            @Suppress("DEPRECATION")
            val flags = if (dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
    }

    // "iOS" is a non-translatable brand badge injected inside WhatsApp's process (no host R.string).
    @SuppressLint("SetTextI18n")
    private fun ensureQuickSettingsButton(activity: Activity) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (root.findViewWithTag<View>(SHORTCUT_TAG) != null) return
        val ref = WeakReference(activity)
        val density = activity.resources.displayMetrics.density
        val button = TextView(activity).apply {
            tag = SHORTCUT_TAG
            text = "iOS"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#007AFF"))
            }
            elevation = 8f * density
            contentDescription = "Open WPIOS settings"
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
        val sizePx = (40 * density).toInt()
        val lp = FrameLayout.LayoutParams(sizePx, sizePx).apply {
            gravity = Gravity.END or Gravity.BOTTOM
            marginEnd = (16 * density).toInt()
            bottomMargin = (92 * density).toInt()
        }
        root.addView(button, lp)
    }
}
