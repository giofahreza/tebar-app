package us.qif.contentai.tebar.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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

internal enum class Destination {
    Home, Calendar, Posts, Comments, Settings, PostDetail, EditPost, Compose, CommentDetail,
    Ideas, Media, Conversation, SavedReplies, Statistics, Automations, Automation, Links, Link,
}

private class NavItem(val destination: Destination, val label: StringResource, val icon: ImageVector)

private val navItems = listOf(
    NavItem(Destination.Home, Res.string.home, Icons.Filled.Home),
    NavItem(Destination.Calendar, Res.string.calendar, Icons.Filled.DateRange),
    NavItem(Destination.Posts, Res.string.posts, Icons.AutoMirrored.Filled.List),
    NavItem(Destination.Comments, Res.string.comments, Icons.Filled.Forum),
    NavItem(Destination.Settings, Res.string.settings, Icons.Filled.Settings),
)

@Composable
private fun NavIcon(item: NavItem, openComments: Int?) {
    val count = openComments?.takeIf { item.destination == Destination.Comments && it > 0 }
    if (count == null) {
        Icon(item.icon, contentDescription = null)
    } else {
        BadgedBox(badge = { Badge { Text(if (count > 99) "99+" else count.toString()) } }) {
            Icon(item.icon, contentDescription = null)
        }
    }
}

/** A back stack entry, stored as "Destination:id" so it survives rotation. */
private fun entry(destination: Destination, id: String = "") = "${destination.name}:$id"
private fun String.destination() = Destination.valueOf(substringBefore(':'))
private fun String.argument() = substringAfter(':')

