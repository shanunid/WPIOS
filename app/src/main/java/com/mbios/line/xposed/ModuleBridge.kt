package com.mbios.line.xposed

/**
 * Runtime activation bridge fed primarily by libxposed XposedService (API 101/102).
 * Never throws when loaded outside Vector/LSPosed.
 */
object ModuleBridge {
    @Volatile
    private var serviceActive: Boolean = false

    @Volatile
    private var serviceApiVersion: Int = 0

    @Volatile
    private var serviceFrameworkName: String = ""

    @JvmStatic
    fun isXposedActive(): Boolean = serviceActive

    @JvmStatic
    fun xposedBridgeVersion(): Int = serviceApiVersion

    @JvmStatic
    fun frameworkName(): String = serviceFrameworkName

    fun updateFromService(active: Boolean, apiVersion: Int, frameworkName: String) {
        serviceActive = active
        serviceApiVersion = apiVersion
        serviceFrameworkName = frameworkName
    }

    @JvmStatic
    fun frameworkLabel(): String = when {
        serviceActive && serviceFrameworkName.isNotBlank() ->
            "$serviceFrameworkName API $serviceApiVersion"
        serviceActive ->
            "libxposed API $serviceApiVersion"
        else -> "inactive"
    }
}
