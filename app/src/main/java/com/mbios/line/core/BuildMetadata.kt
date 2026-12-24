package com.mbios.line.core

import com.mbios.line.BuildConfig

object BuildMetadata {
    const val CREATOR_HANDLE = "@shanun_id"
    const val CREATOR_TELEGRAM_URL = "https://t.me/shanun_id"
    const val SUPPORT_GROUP_URL = "https://t.me/+c2eYGJh8FIM2NmVl"
    const val LICENSE_SUMMARY = "WPIOS offline patch controller — owner-rooted devices with LSPosed."

    val versionName: String get() = BuildConfig.VERSION_NAME
    val versionCode: Int get() = BuildConfig.VERSION_CODE
    val buildHash: String get() = BuildConfig.BUILD_HASH
    val buildType: String get() = BuildConfig.BUILD_TYPE
    val isDebug: Boolean get() = BuildConfig.DEBUG
}
