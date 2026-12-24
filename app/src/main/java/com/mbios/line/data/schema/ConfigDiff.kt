package com.mbios.line.data.schema

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

data class ConfigChange(
    val path: String,
    val oldValue: String,
    val newValue: String,
) {
    /**
     * Format required by AppLog redaction rules: "key: old -> new".
     */
    fun toLogLine(): String = "$path: $oldValue → $newValue"
}

object ConfigDiff {
    fun compute(before: ConfigSchema, after: ConfigSchema): List<ConfigChange> {
        val beforeJson = ConfigSchema.jsonCodec.encodeToJsonElement(before.normalized()).jsonObject
        val afterJson = ConfigSchema.jsonCodec.encodeToJsonElement(after.normalized()).jsonObject
        val changes = mutableListOf<ConfigChange>()
        diffObjects("", beforeJson, afterJson, changes)
        return changes.sortedBy { it.path }
    }

    private fun diffObjects(
        prefix: String,
        before: JsonObject,
        after: JsonObject,
        out: MutableList<ConfigChange>,
    ) {
        val keys = (before.keys + after.keys).toSortedSet()
        for (key in keys) {
            if (key == "schemaVersion") continue
            val path = if (prefix.isEmpty()) key else "$prefix.$key"
            val oldEl = before[key]
            val newEl = after[key]
            if (oldEl == newEl) continue
            if (oldEl is JsonObject && newEl is JsonObject) {
                diffObjects(path, oldEl, newEl, out)
            } else {
                out.add(
                    ConfigChange(
                        path = path,
                        oldValue = summarize(oldEl),
                        newValue = summarize(newEl),
                    )
                )
            }
        }
    }

    private fun summarize(element: JsonElement?): String = when (element) {
        null -> "null"
        else -> element.toString()
    }
}
