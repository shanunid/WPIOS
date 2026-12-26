package com.mbios.line.hook

import com.mbios.line.contract.FeatureId

enum class AnchorVerificationStatus {
    /** Manifest/class verified directly in docs/rea-evidence.md. */
    VERIFIED_CLASS,

    /** Inner obfuscated method/field pending jadx/apktool/rea static analysis. */
    MISSING_UNVERIFIED,
}

data class MethodPredicate(
    val returnTypeName: String? = null,
    val parameterTypeNames: List<String>? = null,
    val isStatic: Boolean? = null,
    val label: String = "structural_predicate",
    val methodName: String? = null,
) {
    fun matches(descriptor: ExecutableDescriptor): Boolean {
        if (methodName != null && descriptor.methodName != methodName) return false
        if (returnTypeName != null && descriptor.returnTypeName != returnTypeName) return false
        if (parameterTypeNames != null && descriptor.parameterTypeNames != parameterTypeNames) return false
        if (isStatic != null && descriptor.isStatic != isStatic) return false
        return true
    }
}

data class AnchorSpec(
    val anchorId: String,
    val featureId: FeatureId,
    val evidenceRef: String,
    val status: AnchorVerificationStatus,
    val candidateClassNames: List<String>,
    val methodPredicate: MethodPredicate? = null,
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
) {
    companion object {
        const val DEFAULT_MAX_ATTEMPTS: Int = 4
    }
}

sealed interface AnchorResolutionResult {
    data class Resolved(
        val anchorId: String,
        val className: String,
        val executable: ExecutableDescriptor? = null,
        val attemptsUsed: Int,
    ) : AnchorResolutionResult

    data class Unverified(
        val anchorId: String,
        val evidenceRef: String,
    ) : AnchorResolutionResult

    data class Missing(
        val anchorId: String,
        val attemptsUsed: Int,
        val reason: String,
    ) : AnchorResolutionResult
}

/**
 * Structural anchor resolver with bounded lifecycle-scoped retries.
 *
 * Prevents repeated "nav not found (0/4)" spam by caching resolved/exhausted states
 * and refusing to fabricate or guess obfuscated WhatsApp class/method names.
 */
class AnchorResolver(
    specs: List<AnchorSpec> = AnchorCatalog.verifiedAndTrackedAnchors(),
) {
    private val specMap: Map<String, AnchorSpec> = specs.associateBy(AnchorSpec::anchorId)
    private val attempts = mutableMapOf<String, Int>()
    private val resolvedCache = mutableMapOf<String, AnchorResolutionResult>()

    @Synchronized
    fun specFor(anchorId: String): AnchorSpec? = specMap[anchorId]

    @Synchronized
    fun allSpecs(): List<AnchorSpec> = specMap.values.sortedBy(AnchorSpec::anchorId)

    @Synchronized
    fun reset() {
        attempts.clear()
        resolvedCache.clear()
    }

    @Synchronized
    fun resolve(anchorId: String, classLookup: ClassLookup): AnchorResolutionResult {
        resolvedCache[anchorId]?.let { return it }

        val spec = specMap[anchorId]
            ?: return AnchorResolutionResult.Missing(
                anchorId = anchorId,
                attemptsUsed = 0,
                reason = "Unknown anchorId",
            ).also { resolvedCache[anchorId] = it }

        if (spec.status == AnchorVerificationStatus.MISSING_UNVERIFIED) {
            return AnchorResolutionResult.Unverified(
                anchorId = anchorId,
                evidenceRef = spec.evidenceRef,
            ).also { resolvedCache[anchorId] = it }
        }

        val attemptNumber = (attempts[anchorId] ?: 0) + 1
        attempts[anchorId] = attemptNumber

        for (candidate in spec.candidateClassNames) {
            val foundClass = classLookup.findClass(candidate) ?: continue
            val predicate = spec.methodPredicate
            if (predicate == null) {
                return AnchorResolutionResult.Resolved(
                    anchorId = anchorId,
                    className = foundClass.name,
                    executable = null,
                    attemptsUsed = attemptNumber,
                ).also { resolvedCache[anchorId] = it }
            }
            val match = classLookup.declaredExecutables(candidate).firstOrNull { predicate.matches(it) }
            if (match != null) {
                return AnchorResolutionResult.Resolved(
                    anchorId = anchorId,
                    className = foundClass.name,
                    executable = match,
                    attemptsUsed = attemptNumber,
                ).also { resolvedCache[anchorId] = it }
            }
        }

        val missing = AnchorResolutionResult.Missing(
            anchorId = anchorId,
            attemptsUsed = attemptNumber,
            reason = "Candidate anchor not found ($attemptNumber/${spec.maxAttempts})",
        )
        if (attemptNumber >= spec.maxAttempts) {
            resolvedCache[anchorId] = missing
        }
        return missing
    }
}

/**
 * Anchor registry derived strictly from verified entries in docs/rea-evidence.md (WA 2.27.1.71).
 *
 * No obfuscated method/field names are fabricated here. Entries awaiting jadx/apktool/rea
 * static analysis remain explicitly marked MISSING_UNVERIFIED.
 */
