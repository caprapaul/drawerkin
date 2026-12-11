package com.paul.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Set on each member icon a [FolderCell] draws, whatever its look. */
internal const val FolderMemberIconTag = "folderMemberIcon"

/** Set on the icon area of a [FolderCell], by its look: [FolderIcon.Grid], [FolderIcon.Stacked], [FolderIcon.Item], and the glyph of one with no icons. */
internal fun folderLookTag(look: FolderLook): String = "folderLook" + look.name

/** What a [FolderCell]'s icon area draws. */
internal enum class FolderLook { Grid, Stacked, Item, Empty }

/** The mockup's 48 dp icon, which every size of [FolderCell]'s icon area scales from. */
private const val MockupIconDp = 48f

/** The hairline round a stacked icon and the badge so they separate (`--folder-edge`: black 18%, light and dark). */
private val FolderEdge = Color.Black.copy(alpha = 0.18f)

/** The tint of the 2x2 look's square on a wallpaper drawer (`--folder-tint` there: white 24%), and its ink. */
private val WallpaperTint = Color.White.copy(alpha = 0.24f)

/** The folder badge's disc and its glyph, `--size-badge` and `--size-badge-glyph`. */
private val BadgeSize = 20.dp
private val BadgeGlyphSize = 14.dp

/** How far the badge sits outside the icon's bottom-end corner (`.badge`: right and bottom -4). */
private val BadgeOutside = 4.dp

/** How much a folder grows while a dragged item held over it would drop into it (`--grow-scale`). */
private const val DropGrow = 1.12f

/** The plus badge of a folder a dragged item would drop into, and its glyph (`--size-plus`, `--size-plus-glyph`). */
private val PlusSize = 20.dp
private val PlusGlyphSize = 16.dp

/** How far the plus badge sits outside the icon's top-end corner (`.plus`: right and top -8). */
private val PlusOutside = 8.dp

/** The look [icon] draws among [items]: the 2x2 one for an [FolderIcon.Item] whose member isn't among them, the glyph while there are none. */
internal fun folderLookOf(icon: FolderIcon, items: List<GroupItem>): FolderLook = when {
    items.isEmpty() -> FolderLook.Empty
    icon is FolderIcon.Item && items.any { it.key == icon.key } -> FolderLook.Item
    icon == FolderIcon.Stacked -> FolderLook.Stacked
    else -> FolderLook.Grid
}

/**
 * Folder [box] as one app cell, laid out like an [AppCell]: its icon area [iconDp] square (look: [folderIcon] of
 * [settings]) over its name when [showLabels]. It shows [items] (the folder's apps and pinned shortcuts, see
 * [LauncherSettings.folderItems]): the first four in a 2x2 square, the first three stacked, or one member's icon with a
 * folder badge, and a folder glyph while it holds none. A tap calls [onOpen]; a long press opens the app box menu where
 * there are [LocalAppBoxActions]. Not [interactive] it only draws. [modifier] is the cell's, [iconModifier] the icon
 * area's. While [dropCue], a dragged item held over it would drop into it: the icon area grows by [DropGrow] with a
 * 2 dp `primary` ring [DropTileOutside] round it and a plus badge outside its top-end corner ([DropIntoCue]).
 */
@Composable
internal fun FolderCell(
    box: AppBox,
    items: List<GroupItem>,
    settings: LauncherSettings,
    iconDp: Int,
    showLabels: Boolean,
    themed: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    interactive: Boolean = true,
    onWallpaper: Boolean = LocalLabelShadow.current,
    dropCue: Boolean = false,
) {
    val look = folderLookOf(folderIcon(box, settings), items)
    val grow by animateFloatAsState(if (dropCue) DropGrow else 1f, label = "folderDropGrow")
    val actions = LocalAppBoxActions.current
    var menuOpen by remember { mutableStateOf(false) }
    val description = pluralStringResource(R.plurals.folder_cell_description, items.size, box.name, items.size)
    Box(modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .then(if (interactive) Modifier.combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true }) else Modifier)
                .semantics { contentDescription = description }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val grown = Modifier.graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
            Box(iconModifier.then(grown).size(iconDp.dp).testTag(folderLookTag(look))) {
                FolderIconArea(look, items, (folderIcon(box, settings) as? FolderIcon.Item)?.key, iconDp.dp, themed, onWallpaper)
            }
            if (showLabels) {
                Text(box.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = labelStyle())
            }
        }
        // Over the cell rather than in it, so its clip doesn't cut the badge.
        if (dropCue) DropIntoCue(look, iconDp.dp, grow)
        if (interactive && actions != null) {
            LauncherMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.testTag(AppBoxMenuTag)) {
                AppBoxMenuItems(box.id, actions) { menuOpen = false }
            }
        }
    }
}

/**
 * The icon area of a [FolderCell] drawn as [look] over [items], [size] square: the 2x2 square, the stacked icons, the
 * icon of the member [itemKey] with a folder badge, or the glyph of an empty folder. The settings page draws its look
 * tiles with it.
 */
@Composable
internal fun BoxScope.FolderIconArea(look: FolderLook, items: List<GroupItem>, itemKey: String?, size: Dp, themed: Boolean, onWallpaper: Boolean) {
    when (look) {
        FolderLook.Empty -> EmptyFolder(size, onWallpaper)
        FolderLook.Grid -> GridFolder(items.take(4), size, themed, onWallpaper)
        FolderLook.Stacked -> StackedFolder(items.take(3), size, themed)
        FolderLook.Item -> ItemFolder(items.first { it.key == itemKey }, size, themed)
    }
}

