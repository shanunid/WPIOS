package com.mbios.line.data.schema

import com.mbios.line.core.ErrorCodes
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class ConfigMigrationException(
    val fromVersion: Int,
    message: String,
) : IllegalArgumentException(message)

/**
 * Pure schema migration pipeline: 1 -> 2 -> 3.
 */
object ConfigMigration {

    fun migrate(old: JsonObject, fromVersion: Int): JsonObject {
        if (fromVersion < 1 || fromVersion > ConfigSchema.CURRENT_SCHEMA_VERSION) {
            AppLog.e(
                tag = LogTag.CONFIG,
                message = "unsupported schema migration from=$fromVersion to=${ConfigSchema.CURRENT_SCHEMA_VERSION}",
                code = ErrorCodes.CONFIG_MIGRATE_ERROR,
            )
            throw ConfigMigrationException(
                fromVersion = fromVersion,
                message = "Unsupported schema version: $fromVersion",
            )
        }

        var current = old
        var version = fromVersion
        while (version < ConfigSchema.CURRENT_SCHEMA_VERSION) {
            current = when (version) {
                1 -> migrateV1ToV2(current)
                2 -> migrateV2ToV3(current)
                else -> {
                    AppLog.e(
                        tag = LogTag.CONFIG,
                        message = "missing migration step from=$version",
                        code = ErrorCodes.CONFIG_MIGRATE_ERROR,
                    )
                    throw ConfigMigrationException(version, "Missing migration step from $version")
                }
            }
            version += 1
        }
        return current
    }

    fun migrateV1ToV2(input: JsonObject): JsonObject {
        val newInterface = mergeWithDefaults(
            source = input["interface"].asObjectOrEmpty(),
            defaults = mapOf(
                "editedMessageStylingEnabled" to JsonPrimitive(false),
                "editedMessageStyleVariant" to JsonPrimitive("subtle"),
                "perContactNotificationEnabled" to JsonPrimitive(false),
                "perContactNotifications" to JsonArray(emptyList()),
            ),
        )

        val newPrivacy = mergeWithDefaults(
            source = input["privacy"].asObjectOrEmpty(),
            defaults = mapOf(
                "hideMediaFilter" to buildJsonObject {
                    put("images", true)
                    put("videos", true)
                    put("gifs", true)
                    put("audio", false)
                    put("documents", false)
                },
            ),
        )

        val newMessaging = mergeWithDefaults(
            source = input["messaging"].asObjectOrEmpty(),
            defaults = mapOf(
                "autoReplyContacts" to defaultAutoReplyJson(),
                "autoReplyGroups" to defaultAutoReplyJson(),
                "autoReplyUnknown" to defaultAutoReplyJson(),
            ),
        )

        return replaceEntries(
            source = input,
            overrides = mapOf(
                "schemaVersion" to JsonPrimitive(2),
                "interface" to newInterface,
                "privacy" to newPrivacy,
                "messaging" to newMessaging,
            ),
        )
    }

    fun migrateV2ToV3(input: JsonObject): JsonObject {
        val oldPrivacy = input["privacy"].asObjectOrEmpty()
        val legacyBlueTick = (oldPrivacy["hideBlueTick"] as? JsonPrimitive)?.booleanOrNull
        val privacyWithoutLegacy = LinkedHashMap<String, JsonElement>().apply {
            oldPrivacy.forEach { (key, value) ->
                if (key != "hideBlueTick") put(key, value)
            }
            if (legacyBlueTick != null) {
                putIfAbsent("hideBlueTickContacts", JsonPrimitive(legacyBlueTick))
                putIfAbsent("hideBlueTickGroups", JsonPrimitive(legacyBlueTick))
                putIfAbsent("hideBlueTickBroadcasts", JsonPrimitive(legacyBlueTick))
            }
            putIfAbsent("perContactOnlineOverrideEnabled", JsonPrimitive(false))
            putIfAbsent("perContactOnlineOverrides", JsonArray(emptyList()))
        }

        val newInterface = mergeWithDefaults(
            source = input["interface"].asObjectOrEmpty(),
            defaults = mapOf(
                "profilePictureSource" to JsonPrimitive("default"),
                "statusViewBlurIntensity" to JsonPrimitive(40),
            ),
        )

        val newAccount = mergeWithDefaults(
            source = input["account"].asObjectOrEmpty(),
            defaults = mapOf(
                "dualWhatsappEnabled" to JsonPrimitive(false),
                "secondaryAccountPaired" to JsonPrimitive(false),
                "antiBanEnabled" to JsonPrimitive(true),
                "whoBlockedMeEnabled" to JsonPrimitive(false),
                "unlimitedChatsEnabled" to JsonPrimitive(false),
            ),
        )

        val newPlumbing = mergeWithDefaults(
            source = input["plumbing"].asObjectOrEmpty(),
            defaults = mapOf(
                "autoApplyOnBoot" to JsonPrimitive(true),
                "preferHotReload" to JsonPrimitive(true),
                "reduceMotion" to JsonPrimitive(false),
            ),
        )

        return replaceEntries(
            source = input,
            overrides = mapOf(
                "schemaVersion" to JsonPrimitive(3),
                "interface" to newInterface,
                "privacy" to JsonObject(privacyWithoutLegacy),
                "account" to newAccount,
                "plumbing" to newPlumbing,
            ),
        )
    }

    private fun JsonElement?.asObjectOrEmpty(): JsonObject =
        runCatching { this?.jsonObject }.getOrNull() ?: JsonObject(emptyMap())

    private fun mergeWithDefaults(
        source: JsonObject,
        defaults: Map<String, JsonElement>,
    ): JsonObject {
        val merged = LinkedHashMap<String, JsonElement>(source.size + defaults.size)
        merged.putAll(source)
        defaults.forEach { (key, value) -> merged.putIfAbsent(key, value) }
        return JsonObject(merged)
    }

    private fun replaceEntries(
        source: JsonObject,
        overrides: Map<String, JsonElement>,
    ): JsonObject {
        val merged = LinkedHashMap<String, JsonElement>(source.size + overrides.size)
        merged.putAll(source)
        merged.putAll(overrides)
        return JsonObject(merged)
    }

    private fun defaultAutoReplyJson(): JsonObject = buildJsonObject {
        put("enabled", false)
        put("triggerRule", "all_incoming")
        put("matchKeyword", "")
        put("delaySeconds", 2)
        put("templateConfigured", false)
    }
}