@Composable
fun TebarApp(
    graph: AppGraph,
    openUrl: (String) -> Unit,
    /** Opens Tebar's sign-in page, whose address comes from the app itself. */
    openSignIn: (String) -> Unit = openUrl,
) {
    MaterialTheme(colorScheme = ContentAiColors) {
        val session by graph.session.collectAsState()
        val signedIn by graph.signedIn.collectAsState()
        val active = signedIn
        when {
            active != null -> MainScreen(active, onSignOut = graph::signOut, openUrl = openUrl)
            session.restoring -> Surface(modifier = Modifier.fillMaxSize()) {}
            else -> ConnectionScreen(session, graph::connect) { graph.startOAuth(openSignIn) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun MainScreen(signedIn: SignedIn, onSignOut: () -> Unit, openUrl: (String) -> Unit) {
    val content = signedIn.content
    val canWrite by content.canWrite.collectAsState()
    val canDelete by content.canDelete.collectAsState()
    val openComments by content.openCommentCount.collectAsState()
    // Right after signing in the calendar opens; otherwise the app starts at Home.
    var stack by rememberSaveable {
        mutableStateOf(listOf(entry(if (signedIn.justConnected) Destination.Calendar else Destination.Home)))
    }
    var messagesShown by rememberSaveable { mutableStateOf(false) }
    // Keeps each page's filters while another page is on top of it.
    val pages = rememberSaveableStateHolder()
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
        if (stack.size > 1) {
            pages.removeState(stack.last())
            stack = stack.dropLast(1)
        }
    }
    fun openRoot(target: Destination) {
        stack.drop(1).forEach { pages.removeState(it) }
        stack = listOf(entry(target))
    }

    BackHandler(enabled = nested || root != Destination.Home) {
        if (nested) back() else openRoot(Destination.Home)
    }

    LaunchedEffect(signedIn, root) { content.refreshCounts() }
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
                    if (destination == Destination.Home) {
                        IconButton(onClick = { push(Destination.Statistics) }) {
                            Icon(Icons.Filled.BarChart, contentDescription = stringResource(Res.string.statistics))
                        }
                    }
                    if (destination == Destination.Posts) {
                        IconButton(onClick = { push(Destination.Ideas) }) {
                            Icon(Icons.Filled.Lightbulb, contentDescription = stringResource(Res.string.ideas))
                        }
                        IconButton(onClick = { push(Destination.Media) }) {
                            Icon(Icons.Filled.PermMedia, contentDescription = stringResource(Res.string.media_library))
                        }
                    }
                    when (destination) {
                        Destination.Home -> IconButton(onClick = { content.refreshHome(force = true) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(Res.string.refresh))
                        }
                        Destination.Calendar, Destination.Posts, Destination.Ideas, Destination.Media,
                        Destination.Statistics, Destination.Automations, Destination.Links,
                        Destination.SavedReplies,
                        -> IconButton(onClick = { refreshTick++ }) {
                            Icon(Icons.Filled.Sync, contentDescription = stringResource(Res.string.refresh))
                        }
                        Destination.Comments -> IconButton(onClick = { refreshTick++ }) {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = stringResource(
                                    if (messagesShown) Res.string.refresh else Res.string.load_latest,
                                ),
                            )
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
                                icon = { NavIcon(item, openComments) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        val openPost = { id: String -> push(Destination.PostDetail, id) }
                        CompositionLocalProvider(LocalCanDelete provides canDelete) {
                        pages.SaveableStateProvider(current) {
                        when (destination) {
                            Destination.Home -> HomeScreen(content, openPost) { openRoot(Destination.Calendar) }
                            Destination.Calendar -> CalendarScreen(content, calendarView, openPost, refreshTick)
                            Destination.Posts -> PostsScreen(content, openPost, refreshTick)
                            Destination.Comments -> {
                                val accounts by content.accounts.collectAsState()
                                val switch: @Composable () -> Unit = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(!messagesShown, { messagesShown = false }, {
                                            Text(stringResource(Res.string.comments))
                                        })
                                        FilterChip(messagesShown, { messagesShown = true }, {
                                            Text(stringResource(Res.string.messages))
                                        })
                                    }
                                }
                                if (messagesShown) {
                                    MessagesList(signedIn.inbox, accounts, refreshTick, switch) {
                                        push(Destination.Conversation, it)
                                    }
                                } else {
                                    CommentsScreen(content, { push(Destination.CommentDetail, it) }, refreshTick, switch)
                                }
                            }
                            Destination.Settings -> SettingsScreen(content) {
                                SettingsExtras(
                                    signedIn.notifications,
                                    onSavedReplies = { push(Destination.SavedReplies) },
                                    onAutomations = { push(Destination.Automations) },
                                    onLinks = { push(Destination.Links) },
                                )
                            }
                            Destination.Ideas -> IdeasScreen(
                                signedIn.library,
                                canWrite,
                                refreshTick,
                                hasUnsentPost = { !signedIn.compose.state.value.draft.isBlank },
                            ) {
                                signedIn.compose.startFromIdea(it)
                                push(Destination.Compose)
                            }
                            Destination.Media ->
                                MediaScreen(signedIn.library, canWrite, refreshTick, signedIn.compose::addFromLibrary)
                            Destination.Conversation ->
                                ConversationScreen(signedIn.inbox, current.argument(), canWrite, signedIn.library, openUrl)
                            Destination.SavedReplies -> SavedRepliesScreen(signedIn.inbox, canWrite, refreshTick)
                            Destination.Statistics -> {
                                val accounts by content.accounts.collectAsState()
                                StatisticsScreen(signedIn.growth, accounts, refreshTick, openUrl)
                            }
                            Destination.Automations -> {
                                val accounts by content.accounts.collectAsState()
                                AutomationsScreen(
                                    signedIn.growth,
                                    accounts,
                                    canWrite,
                                    refreshTick,
                                    onOpen = { push(Destination.Automation, it) },
                                    onNew = { push(Destination.Automation) },
                                )
                            }
                            Destination.Automation -> {
                                val accounts by content.accounts.collectAsState()
                                AutomationScreen(signedIn.growth, accounts, canWrite, current.argument(), signedIn.library) {
                                    if (stack.last() == current) back()
                                }
                            }
                            Destination.Links -> LinksScreen(signedIn.growth, canWrite, refreshTick) {
                                push(Destination.Link, it)
                            }
                            Destination.Link -> LinkScreen(signedIn.growth, current.argument(), canWrite, openUrl) {
                                if (stack.last() == current) back()
                            }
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
                            Destination.Compose -> ComposeScreen(signedIn.compose, content, signedIn.library) {
                                if (stack.last() == current) back()
                            }
                            Destination.CommentDetail -> CommentDetailScreen(content, signedIn.library, current.argument(), openUrl)
                        }
                        }
                        }
                        // Above the navigation bar, so a message never blocks it.
                        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
                    }
                    if (!rail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            navItems.forEach { item ->
                                NavigationBarItem(
                                    selected = root == item.destination,
                                    onClick = { openRoot(item.destination) },
                                    icon = { NavIcon(item, openComments) },
                                    label = { Text(stringResource(item.label), maxLines = 1) },
                                )
                            }
                        }
                    }
                }
            }
        }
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
    Destination.Statistics -> Res.string.statistics
    Destination.Automations -> Res.string.automations
    Destination.Automation -> Res.string.automation
    Destination.Links -> Res.string.short_links
    Destination.Link -> Res.string.short_link
}
