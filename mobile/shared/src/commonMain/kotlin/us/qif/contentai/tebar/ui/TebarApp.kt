package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*
import us.qif.contentai.tebar.state.AppGraph
import us.qif.contentai.tebar.state.SignedIn
import us.qif.contentai.tebar.state.UiMessage

internal enum class Destination { Home, Calendar, Posts, Comments, Settings, PostDetail, EditPost, Compose, CommentDetail,
    Ideas, Media, Conversation, SavedReplies, Automations, Runs, Links, Statistics,
}

private class NavItem(val destination: Destination, val label: StringResource, val icon: ImageVector)

private val navItems = listOf(
    NavItem(Destination.Home, Res.string.home, Icons.Filled.Home),
    NavItem(Destination.Calendar, Res.string.calendar, Icons.Filled.DateRange),
    NavItem(Destination.Posts, Res.string.posts, Icons.AutoMirrored.Filled.List),
    NavItem(Destination.Comments, Res.string.comments, Icons.Filled.Forum),
    NavItem(Destination.Settings, Res.string.settings, Icons.Filled.Settings),
)

/** A back stack entry, stored as "Destination:id" so it survives rotation. */
private fun entry(destination: Destination, id: String = "") = "${destination.name}:$id"
private fun String.destination() = Destination.valueOf(substringBefore(':'))
private fun String.argument() = substringAfter(':')

