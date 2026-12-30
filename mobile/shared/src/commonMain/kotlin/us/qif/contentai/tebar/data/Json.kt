package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Lenient readers for objects whose shape may grow or is not fully described by the spec.
 * A missing or unexpected value reads as null instead of failing the whole screen.
 */

internal fun JsonElement?.at(vararg path: String): JsonElement? =
    path.fold(this) { element, key -> (element as? JsonObject)?.get(key) }

internal fun JsonElement?.str(vararg path: String): String? =
    (at(*path) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

internal fun JsonElement?.long(vararg path: String): Long? = (at(*path) as? JsonPrimitive)?.longOrNull

internal fun JsonElement?.double(vararg path: String): Double? = (at(*path) as? JsonPrimitive)?.doubleOrNull

internal fun JsonElement?.bool(vararg path: String): Boolean? = (at(*path) as? JsonPrimitive)?.booleanOrNull

internal fun JsonElement?.list(vararg path: String): List<JsonElement> = at(*path) as? JsonArray ?: emptyList()

internal fun JsonElement?.obj(vararg path: String): JsonObject? = at(*path) as? JsonObject

internal fun ItemRow.str(vararg path: String): String? = parsed().str(*path)
