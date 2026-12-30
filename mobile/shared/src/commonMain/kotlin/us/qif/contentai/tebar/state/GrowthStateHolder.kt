package us.qif.contentai.tebar.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import us.qif.contentai.tebar.model.PlatformPost
import kotlinx.datetime.TimeZone
import us.qif.contentai.tebar.data.GrowthRepository
import us.qif.contentai.tebar.model.AutomationDraft

/** Which statistics are shown; also their cache key. */
data class InsightsQuery(val accountId: String?, val days: Int) {
    val key: String get() = "$days:${accountId ?: "all"}"
}

class GrowthStateHolder(
    private val repository: GrowthRepository,
    private val runner: ActionRunner,
    scope: CoroutineScope,
) {
    val automations = repository.automations.asState(scope, emptyList())
    val links = repository.links.asState(scope, emptyList())
    val automationsUpdatedAt = repository.automationsUpdatedAt.asState(scope, null)
    val linksUpdatedAt = repository.linksUpdatedAt.asState(scope, null)
    val cursors = Cursors()
    val busy get() = runner.busy
    val errors get() = runner.errors

    fun summary(query: InsightsQuery) = repository.summary(query.key)
    fun postStats(query: InsightsQuery) = repository.postStats(query.key)
    fun insightsUpdatedAt(query: InsightsQuery) = repository.insightsUpdatedAt(query.key)

    fun refreshInsights(query: InsightsQuery, accountIds: List<String>, force: Boolean = false) =
        runner.run("insights:${query.key}", notify = force) {
            repository.refreshInsights(
                query.key, accountIds, query.accountId, query.days, TimeZone.currentSystemDefault(), force,
            )
        }

    fun refreshAutomations(force: Boolean = false) =
        runner.run("automations", notify = force) { repository.refreshAutomations(force) }

    fun saveAutomation(id: String?, draft: AutomationDraft, onDone: () -> Unit) =
        runner.run("automation:save", MessageKey.Saved) {
            repository.saveAutomation(id, draft)
            onDone()
        }

    private val found = MutableStateFlow(emptyMap<String, List<PlatformPost>>())
    /** Posts that can be watched, per account. */
    val platformPosts: StateFlow<Map<String, List<PlatformPost>>> = found.asStateFlow()

    fun loadPlatformPosts(accountId: String) = runner.run("posts-of:$accountId", notify = false) {
        val posts = repository.platformPosts(accountId)
        found.update { it + (accountId to posts) }
    }

    fun setAutomationEnabled(id: String, enabled: Boolean) =
        runner.run("automation:$id", MessageKey.ActionSaved) { repository.setAutomationEnabled(id, enabled) }

    fun deleteAutomation(id: String) =
        runner.run("automation:$id", MessageKey.Deleted) { repository.deleteAutomation(id) }

    fun runs(automationId: String) = repository.runs(automationId)

    fun loadRuns(automationId: String, more: Boolean = false) {
        val key = "runs:$automationId"
        val cursor = if (more) cursors[key] ?: return else null
        runner.run(key, notify = more) { cursors.remember(key, repository.runsPage(automationId, cursor)) }
    }

    fun loadLinks(more: Boolean = false) {
        val cursor = if (more) cursors["links"] ?: return else null
        runner.run("links", notify = more) { cursors.remember("links", repository.linksPage(cursor)) }
    }

    fun createLink(url: String, title: String, alias: String, onDone: () -> Unit) =
        runner.run("link:save", MessageKey.Saved) {
            repository.createLink(url.trim(), title.trim(), alias.trim())
            onDone()
        }

    fun updateLink(id: String, url: String, title: String, onDone: () -> Unit) =
        runner.run("link:save", MessageKey.Saved) {
            repository.updateLink(id, url.trim(), title.trim())
            onDone()
        }

    fun setLinkEnabled(id: String, enabled: Boolean) =
        runner.run("link:$id", MessageKey.ActionSaved) { repository.setLinkEnabled(id, enabled) }

    fun deleteLink(id: String) = runner.run("link:$id", MessageKey.Deleted) { repository.deleteLink(id) }

    fun linkStats(id: String) = repository.linkStats(id)

    fun refreshLinkStats(id: String) = runner.run("link:$id:stats", notify = false) { repository.refreshLinkStats(id) }

    fun copied() = runner.notify(MessageKey.LinkCopied)
}
