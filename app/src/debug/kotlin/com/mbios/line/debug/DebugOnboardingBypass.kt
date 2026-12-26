package com.mbios.line.debug

/**
 * Debug/androidTest-only onboarding stub bypass.
 * Excluded from release builds via source-set isolation (src/release always returns false).
 */
object DebugOnboardingBypass {
    val isAvailable: Boolean = true

    fun canBypassOnboarding(userRequestedStub: Boolean): Boolean = userRequestedStub
}
