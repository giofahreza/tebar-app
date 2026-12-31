package us.qif.contentai.tebar.ui

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import us.qif.contentai.tebar.resources.*

internal val CardShape = RoundedCornerShape(14.dp)
internal val ControlShape = RoundedCornerShape(10.dp)

/** The bar at the top of the five main pages. */
@Composable
internal fun PageHeader(
    title: String,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .height(77.dp)
                .padding(start = 16.dp, top = 19.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.let {
                it()
                Box(Modifier.width(10.dp))
            }
            Text(
                title,
                modifier = Modifier.weight(1f),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun HeaderIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp), tint = Color(0xFFC5CDD8))
    }
}

/** A flat card with a thin edge, the mockup's only container. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(content = content)
    }
}

/** A thin-edged button or filter. Filled with the accent when [selected]. */
@Composable
internal fun Pill(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    filled: Boolean = false,
    round: Boolean = false,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val accent = selected || filled
    val shape = if (round) CircleShape else ControlShape
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (accent) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(1.dp, if (accent) Color.Transparent else MaterialTheme.colorScheme.outline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .height(33.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Text(
            label,
            fontSize = 13.sp,
            color = if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        trailing?.invoke()
    }
}

/** Two or more choices in one track. */
@Composable
internal fun SegmentedTabs(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = modifier.clip(ControlShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
    ) {
        labels.forEachIndexed { index, label ->
            Text(
                label,
                modifier = (if (fill) Modifier.weight(1f) else Modifier)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (index == selected) Color(0xFF48525F) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 3.dp),
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
                fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (index == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** The large centred message for a list with nothing in it. */
@Composable
internal fun BigEmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp), tint = Color(0xFFC5CDD8))
        }
        Text(title, modifier = Modifier.padding(top = 18.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        description?.let {
            Text(
                it,
                modifier = Modifier.padding(top = 8.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        below()
    }
}

@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    // Opening search is asking to type, so the keyboard comes up with it.
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).focusRequester(focus),
        placeholder = { Text(stringResource(Res.string.search_hint)) },
        singleLine = true,
        shape = ControlShape,
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.search_close))
            }
        },
    )
}

private fun platformColor(platform: String): Color = when (platform.lowercase()) {
    "linkedin" -> Color(0xFF2867B2)
    "tiktok" -> Color(0xFF000000)
    "instagram" -> Color(0xFFC13584)
    "facebook" -> Color(0xFF1877F2)
    "youtube" -> Color(0xFFD62D20)
    "threads" -> Color(0xFF101010)
    "pinterest" -> Color(0xFFBD081C)
    "bluesky" -> Color(0xFF0A7AFF)
    else -> Color(0xFF3C4754)
}

private fun platformLetters(platform: String): String = when (platform.lowercase()) {
    "linkedin" -> "in"
    "instagram" -> "ig"
    "facebook" -> "f"
    "threads" -> "@"
    "pinterest" -> "P"
    else -> platform.take(1).uppercase()
}

internal fun platformName(platform: String): String = when (platform.lowercase()) {
    "linkedin" -> "LinkedIn"
    "tiktok" -> "TikTok"
    "youtube" -> "YouTube"
    else -> platform.replaceFirstChar(Char::uppercase)
}

