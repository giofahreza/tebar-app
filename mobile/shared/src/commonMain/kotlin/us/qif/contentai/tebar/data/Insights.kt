package us.qif.contentai.tebar.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/*
 * The OpenAPI spec and the docs give no response schema for the statistics
 * endpoints, so this reads whatever numbers are there and ignores the rest.
 * The account entries match a real response; the top posts were empty in it.
 */

data class Metric(val name: String, val value: Long)

data class AccountStats(val accountId: String, val metrics: List<Metric>)

data class TopPost(val text: String, val url: String?, val metrics: List<Metric>)

data class InsightsSummary(val accounts: List<AccountStats>, val topPosts: List<TopPost>)

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

/** A number, or the number inside `{"value": …}` / `{"total": …}`. Null means the platform reported nothing. */
private fun JsonElement?.number(): Long? = when (this) {
    is JsonPrimitive -> takeUnless { it.isString }?.longOrNull
    is JsonObject -> (get("value") as? JsonPrimitive)?.longOrNull ?: (get("total") as? JsonPrimitive)?.longOrNull
    else -> null
}

/**
 * Statistics list their metrics as `[{"metric": "views", "value": 10}]`, with the post count
 * beside them in `posts`. Top posts have not been seen yet, so a plain name to number map is
 * accepted too.
 */
private fun JsonObject.metrics(): List<Metric> {
    val listed = get("metrics") as? JsonArray
    if (listed != null) {
        val values = listed.filterIsInstance<JsonObject>().mapNotNull { entry ->
            val name = entry["metric"].text() ?: return@mapNotNull null
            entry["value"].number()?.let { Metric(name, it) }
        }
        return values + listOfNotNull(get("posts").number()?.let { Metric("posts", it) })
    }
    val source = listOf("totals", "metrics", "insights").firstNotNullOfOrNull { get(it) as? JsonObject } ?: this
    return source.entries.mapNotNull { (name, value) -> value.number()?.let { Metric(name, it) } }
}

private fun JsonObject.objects(vararg keys: String): List<JsonObject> =
    keys.firstNotNullOfOrNull { get(it) as? JsonArray }?.filterIsInstance<JsonObject>().orEmpty()

internal fun parseInsights(root: JsonObject): InsightsSummary {
    val data = root["data"] as? JsonObject ?: root
    val accounts = data.objects("accounts", "data").mapNotNull { item ->
        val account = item["account"] as? JsonObject
        val id = item["account_id"].text() ?: account?.get("id").text() ?: item["id"].text() ?: return@mapNotNull null
        AccountStats(id, item.metrics())
    }
    val top = data.objects("top_posts").map { item ->
        val post = item["post"] as? JsonObject ?: item
        TopPost(
            text = listOf("content", "caption", "text", "title").firstNotNullOfOrNull { post[it].text() }.orEmpty(),
            url = post["permalink"].text() ?: post["url"].text(),
            metrics = item.metrics(),
        )
    }
    return InsightsSummary(accounts, top)
}
