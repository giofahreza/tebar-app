package us.qif.contentai.tebar.data

import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import us.qif.contentai.tebar.model.AutomationDraft
import us.qif.contentai.tebar.model.PlatformPost
import us.qif.contentai.tebar.model.actions
import us.qif.contentai.tebar.model.toDraft
import us.qif.contentai.tebar.model.trigger

/** Statistics, DM automations and short links. */
class GrowthRepository internal constructor(
    private val api: TebarApi,
    private val cache: ItemCache,
    private val gate: SyncGate,
) {
    val automations = cache.objects(Kinds.AUTOMATION).map { items -> items.map { it.toAutomation() } }
    val links = cache.objects(Kinds.LINK).map { items -> items.map { it.toShortLink() } }
    val automationsUpdatedAt = gate.lastSync("automations")
    val linksUpdatedAt = gate.lastSync("links")

    // region statistics

    fun summary(key: String) = cache.single(Kinds.INSIGHTS, key).map { it?.toInsightsSummary() }
    fun postStats(key: String) = cache.single(Kinds.POST_INSIGHTS, key).map { it?.toPostStats() }
    fun insightsUpdatedAt(key: String) = gate.lastSync("insights:$key")

    /** [accountId] null means every account, which has a summary but no post list. */
    suspend fun refreshInsights(
        key: String,
        accountIds: List<String>,
        accountId: String?,
        days: Int,
        zone: TimeZone,
        force: Boolean,
    ) = gate.sync("insights:$key", 15.minutes, force) {
        val now = cache.now()
        val to = now.toLocalDateTime(zone).date.toString()
        val from = (now - (days - 1).days).toLocalDateTime(zone).date.toString()
        val wanted = if (accountId != null) listOf(accountId) else accountIds.take(100)
        if (wanted.isNotEmpty()) {
            cache.put(Kinds.INSIGHTS, key, api.insightsSummary(wanted, from, to, zone.id))
            if (accountId != null) cache.put(Kinds.POST_INSIGHTS, key, api.postInsights(accountId, from, to, zone.id))
        }
    }

    // endregion

    // region automations

    suspend fun refreshAutomations(force: Boolean) = gate.sync("automations", 5.minutes, force) {
        cache.store.replaceItems(Kinds.AUTOMATION, "", cache.rows(Kinds.AUTOMATION, api.automations()))
    }

    /** The newest posts of an account, to pick the ones to watch. */
    suspend fun platformPosts(accountId: String): List<PlatformPost> =
        api.platformPosts(accountId, null).first.mapNotNull { json ->
            val id = json.str("id") ?: return@mapNotNull null
            PlatformPost(id, json.str("text") ?: json.str("content") ?: json.str("caption") ?: id)
        }

    /** [id] is null for a new automation. The account and kind of an existing one cannot change. */
    suspend fun saveAutomation(id: String?, draft: AutomationDraft) {
        val saved = if (id == null) {
            api.createAutomation(
                buildJsonObject {
                    put("account_id", draft.accountId)
                    put("kind", draft.kind.api)
                    put("name", draft.name.trim())
                    put("enabled", draft.enabled)
                    put("trigger", draft.trigger())
                    put("actions", draft.actions())
                    put("once_per_person", draft.oncePerPerson)
                },
            )
        } else {
            val current = checkNotNull(
                cache.store.itemSnapshot(Kinds.AUTOMATION).firstOrNull { it.id == id }?.parsed()?.toAutomation(),
            )
            val before = current.toDraft()
            api.updateAutomation(
                id,
                buildJsonObject {
                    put("name", draft.name.trim())
                    put("enabled", draft.enabled)
                    // Untouched parts are not sent, so settings made on the web stay exactly as they are.
                    if (draft.trigger(current.trigger) != before.trigger(current.trigger)) {
                        put("trigger", draft.trigger(current.trigger))
                    }
                    if (draft.oncePerPerson != before.oncePerPerson) put("once_per_person", draft.oncePerPerson)
                    if (draft.actions(current.actions) != before.actions(current.actions)) {
                        put("actions", draft.actions(current.actions))
                    }
                },
            )
        }
        cache.update(Kinds.AUTOMATION, saved)
    }

    suspend fun setAutomationEnabled(id: String, enabled: Boolean) =
        cache.update(Kinds.AUTOMATION, api.updateAutomation(id, buildJsonObject { put("enabled", enabled) }))

    suspend fun deleteAutomation(id: String) {
        api.deleteAutomation(id)
        cache.delete(Kinds.AUTOMATION, id)
        cache.store.replaceItems(Kinds.AUTOMATION_RUN, id, emptyList())
    }

    fun runs(automationId: String) =
        cache.objects(Kinds.AUTOMATION_RUN, automationId).map { items -> items.map { it.toAutomationRun() } }

    suspend fun runsPage(automationId: String, cursor: String?): String? {
        val (items, next) = api.automationRuns(automationId, cursor)
        cache.savePage(Kinds.AUTOMATION_RUN, items, first = cursor == null, last = next == null, parent = automationId)
        return next
    }

    // endregion

    // region short links

    suspend fun linksPage(cursor: String?): String? {
        val (items, next) = api.links(cursor)
        cache.savePage(Kinds.LINK, items, first = cursor == null, last = next == null)
        cache.store.setMeta("sync:links", cache.now().toString())
        return next
    }

    /** Trying the same link again reuses its key, so a lost answer cannot create two. */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun createLink(url: String, title: String, alias: String) {
        val body = buildJsonObject {
            put("url", url)
            if (title.isNotBlank()) put("title", title)
            if (alias.isNotBlank()) put("alias", alias)
        }.toString()
        val saved = cache.store.getMeta(PENDING_LINK)?.takeIf { it.substringAfter('\n') == body }
        val key = saved?.substringBefore('\n') ?: Uuid.random().toString()
        cache.store.setMeta(PENDING_LINK, "$key\n$body")
        val created = try {
            api.createLink(body, key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            if (error.status < 500) cache.store.setMeta(PENDING_LINK, null)
            throw error
        } catch (_: Exception) {
            api.createLink(body, key)
        }
        cache.update(Kinds.LINK, created)
        cache.store.setMeta(PENDING_LINK, null)
    }

    suspend fun updateLink(id: String, url: String, title: String) = cache.update(
        Kinds.LINK,
        api.updateLink(
            id,
            buildJsonObject {
                put("url", url)
                if (title.isBlank()) put("title", JsonNull) else put("title", title)
            },
        ),
    )

    suspend fun setLinkEnabled(id: String, enabled: Boolean) =
        cache.update(Kinds.LINK, api.updateLink(id, buildJsonObject { put("enabled", enabled) }))

    suspend fun deleteLink(id: String) {
        api.deleteLink(id)
        cache.delete(Kinds.LINK, id)
        cache.delete(Kinds.LINK_STATS, id)
    }

    fun linkStats(id: String) = cache.single(Kinds.LINK_STATS, id).map { it?.toLinkStats() }

    suspend fun refreshLinkStats(id: String) = cache.put(Kinds.LINK_STATS, id, api.linkStats(id))

    // endregion

    private companion object {
        const val PENDING_LINK = "link_pending"
    }
}