@Composable
fun TebarApp(graph: AppGraph, openUrl: (String) -> Unit, background: BackgroundControl) {
    MaterialTheme(colorScheme = ContentAiColors) {
        val session by graph.session.collectAsState()
        val signedIn by graph.signedIn.collectAsState()
        val active = signedIn
        when {
            active != null -> MainScreen(
                active,
                onSignOut = {
                    // The next user starts with checks off.
                    background.setEnabled(false)
                    graph.signOut()
                },
                openUrl = openUrl,
                background = background,
            )
            session.restoring -> Surface(modifier = Modifier.fillMaxSize()) {}
            else -> ConnectionScreen(session, graph::connect) { write -> graph.startOAuth(write, openUrl) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun MainScreen(
    signedIn: SignedIn,
    onSignOut: () -> Unit,
    openUrl: (String) -> Unit,
    background: BackgroundControl,
) {
    val content = signedIn.content
    val extras = signedIn.extras
    val accounts by content.accounts.collectAsState()
    var pendingSeed by remember { mutableStateOf<PostSeed?>(null) }
    val composeState by signedIn.compose.state.collectAsState()
    val canWrite by content.canWrite.collectAsState()
    var stack by rememberSaveable { mutableStateOf(listOf(entry(Destination.Home))) }
    var refreshTick by rememberSaveable { mutableStateOf(0) }
    var signOutStage by rememberSaveable { mutableStateOf(0) }
    val calendarView = remember(signedIn) { CalendarViewState(today()) }
    val snackbar = remember { SnackbarHostState() }
    var message by remember { mutableStateOf<UiMessage?>(null) }

    val current = stack.last()
    val destination = current.destination()
    val root = stack.first().destination()
    val nested = stack.size > 1

    fun push(next: Destination, id: String = "") {
        val item = entry(next, id)
        if (stack.last() != item) stack = stack + item
    }
    fun back() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }
    fun openRoot(target: Destination) {
        stack = listOf(entry(target))
    }

    fun startPost(seed: PostSeed) {
        signedIn.compose.startFrom(seed.content, seed.media, seed.ideaId)
        push(Destination.Compose)
    }
    /** An unsent post is replaced only after asking. */
    val usePost = { seed: PostSeed -> if (composeState.draft.isBlank) startPost(seed) else pendingSeed = seed }

    BackHandler(enabled = nested || root != Destination.Home) {
        if (nested) back() else openRoot(Destination.Home)
    }

    LaunchedEffect(signedIn) {
        signedIn.runner.messages.collect { message = it }
    }
    message?.let { pending ->
        val text = pending.asText()
        LaunchedEffect(pending) {
            snackbar.showSnackbar(text)
            message = null
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (nested) {
                        IconButton(onClick = ::back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.navigate_back))
                        }
                    }
                },
                title = {
                    Text(stringResource(destination.title()), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                },
                actions = {
                    when (destination) {
                        Destination.Home -> IconButton(onClick = { content.refreshHome(force = true) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(Res.string.refresh))
                        }
                        Destination.Calendar, Destination.Posts -> IconButton(onClick = { refreshTick++ }) {
                            Icon(Icons.Filled.Sync, contentDescription = stringResource(Res.string.refresh))
                        }
                        Destination.Comments -> IconButton(onClick = { refreshTick++ }) {
                            Icon(Icons.Filled.Sync, contentDescription = stringResource(Res.string.load_latest))
                        }
                        else -> Unit
                    }
                    if (canWrite && destination in setOf(Destination.Home, Destination.Calendar, Destination.Posts)) {
                        IconButton(onClick = { push(Destination.Compose) }) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(Res.string.new_post))
                        }
                    }
                    IconButton(onClick = { signOutStage = 1 }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = stringResource(Res.string.disconnect))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val wide = maxWidth >= 680.dp
            // As in Content AI, the calendar keeps the bottom bar on wide screens too.
            val rail = wide && root != Destination.Calendar
            Row(modifier = Modifier.fillMaxSize()) {
                if (rail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { item ->
                            NavigationRailItem(
                                selected = root == item.destination,
                                onClick = { openRoot(item.destination) },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val openPost = { id: String -> push(Destination.PostDetail, id) }
                        when (destination) {
                            Destination.Home -> HomeScreen(
                                content,
                                openPost,
                                onStatistics = { push(Destination.Statistics) },
                            ) { openRoot(Destination.Calendar) }
                            Destination.Calendar -> CalendarScreen(content, calendarView, openPost, refreshTick)
                            Destination.Posts -> PostsScreen(
                                content,
                                openPost,
                                refreshTick,
                                onIdeas = { push(Destination.Ideas) },
                                onMedia = { push(Destination.Media) },
                            )
                            Destination.Comments -> CommentsScreen(
                                content,
                                extras,
                                onComment = { push(Destination.CommentDetail, it) },
                                onConversation = { push(Destination.Conversation, it) },
                                refreshTick = refreshTick,
                            )
                            Destination.Settings -> SettingsScreen(
                                content,
                                background,
                                onSavedReplies = { push(Destination.SavedReplies) },
                                onAutomations = { push(Destination.Automations) },
                                onLinks = { push(Destination.Links) },
                            )
                            Destination.Ideas -> IdeasScreen(extras, canWrite, usePost)
                            Destination.Media -> MediaScreen(extras, canWrite, usePost)
                            Destination.Conversation -> ConversationScreen(extras, canWrite, current.argument())
                            Destination.SavedReplies -> SavedRepliesScreen(extras, canWrite)
                            Destination.Automations ->
                                AutomationsScreen(extras, accounts, canWrite) { push(Destination.Runs, it) }
                            Destination.Runs -> RunsScreen(extras, current.argument())
                            Destination.Links -> LinksScreen(extras, canWrite, openUrl)
                            Destination.Statistics -> StatisticsScreen(extras, accounts, openUrl)
                            Destination.PostDetail -> PostDetailScreen(
                                content = content,
                                postId = current.argument(),
                                onEdit = { push(Destination.EditPost, current.argument()) },
                                onOpenUrl = openUrl,
                            )
                            Destination.EditPost -> EditPostScreen(content, current.argument()) {
                                // The save may finish after the user has already left.
                                if (stack.last() == current) back()
                            }
                            Destination.Compose -> ComposeScreen(signedIn.compose, content) {
                                if (stack.last() == current) back()
                            }
                            Destination.CommentDetail ->
                                CommentDetailScreen(content, extras, current.argument(), openUrl)
                        }
                    }
                    if (!rail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            navItems.forEach { item ->
                                NavigationBarItem(
                                    selected = root == item.destination,
                                    onClick = { openRoot(item.destination) },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(stringResource(item.label), maxLines = 1) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingSeed?.let { seed ->
        ConfirmDialog(
            stringResource(Res.string.replace_draft_title),
            stringResource(Res.string.replace_draft_body),
            stringResource(Res.string.replace),
            { startPost(seed) },
            { pendingSeed = null },
        )
    }

    if (signOutStage > 0) {
        val first = signOutStage == 1
        AlertDialog(
            onDismissRequest = { signOutStage = 0 },
            title = {
                Text(stringResource(if (first) Res.string.disconnect_first_title else Res.string.disconnect_second_title))
            },
            text = {
                Text(stringResource(if (first) Res.string.disconnect_first_body else Res.string.disconnect_second_body))
            },
            confirmButton = {
                TextButton(onClick = {
                    if (first) {
                        signOutStage = 2
                    } else {
                        signOutStage = 0
                        onSignOut()
                    }
                }) {
                    Text(
                        stringResource(
                            if (first) Res.string.disconnect_continue else Res.string.disconnect_remove_and_disconnect,
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { signOutStage = 0 }) {
                    Text(stringResource(Res.string.disconnect_stay_connected))
                }
            },
        )
    }
}

private fun Destination.title(): StringResource = when (this) {
    Destination.Home -> Res.string.home
    Destination.Calendar -> Res.string.calendar
    Destination.Posts -> Res.string.posts
    Destination.Comments -> Res.string.comments
    Destination.Settings -> Res.string.settings
    Destination.PostDetail -> Res.string.post_detail
    Destination.EditPost -> Res.string.compose_edit
    Destination.Compose -> Res.string.compose_new
    Destination.CommentDetail -> Res.string.comment_detail
    Destination.Ideas -> Res.string.ideas
    Destination.Media -> Res.string.media_library
    Destination.Conversation -> Res.string.conversation
    Destination.SavedReplies -> Res.string.saved_replies
    Destination.Automations -> Res.string.automations
    Destination.Runs -> Res.string.runs
    Destination.Links -> Res.string.short_links
    Destination.Statistics -> Res.string.statistics
}
