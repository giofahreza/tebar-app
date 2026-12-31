package us.qif.contentai.tebar.ui

import us.qif.contentai.tebar.state.ContentStateHolder
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

private class NavItem(
    val destination: Destination,
    val label: StringResource,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val navItems = listOf(
    NavItem(Destination.Home, Res.string.home, Icons.Outlined.Home, Icons.Filled.Home),
    NavItem(Destination.Calendar, Res.string.calendar, Icons.Outlined.CalendarToday, Icons.Filled.CalendarToday),
    NavItem(Destination.Posts, Res.string.posts, Icons.AutoMirrored.Filled.FormatListBulleted, Icons.AutoMirrored.Filled.FormatListBulleted),
    NavItem(Destination.Comments, Res.string.comments, Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    NavItem(Destination.Settings, Res.string.settings, Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
private fun NavIcon(item: NavItem, selected: Boolean, openComments: Int?) {
    val count = openComments?.takeIf { item.destination == Destination.Comments && it > 0 }
    val icon = if (selected) item.selectedIcon else item.icon
    if (count == null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
    } else {
        BadgedBox(badge = { Badge { Text(if (count > 99) "99+" else count.toString()) } }) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun BottomBar(root: Destination, openComments: Int?, onSelect: (Destination) -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding().height(54.dp).padding(top = 4.dp).selectableGroup()) {
            navItems.forEach { item ->
                val selected = root == item.destination
                val color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = selected, role = Role.Tab) { onSelect(item.destination) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    CompositionLocalProvider(LocalContentColor provides color) {
                        NavIcon(item, selected, openComments)
                        Text(stringResource(item.label), fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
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
    // The text being searched for on the open main page; null while search is closed.
    var search by rememberSaveable { mutableStateOf<String?>(null) }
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
        if (target != root) search = null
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val toggleSearch = { search = if (search == null) "" else null }
            val searchAction: @Composable () -> Unit = {
                HeaderIcon(Icons.Outlined.Search, stringResource(Res.string.search), toggleSearch)
            }
            if (!nested && destination == Destination.Home) {
                PageHeader(
                    stringResource(Res.string.home),
                    leading = {
                        HomeMenu(
                            content,
                            onStatistics = { push(Destination.Statistics) },
                            onIdeas = { push(Destination.Ideas) },
                            onMedia = { push(Destination.Media) },
                        )
                    },
                ) {
                    HeaderIcon(Icons.Outlined.Notifications, stringResource(Res.string.notifications)) {
                        openRoot(Destination.Settings)
                    }
                }
            } else if (!nested && destination == Destination.Calendar) {
                PageHeader(stringResource(Res.string.calendar)) {
                    searchAction()
                    if (canWrite) {
                        HeaderIcon(Icons.Filled.Add, stringResource(Res.string.new_post)) { push(Destination.Compose) }
                    }
                }
            } else if (!nested && destination == Destination.Posts) {
                PageHeader(stringResource(Res.string.posts)) {
                    searchAction()
                    if (canWrite) {
                        Pill(
                            stringResource(Res.string.new_post),
                            modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                            filled = true,
                            leading = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        ) { push(Destination.Compose) }
                    }
                }
            } else if (!nested && destination == Destination.Comments) {
                PageHeader(stringResource(Res.string.comments_messages)) {
                    if (!messagesShown) searchAction()
                    CommentsMenu(
                        refreshLabel = stringResource(if (messagesShown) Res.string.refresh else Res.string.load_latest),
                        onRefresh = { refreshTick++ },
                        onSavedReplies = { push(Destination.SavedReplies) },
                    )
                }
            } else if (!nested && destination == Destination.Settings) {
                PageHeader(stringResource(Res.string.settings)) {
                    Pill(
                        stringResource(Res.string.sign_out),
                        modifier = Modifier.padding(end = 8.dp),
                        leading = {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    ) { signOutStage = 1 }
                }
            } else {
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
                            Destination.Ideas, Destination.Media,
                            Destination.Statistics, Destination.Automations, Destination.Links,
                            Destination.SavedReplies,
                            -> IconButton(onClick = { refreshTick++ }) {
                                Icon(Icons.Filled.Sync, contentDescription = stringResource(Res.string.refresh))
                            }
                            else -> Unit
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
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
                                icon = { NavIcon(item, root == item.destination, openComments) },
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
                            Destination.Home -> HomeScreen(content, openPost, canWrite) { push(Destination.Compose) }
                            Destination.Calendar -> CalendarScreen(
                                content, calendarView, openPost, refreshTick, canWrite, search,
                                onSearch = { search = it },
                                onCreate = { push(Destination.Compose) },
                            )
                            Destination.Posts -> PostsScreen(content, openPost, refreshTick, canWrite, search, { search = it }) {
                                push(Destination.Compose)
                            }
                            Destination.Comments -> {
                                val accounts by content.accounts.collectAsState()
                                val switch: @Composable () -> Unit = {
                                    SegmentedTabs(
                                        listOf(stringResource(Res.string.comments), stringResource(Res.string.messages)),
                                        selected = if (messagesShown) 1 else 0,
                                        modifier = Modifier.fillMaxWidth(),
                                        fill = true,
                                    ) { messagesShown = it == 1 }
                                }
                                if (messagesShown) {
                                    MessagesList(signedIn.inbox, accounts, refreshTick, switch) {
                                        push(Destination.Conversation, it)
                                    }
                                } else {
                                    CommentsScreen(
                                        content, { push(Destination.CommentDetail, it) }, refreshTick, switch,
                                        search, { search = it },
                                    )
                                }
                            }
                            Destination.Settings -> SettingsScreen(content, onConnectAccount = { openUrl(DASHBOARD_URL) }) {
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
                    if (!rail) BottomBar(root, openComments, ::openRoot)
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

/** Accounts are connected on the web; the API has no way to do it for the signed-in user. */
private const val DASHBOARD_URL = "https://publish.tebar.app"

/** The photo at the top of Home, which also opens the pages that have no place of their own. */
@Composable
private fun HomeMenu(content: ContentStateHolder, onStatistics: () -> Unit, onIdeas: () -> Unit, onMedia: () -> Unit) {
    val accounts by content.accounts.collectAsState()
    var open by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.account_menu)
    Box {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { open = true }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(20.dp))
            Avatar(accounts.firstNotNullOfOrNull { it.avatarUrl }, 34)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem({ Text(stringResource(Res.string.statistics)) }, { open = false; onStatistics() })
            DropdownMenuItem({ Text(stringResource(Res.string.ideas)) }, { open = false; onIdeas() })
            DropdownMenuItem({ Text(stringResource(Res.string.media_library)) }, { open = false; onMedia() })
        }
    }
}

@Composable
private fun CommentsMenu(refreshLabel: String, onRefresh: () -> Unit, onSavedReplies: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        HeaderIcon(Icons.Outlined.Tune, stringResource(Res.string.filters)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem({ Text(refreshLabel) }, { open = false; onRefresh() })
            DropdownMenuItem({ Text(stringResource(Res.string.saved_replies)) }, { open = false; onSavedReplies() })
        }
    }
}
