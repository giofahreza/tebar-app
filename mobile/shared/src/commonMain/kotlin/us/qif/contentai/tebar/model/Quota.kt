package us.qif.contentai.tebar.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** How much of a platform's daily posting allowance is gone. */
data class Quota(val used: Long, val limit: Long)

/**
 * The API documents no field names for this answer, so the usual ones are tried and
 * nothing is shown unless both numbers are clearly there.
 */
fun parseQuota(body: JsonObject): Quota? {
    var root = body
    body["data"]?.let { data ->
        root = (data as? JsonObject) ?: (data as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
    }
    val config = root["config"] as? JsonObject
    fun number(source: JsonObject?, vararg names: String) =
        names.firstNotNullOfOrNull { (source?.get(it) as? JsonPrimitive)?.longOrNull }
    val used = number(root, "used", "quota_usage", "usage", "posts_used") ?: return null
    val limit = number(root, "limit", "quota_total", "total", "allowed", "posts_allowed")
        ?: number(config, "quota_total", "limit")
        ?: return null
    return Quota(used, limit).takeIf { used >= 0 && limit > 0 }
}