/**
 * Over a [FolderCell]'s [size] icon area, grown by [grow] as it is: a 2 dp `primary` ring [DropTileOutside] round it,
 * rounded as the [look]'s square is (round for the stacked and one-icon looks), and a `primary` plus badge
 * [PlusOutside] outside its top-end corner (the mockup's drop-into).
 */
@Composable
private fun BoxScope.DropIntoCue(look: FolderLook, size: Dp, grow: Float) {
    val ring = if (look == FolderLook.Grid || look == FolderLook.Empty) MaterialTheme.shapes.large else CircleShape
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = 8.dp)
            .size(size)
            .graphicsLayer {
                scaleX = grow
                scaleY = grow
            }
            .testTag(DropCueTag),
    ) {
        Box(Modifier.matchParentSize().requiredSize(size + DropTileOutside * 2).border(2.dp, MaterialTheme.colorScheme.primary, ring))
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(PlusOutside, -PlusOutside)
                .size(PlusSize)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, null, Modifier.size(PlusGlyphSize), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** The rounded square of the 2x2 look and the empty folder: `secondaryContainer`, white 24% on a wallpaper drawer. */
@Composable
private fun Modifier.folderSquare(onWallpaper: Boolean): Modifier =
    clip(MaterialTheme.shapes.medium).background(if (onWallpaper) WallpaperTint else MaterialTheme.colorScheme.secondaryContainer)

/** The folder glyph of a folder holding nothing: 24 at the mockup's 48, scaled with the icon size, in `onSecondaryContainer` (white on a wallpaper). */
@Composable
private fun BoxScope.EmptyFolder(size: Dp, onWallpaper: Boolean) {
    Box(Modifier.matchParentSize().folderSquare(onWallpaper), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_folder),
            null,
            Modifier.size((24 * size.value / MockupIconDp).dp),
            tint = if (onWallpaper) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/** The first of [items] (at most four) as 18 dp icons at the mockup's 48 dp, 4 dp apart and in from the square's edge, in reading order; slots past the items are empty. */
@Composable
private fun BoxScope.GridFolder(items: List<GroupItem>, size: Dp, themed: Boolean, onWallpaper: Boolean) {
    val scale = size.value / MockupIconDp
    val mini = (18 * scale).dp
    val gap = (4 * scale).dp
    Column(Modifier.matchParentSize().folderSquare(onWallpaper).padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in 0..1) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (column in 0..1) {
                    val item = items.getOrNull(row * 2 + column)
                    if (item != null) MemberIcon(item, mini, themed) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

/**
 * The first of [items] (at most three) stacked: the first in front at the bottom centre, the second and third behind
 * it moved 10 dp sideways (at the mockup's 48 dp) and tilted 14 degrees outward, 4 dp from the top, 36 dp each.
 */
@Composable
private fun BoxScope.StackedFolder(items: List<GroupItem>, size: Dp, themed: Boolean) {
    val scale = size.value / MockupIconDp
    val fan = (36 * scale).dp
    val shift = (10 * scale).dp
    val lift = (4 * scale).dp
    val centre = (size - fan) / 2
    // Back to front, so the first draws last.
    for (i in items.indices.reversed()) {
        val position = when (i) {
            0 -> Modifier.offset(centre, size - fan)
            1 -> Modifier.offset(centre + shift, lift).rotate(FAN_ANGLE)
            else -> Modifier.offset(centre - shift, lift).rotate(-FAN_ANGLE)
        }
        Box(position) {
            MemberIcon(items[i], fan, themed)
            Box(Modifier.matchParentSize().border(1.dp, FolderEdge, CircleShape))
        }
    }
}

/** How far the stacked look tilts the two icons behind the first, in degrees (`--fan-angle`). */
private const val FAN_ANGLE = 14f

/** [item]'s icon over the whole area with a folder badge outside its bottom-end corner. */
@Composable
private fun BoxScope.ItemFolder(item: GroupItem, size: Dp, themed: Boolean) {
    MemberIcon(item, size, themed)
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .offset(BadgeOutside, BadgeOutside)
            .size(BadgeSize)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .border(1.dp, FolderEdge, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(BadgeGlyphSize), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** [item]'s icon [size] square: an app's through [rememberAppIcon], a shortcut's from [LocalShortcutSystem]; a gap until it has loaded. */
@Composable
internal fun MemberIcon(item: GroupItem, size: Dp, themed: Boolean) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val icon: ImageBitmap? = when (item) {
        is GroupItem.App -> rememberAppIcon(item.entry.packageName, item.entry.className, px, themed, item.entry.profile)?.asImageBitmap()
        is GroupItem.Shortcut -> rememberShortcutIcon(item.shortcut, px, themed)
    }
    val modifier = Modifier.size(size).testTag(FolderMemberIconTag)
    if (icon != null) Image(icon, null, modifier.semantics { this[IconDrawnKey] = true }) else Spacer(modifier)
}

/** [shortcut]'s icon, loaded by [LocalShortcutSystem] off the main thread as [ShortcutCell] loads it, null until then and without a system. */
@Composable
private fun rememberShortcutIcon(shortcut: Section.Shortcut, px: Int, themed: Boolean): ImageBitmap? {
    val system = LocalShortcutSystem.current
    val version = AppIconVersions[shortcut.packageName]
    val shortcutVersion = LocalShortcutVersion.current
    val look by produceState<ShortcutLook?>(null, system, shortcut.key, version, shortcutVersion, px, themed) {
        value = system?.let { withContext(Dispatchers.IO) { it.load(shortcut, px, themed) } }
    }
    return look?.icon
}
