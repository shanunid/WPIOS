package com.mbios.line.debug

/**
 * Release no-op implementation guaranteeing zero onboarding bypass capability in release builds.
 */
object DebugOnboardingBypass {
    val isAvailable: Boolean = false

    fun canBypassOnboarding(userRequestedStub: Boolean): Boolean = false
}