object AnchorCatalog {
    fun verifiedAndTrackedAnchors(): List<AnchorSpec> = listOf(
        AnchorSpec(
            anchorId = "ui.home_activity",
            featureId = FeatureId.IOS_UI_STYLE,
            evidenceRef = "docs/rea-evidence.md#1-home-activity",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.home.ui.HomeActivity"),
        ),
        AnchorSpec(
            anchorId = "ui.conversation_activity",
            featureId = FeatureId.IOS_UI_STYLE,
            evidenceRef = "docs/rea-evidence.md#1-conversation",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.Conversation"),
        ),
        AnchorSpec(
            anchorId = "ui.status_playback_activity",
            featureId = FeatureId.STATUS_BLUR,
            evidenceRef = "docs/rea-evidence.md#2-status-blur",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.status.playback.StatusPlaybackActivity"),
        ),
        AnchorSpec(
            anchorId = "ui.status_blur_surface",
            featureId = FeatureId.STATUS_BLUR,
            evidenceRef = "docs/rea-evidence.md#2-status-blur",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "ui.home_nav_controls",
            featureId = FeatureId.HOME_CHAT_LAYOUT,
            evidenceRef = "docs/rea-evidence.md#32-home-chatroom-layout",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf(
                "com.whatsapp.ui.wds.components.bottombar.WDSBottomBar",
                "com.whatsapp.home.ui.HomeLegacyBottomNavigationView",
            ),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = listOf("int"),
                isStatic = false,
                label = "bottom_bar_set_selected_item_id",
                methodName = "setSelectedItemId",
            ),
        ),
        AnchorSpec(
            anchorId = "ui.conversation_preview_row",
            featureId = FeatureId.CONVERSATION_PREVIEW,
            evidenceRef = "docs/rea-evidence.md#3-conversation-preview",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.conversationslist.chatpeek.ChatPeekFragment"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = listOf("android.view.View", "android.os.Bundle"),
                isStatic = false,
                label = "chat_peek_on_view_created",
                methodName = "onViewCreated",
            ),
        ),
        AnchorSpec(
            anchorId = "ui.edited_row_badge",
            featureId = FeatureId.EDITED_MESSAGE_STYLING,
            evidenceRef = "docs/rea-evidence.md#4-edited-message-styling",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "ui.theme_token_surface",
            featureId = FeatureId.APPEARANCE_MODE,
            evidenceRef = "docs/rea-evidence.md#30-dark-light-system-themes",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "ui.chat_style_typography",
            featureId = FeatureId.CUSTOM_STYLE_AND_ICONS,
            evidenceRef = "docs/rea-evidence.md#31-fonts-colors-bubbles-header-app-icons",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "privacy.presence_send",
            featureId = FeatureId.HIDE_ONLINE,
            evidenceRef = "docs/rea-evidence.md#5-hide-online",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.13u"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = listOf("X.13u", "boolean"),
                isStatic = true,
                label = "presence_set_available",
                methodName = "A00",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.last_seen_send",
            featureId = FeatureId.FREEZE_LAST_SEEN,
            evidenceRef = "docs/rea-evidence.md#6-freeze-last-seen",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        // R8-merged 25-branch instance-of dispatcher (4,912 insns). Any future concrete hook
        // MUST filter `this` to SendReadReceiptJob / SendPlayedReceiptJobV2 only.
        AnchorSpec(
            anchorId = "privacy.read_receipt_send",
            featureId = FeatureId.HIDE_BLUE_TICK,
            evidenceRef = "docs/rea-evidence.md#7-hide-blue-tick",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("org.whispersystems.jobqueue.Job"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = emptyList(),
                isStatic = false,
                label = "job_merged_on_run",
                methodName = "A0Z",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.delivery_ack_dispatch",
            featureId = FeatureId.HIDE_SECOND_TICK,
            evidenceRef = "docs/rea-evidence.md#8-hide-second-tick",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.12s"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = listOf("X.1KM", "X.F69", "X.EDK", "int"),
                isStatic = false,
                label = "send_delivery_receipt_if_not_retry",
                methodName = "A0e",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.outgoing_send_reply_tracker",
            featureId = FeatureId.BLUE_TICK_AFTER_REPLY,
            evidenceRef = "docs/rea-evidence.md#9-blue-tick-after-reply",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.jobqueue.job.SendE2EMessageJob"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = emptyList(),
                isStatic = false,
                label = "send_e2e_job_on_run",
                methodName = "A0Z",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.typing_recording_send",
            featureId = FeatureId.HIDE_TYPING_RECORDING,
            evidenceRef = "docs/rea-evidence.md#10-hide-typing-recording",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.Cj9"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = listOf("X.0CU", "com.whatsapp.infra.core.jid.UserJid", "X.Cj9", "int"),
                isStatic = true,
                label = "send_composing_chatstate",
                methodName = "A01",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.message_revoke_handler",
            featureId = FeatureId.ANTI_REVOKE_MESSAGES,
            evidenceRef = "docs/rea-evidence.md#11-anti-revoke-messages",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.1CK"),
            methodPredicate = MethodPredicate(
                returnTypeName = "X.LEw",
                parameterTypeNames = listOf("X.1CK", "X.18K", "int", "boolean", "boolean"),
                isStatic = true,
                label = "msgstore_revoke_process",
                methodName = "A02",
            ),
        ),
        // R8-merged 25-branch instance-of dispatcher (4,912 insns). Any future concrete hook
        // MUST filter `this` to status SendReadReceiptJob / SendNewsletterStatusViewReceiptJob / SendViewReceiptJob only.
        AnchorSpec(
            anchorId = "privacy.status_view_receipt",
            featureId = FeatureId.HIDE_VIEW_STATUS,
            evidenceRef = "docs/rea-evidence.md#12-hide-view-status",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("org.whispersystems.jobqueue.Job"),
            methodPredicate = MethodPredicate(
                returnTypeName = "void",
                parameterTypeNames = emptyList(),
                isStatic = false,
                label = "job_merged_on_run_status_view",
                methodName = "A0Z",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.status_delete_handler",
            featureId = FeatureId.ANTI_DELETE_STATUS,
            evidenceRef = "docs/rea-evidence.md#13-anti-delete-status",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "privacy.status_media_cache",
            featureId = FeatureId.STATUS_SAVER,
            evidenceRef = "docs/rea-evidence.md#14-status-saver",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "privacy.forward_tag_builder",
            featureId = FeatureId.DISABLE_FORWARD_TAG,
            evidenceRef = "docs/rea-evidence.md#15-disable-forward-tag",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "privacy.voip_activity",
            featureId = FeatureId.WHO_CAN_CALL_ME,
            evidenceRef = "docs/rea-evidence.md#16-who-can-call-me",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.calling.ui.VoipActivityV2"),
        ),
        AnchorSpec(
            anchorId = "privacy.voip_offer_interceptor",
            featureId = FeatureId.WHO_CAN_CALL_ME,
            evidenceRef = "docs/rea-evidence.md#16-who-can-call-me",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.15L"),
            methodPredicate = MethodPredicate(
                returnTypeName = "boolean",
                parameterTypeNames = listOf("android.os.Message", "int"),
                isStatic = false,
                label = "call_offer_preprocess",
                methodName = "BMb",
            ),
        ),
        AnchorSpec(
            anchorId = "privacy.aeroplane_transport",
            featureId = FeatureId.AEROPLANE_MODE,
            evidenceRef = "docs/rea-evidence.md#17-aeroplane-mode",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "privacy.media_write_path",
            featureId = FeatureId.HIDE_MEDIA_GALLERY,
            evidenceRef = "docs/rea-evidence.md#20-hide-media-from-gallery",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "vault.locked_conversations_activity",
            featureId = FeatureId.HIDE_CHAT,
            evidenceRef = "docs/rea-evidence.md#18-hide-chat",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.conversation.conversationslist.LockedConversationsActivity"),
        ),
        AnchorSpec(
            anchorId = "vault.app_auth_settings_activity",
            featureId = FeatureId.APP_LOCK,
            evidenceRef = "docs/rea-evidence.md#19-app-lock",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.authentication.AppAuthSettingsActivity"),
        ),
        AnchorSpec(
            anchorId = "vault.hide_chat_list_filter",
            featureId = FeatureId.HIDE_CHAT,
            evidenceRef = "docs/rea-evidence.md#18-hide-chat",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "vault.app_lock_gate",
            featureId = FeatureId.APP_LOCK,
            evidenceRef = "docs/rea-evidence.md#19-app-lock",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("X.0YA"),
            methodPredicate = MethodPredicate(
                returnTypeName = "boolean",
                parameterTypeNames = emptyList(),
                isStatic = false,
                label = "app_auth_should_show_prompt",
                methodName = "A06",
            ),
        ),
        AnchorSpec(
            anchorId = "notif.notification_builder",
            featureId = FeatureId.CUSTOM_CONTACT_NOTIFICATIONS,
            evidenceRef = "docs/rea-evidence.md#33-custom-per-contact-notifications",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "media.delete_after_send_dispatch",
            featureId = FeatureId.DELETE_AFTER_SEND,
            evidenceRef = "docs/rea-evidence.md#23-delete-after-send",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "automation.native_scheduled_messages_activity",
            featureId = FeatureId.MESSAGE_SCHEDULER,
            evidenceRef = "docs/rea-evidence.md#24-message-scheduler",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.conversation.scheduledmessages.ScheduledMessagesActivity"),
        ),
        AnchorSpec(
            anchorId = "media.upload_limit_check",
            featureId = FeatureId.ADVANCED_MEDIA_SEND,
            evidenceRef = "docs/rea-evidence.md#36-advanced-media-send",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
        AnchorSpec(
            anchorId = "media.status_duration_limit",
            featureId = FeatureId.STATUS_ENHANCEMENT,
            evidenceRef = "docs/rea-evidence.md#37-status-enhancement",
            status = AnchorVerificationStatus.MISSING_UNVERIFIED,
            candidateClassNames = emptyList(),
        ),
    )
}
