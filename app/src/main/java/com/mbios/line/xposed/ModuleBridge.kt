package com.mbios.line.xposed

/**
 * Self-hooked by WpiosXposedEntry when WPIOS is enabled inside LSPosed or Vector.
 * Never throws when loaded outside an Xposed framework.
 */
object ModuleBridge {
    @JvmStatic
    fun isXposedActive(): Boolean = false

    @JvmStatic
    fun xposedBridgeVersion(): Int = 0

    @JvmStatic
    fun frameworkLabel(): String = if (isXposedActive()) {
        "Xposed API ${xposedBridgeVersion()}"
    } else {
        "inactive"
    }
}
