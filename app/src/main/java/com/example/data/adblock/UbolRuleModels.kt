package com.example.data.adblock

import android.util.JsonReader
import android.util.JsonToken
import java.io.InputStream
import java.io.InputStreamReader

enum class DnrActionType {
    BLOCK,
    ALLOW,
    ALLOW_ALL_REQUESTS,
    OTHER
}

data class DnrCondition(
    val urlFilter: String? = null,
    val regexFilter: String? = null,
    val requestDomains: Set<String> = emptySet(),
    val excludedRequestDomains: Set<String> = emptySet(),
    val initiatorDomains: Set<String> = emptySet(),
    val excludedInitiatorDomains: Set<String> = emptySet(),
    val resourceTypes: Set<String> = emptySet(),
    val isUrlFilterCaseSensitive: Boolean = false
)

data class DnrRule(
    val id: Int,
    val priority: Int = 1,
    val actionType: DnrActionType,
    val condition: DnrCondition
)

object UbolDnrParser {

    fun parseRuleset(inputStream: InputStream): List<DnrRule> {
        val rules = ArrayList<DnrRule>(256)
        JsonReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonToken.BEGIN_ARRAY) return emptyList()
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    parseRule(reader)?.let { rules.add(it) }
                } else {
                    reader.skipValue()
                }
            }
            reader.endArray()
        }
        return rules
    }

    private fun parseRule(reader: JsonReader): DnrRule? {
        var id = 0
        var priority = 1
        var actionType = DnrActionType.OTHER
        var condition = DnrCondition()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = safeNextInt(reader, 0)
                "priority" -> priority = safeNextInt(reader, 1)
                "action" -> actionType = parseAction(reader)
                "condition" -> condition = parseCondition(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (actionType == DnrActionType.OTHER) return null
        return DnrRule(
            id = id,
            priority = priority,
            actionType = actionType,
            condition = condition
        )
    }

    private fun parseAction(reader: JsonReader): DnrActionType {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue()
            return DnrActionType.OTHER
        }
        var type = DnrActionType.OTHER
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "type" -> {
                    val value = safeNextString(reader)
                    type = when (value) {
                        "block" -> DnrActionType.BLOCK
                        "allow" -> DnrActionType.ALLOW
                        "allowAllRequests" -> DnrActionType.ALLOW_ALL_REQUESTS
                        else -> DnrActionType.OTHER
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return type
    }

    private fun parseCondition(reader: JsonReader): DnrCondition {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue()
            return DnrCondition()
        }
        var urlFilter: String? = null
        var regexFilter: String? = null
        var requestDomains: Set<String> = emptySet()
        var excludedRequestDomains: Set<String> = emptySet()
        var initiatorDomains: Set<String> = emptySet()
        var excludedInitiatorDomains: Set<String> = emptySet()
        var resourceTypes: Set<String> = emptySet()
        var isCaseSensitive = false

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "urlFilter" -> urlFilter = safeNextString(reader)
                "regexFilter" -> regexFilter = safeNextString(reader)
                "requestDomains", "domains" -> requestDomains = parseStringSet(reader)
                "excludedRequestDomains", "excludedDomains" -> excludedRequestDomains = parseStringSet(reader)
                "initiatorDomains" -> initiatorDomains = parseStringSet(reader)
                "excludedInitiatorDomains" -> excludedInitiatorDomains = parseStringSet(reader)
                "resourceTypes" -> resourceTypes = parseStringSet(reader)
                "isUrlFilterCaseSensitive" -> {
                    isCaseSensitive = if (reader.peek() == JsonToken.BOOLEAN) {
                        reader.nextBoolean()
                    } else {
                        reader.skipValue()
                        false
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return DnrCondition(
            urlFilter = urlFilter,
            regexFilter = regexFilter,
            requestDomains = requestDomains,
            excludedRequestDomains = excludedRequestDomains,
            initiatorDomains = initiatorDomains,
            excludedInitiatorDomains = excludedInitiatorDomains,
            resourceTypes = resourceTypes,
            isUrlFilterCaseSensitive = isCaseSensitive
        )
    }

    private fun parseStringSet(reader: JsonReader): Set<String> {
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            reader.skipValue()
            return emptySet()
        }
        val result = HashSet<String>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() == JsonToken.STRING) {
                result.add(reader.nextString().lowercase())
            } else {
                reader.skipValue()
            }
        }
        reader.endArray()
        return result
    }

    private fun safeNextInt(reader: JsonReader, fallback: Int): Int {
        return if (reader.peek() == JsonToken.NUMBER) {
            reader.nextInt()
        } else {
            reader.skipValue()
            fallback
        }
    }

    private fun safeNextString(reader: JsonReader): String? {
        return if (reader.peek() == JsonToken.STRING) {
            reader.nextString()
        } else {
            reader.skipValue()
            null
        }
    }
}