/** A small square badge for a network. */
@Composable
internal fun PlatformLogo(platform: String, size: Dp = 16.dp) {
    Box(
        Modifier.size(size).background(platformColor(platform), RoundedCornerShape(size / 5)),
        contentAlignment = Alignment.Center,
    ) {
        val icon = if (platform.lowercase() == "youtube") Icons.Filled.PlayArrow else null
        if (platform.lowercase() == "tiktok") {
            TikTokNote(size * 0.78f)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.75f), tint = Color.White)
        } else {
            Text(
                platformLetters(platform),
                color = Color.White,
                fontSize = (size.value * 0.68f).sp,
                lineHeight = (size.value * 0.76f).sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TikTokNote(size: Dp) {
    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 24f
        fun note(color: Color, shift: Float) {
            val path = Path().apply {
                moveTo((13f + shift) * unit, (3f + shift) * unit)
                lineTo((13f + shift) * unit, (16f + shift) * unit)
                cubicTo((13f + shift) * unit, (21.5f + shift) * unit, (5f + shift) * unit, (21.5f + shift) * unit, (5f + shift) * unit, (16f + shift) * unit)
                cubicTo((5f + shift) * unit, (12.5f + shift) * unit, (8f + shift) * unit, (11f + shift) * unit, (10.5f + shift) * unit, (11.8f + shift) * unit)
                moveTo((13f + shift) * unit, (3f + shift) * unit)
                cubicTo((13.5f + shift) * unit, (6.5f + shift) * unit, (16f + shift) * unit, (8.7f + shift) * unit, (19.5f + shift) * unit, (9f + shift) * unit)
            }
            drawPath(path, color, style = Stroke(width = 3.6f * unit))
        }
        note(Color(0xFF25F4EE), -0.9f)
        note(Color(0xFFFE2C55), 0.9f)
        note(Color.White, 0f)
    }
}

/** The calendar drawing shown when there are no recent posts. */
@Composable
internal fun CalendarIllustration(modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 174.dp, height = 148.dp)) {
        val unit = size.width / 160f
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Color, radius: Float) =
            drawRoundRect(color, at(x, y), Size(w * unit, h * unit), CornerRadius(radius * unit))
        fun diamond(x: Float, y: Float, r: Float, color: Color) {
            val path = Path().apply {
                moveTo(x * unit, (y - r) * unit)
                lineTo((x + r) * unit, y * unit)
                lineTo(x * unit, (y + r) * unit)
                lineTo((x - r) * unit, y * unit)
                close()
            }
            drawPath(path, color)
        }
        drawOval(Color(0xFF5F6874), at(16f, 52f), Size(64f * unit, 76f * unit))
        drawOval(Color(0xFF7C848F), at(78f, 38f), Size(68f * unit, 66f * unit))
        box(40f, 34f, 96f, 88f, Color(0xFFC9BBF3), 10f)
        box(34f, 28f, 96f, 88f, Color(0xFFF4F1FF), 10f)
        box(34f, 28f, 96f, 26f, Color(0xFFC7B6F7), 10f)
        box(34f, 44f, 96f, 10f, Color(0xFFC7B6F7), 0f)
        box(52f, 18f, 8f, 22f, Color(0xFFA48BE8), 4f)
        box(104f, 18f, 8f, 22f, Color(0xFFA48BE8), 4f)
        for (row in 0..2) for (column in 0..4) {
            if (row == 0 && column < 2) continue
            box(43f + column * 16.5f, 63f + row * 16f, 10f, 10f, Color(0xFFCFC3F5), 2f)
        }
        diamond(134f, 10f, 9f, Color(0xFF45C77A))
        diamond(150f, 32f, 4f, Color(0xFFE8A27B))
        diamond(17f, 66f, 6f, Color(0xFF9D8CF0))
    }
}

/** The controls above the comment and message lists: which list, which status, which account. */
@Composable
internal fun InboxFilters(
    tabs: @Composable () -> Unit,
    openLabel: String,
    done: Boolean,
    onDone: (Boolean) -> Unit,
    accounts: @Composable (Modifier) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            tabs()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                var open by remember { mutableStateOf(false) }
                val doneLabel = stringResource(Res.string.filter_done)
                Box {
                    Pill(
                        modifier = Modifier.height(36.dp),
                        label = stringResource(Res.string.status_filter, if (done) doneLabel else openLabel),
                        trailing = { Icon(Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    ) { open = true }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        DropdownMenuItem({ Text(openLabel) }, { open = false; onDone(false) })
                        DropdownMenuItem({ Text(doneLabel) }, { open = false; onDone(true) })
                    }
                }
                accounts(Modifier.weight(1f))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
