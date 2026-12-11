package com.paul.launcher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paul.launcher.ui.theme.groupShape

private val SWATCHES = listOf(
    0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF303030.toInt(), 0xFF1E88E5.toInt(),
    0xFF43A047.toInt(), 0xFFE53935.toInt(), 0xFF8E24AA.toInt(), 0xFFFB8C00.toInt(),
)

/** The alpha of a disabled control, Material's 38%. */
private const val DISABLED_ALPHA = 0.38f

/** The middle column of the gesture pad, against 1 for each side, as in the mockup. */
private const val PAD_MIDDLE = 1.15f

/** From this font scale the gesture pad stops being a cross and its pickers stack, as in the 200% mockup. */
private const val STACKED_FONT_SCALE = 1.5f

/** How many pinned apps the item row shows as icons before "+N". */
private const val PINNED_ICONS = 4

/** The size of a pinned app's icon in the item row. */
private val PINNED_ICON = 24.dp

/**
 * The page for one drawer: name, gestures, background, items, and the buttons to edit its layout and delete it (not
 * for Home). Stateless: every change goes out through [onSettingsChange]. [onEditLayout] gets the drawer's id and
 * its button is hidden while it is null.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawerEditor(
    settings: LauncherSettings,
    drawerId: String,
    onSettingsChange: (LauncherSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onEditLayout: ((String) -> Unit)? = null,
    installed: Set<String>? = null,
    hasWorkProfile: Boolean = false,
    apps: List<AppEntry> = emptyList(),
    hasPrivateSpace: Boolean = false,
    onOpenPage: (String) -> Unit = {},
) {
    val drawer = settings.drawers.firstOrNull { it.id == drawerId }
    if (drawer == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val isHome = drawerId == HOME_ID
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var pickingBox by rememberSaveable { mutableStateOf(false) }
    var name by remember(drawerId) { mutableStateOf(drawer.name) }
    val screen = currentScreenDp()
    val context = LocalContext.current

    // A widget the add flow finishes goes into its drawer through PlaceAddedWidgets, in LauncherContent.
    if (picking) {
        AddWidgetPicker(
            drawerId,
            settings,
            onDone = { picking = false },
            modifier = modifier,
            onBoxSettings = { picking = false; onOpenPage(boxPage(it.id)) },
            onPickSection = { section ->
                val next = when (section) {
                    Section.Search -> settings.addSection(drawerId, section, settings.gridSizeOf(drawerId, screen).first, SEARCH_MIN_UNITS, screen, installed)
                    is Section.AppBox -> settings.appBox(section.boxId)?.let { box ->
                        settings.placeAppBox(drawerId, box.id, screen, installed, apps)
                    } ?: settings
                    else -> settings
                }
                if (next != null) onSettingsChange(next) else showNoRoom(context, drawer.name)
            },
        )
        return
    }

    SettingsPage(drawer.name, onBack, modifier, titleExtra = if (isHome) ({ HomeIcon() }) else null) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                onSettingsChange(settings.renameDrawer(drawerId, it))
            },
            label = { Text(stringResource(R.string.drawer_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        GesturePad(settings, drawer, apps, onSettingsChange)
        if (drawer.items.any { it.section == Section.Search }) SearchTapPicker(settings, drawer, onSettingsChange)
        if (!isReachable(settings, drawerId)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.drawer_not_reachable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionTitle(stringResource(R.string.drawer_background))
        BackgroundTiles(drawer.background) { onSettingsChange(settings.setBackground(drawerId, it)) }
        SwatchRow(drawer.background) { onSettingsChange(settings.setBackground(drawerId, DrawerBackground.Solid(it))) }

        SectionTitle(stringResource(R.string.drawer_grid))
        GridSettings(drawer.grid) { onSettingsChange(settings.setGrid(drawerId, it, screen)) }

        SectionTitle(stringResource(R.string.drawer_items))
        ItemList(settings, drawerId, onEditLayout, onSettingsChange, onOpenPage)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.items_add),
                Modifier.align(Alignment.CenterVertically),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AddChip(sectionLabel(Section.Search, settings), enabled = drawer.items.none { it.section == Section.Search }) {
                val next = settings.addSection(drawerId, Section.Search, settings.gridSizeOf(drawerId, screen).first, SEARCH_MIN_UNITS, screen, installed)
                if (next != null) onSettingsChange(next) else showNoRoom(context, drawer.name)
            }
            // Opens the undocked boxes this drawer doesn't hold yet.
            AddChip(stringResource(R.string.section_add_app_box), enabled = true) { pickingBox = true }
            // Widgets may repeat, so this one is never disabled.
            AddChip(stringResource(R.string.section_add_widget), enabled = true) { picking = true }
        }

        if (!isHome) {
            TextButton(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Filled.Delete, null, Modifier.size(18.dp))
                Text(stringResource(R.string.drawer_delete), Modifier.padding(start = 8.dp))
            }
        }
        if (isHome) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.home_cannot_delete),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (pickingBox) {
        val boxes = placeableBoxes(settings, drawerId)
        AppBoxPicker(
            boxes,
            settings.folderGroups(hasWorkProfile, hasPrivateSpace),
            onPick = { box ->
                pickingBox = false
                val next = settings.placeAppBox(drawerId, box.id, screen, installed, apps)
                if (next != null) onSettingsChange(next) else showNoRoom(context, drawer.name)
            },
            onSettings = { box ->
                pickingBox = false
                onOpenPage(boxPage(box.id))
            },
            onCreate = { name, kind ->
                val added = settings.addBoxOfKind(name, kind)
                if (added != settings) {
                    val box = added.appBoxes.last()
                    pickingBox = false
                    val next = added.placeAppBox(drawerId, box.id, screen, installed, apps)
                    if (next != null) onSettingsChange(next) else {
                        onSettingsChange(added)
                        showNoRoom(context, drawer.name)
                    }
                    onOpenPage(boxPage(box.id))
                }
            },
            onDismiss = { pickingBox = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.drawer_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onSettingsChange(settings.removeDrawer(drawerId))
                }) { Text(stringResource(R.string.drawer_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.drawer_delete_cancel)) }
            },
        )
    }
}

// ---- Gestures ----

/** The row of gestures the pad edits: [up], [left], [right], [down] are the four directions. */
private enum class GestureMode(val label: Int, val caption: Int, val up: Gesture, val down: Gesture, val left: Gesture, val right: Gesture) {
    One(R.string.gesture_mode_one, R.string.gesture_pad_caption, Gesture.SwipeUp, Gesture.SwipeDown, Gesture.SwipeLeft, Gesture.SwipeRight),
    Two(R.string.gesture_mode_two, R.string.gesture_pad_caption_two, Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight),
    Twice(R.string.gesture_mode_twice, R.string.gesture_pad_caption_twice, Gesture.SwipeTwiceUp, Gesture.SwipeTwiceDown, Gesture.SwipeTwiceLeft, Gesture.SwipeTwiceRight),
}

/**
 * A row of One finger / Two fingers / Swipe twice over the pad, "Swipe on X to go to" and, per direction of that row,
 * what that swipe on [drawer] does: open any other drawer, run an action, or nothing; and under the pad, what
 * pinching in or out and a double-tap on an empty spot do. The row drops Material's checkmark so the labels fit.
 */
@Composable
private fun GesturePad(settings: LauncherSettings, drawer: DrawerConfig, apps: List<AppEntry>, onSettingsChange: (LauncherSettings) -> Unit) {
    SectionTitle(stringResource(R.string.drawer_gestures))
    var mode by remember { mutableStateOf(GestureMode.One) }
    val others = settings.drawers.filter { it.id != drawer.id }
    val stacked = LocalDensity.current.fontScale >= STACKED_FONT_SCALE
    @Composable
    fun Picker(g: Gesture, modifier: Modifier) {
        GesturePicker(
            g, drawer.gestures[g], drawer.actions[g], others, apps, settings.themedIcons, modifier,
            usedBy = if (drawer.canUse(g)) null else g.slide,
            onPick = { onSettingsChange(settings.setGesture(drawer.id, g, it)) },
            onNothing = { onSettingsChange(settings.setGesture(drawer.id, g, null).setGestureAction(drawer.id, g, null)) },
            onAction = { onSettingsChange(settings.setGestureAction(drawer.id, g, it)) },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            GestureMode.entries.forEachIndexed { i, m ->
                val set = listOf(m.up, m.down, m.left, m.right).any { it in drawer.gestures || it in drawer.actions }
                SegmentedButton(mode == m, { mode = m }, SegmentedButtonDefaults.itemShape(i, GestureMode.entries.size), icon = {}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(m.label))
                        if (set) {
                            val description = stringResource(R.string.gesture_mode_set)
                            Box(
                                Modifier.padding(start = 4.dp).size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                                    .semantics { contentDescription = description },
                            )
                        }
                    }
                }
            }
        }
        val caption = @Composable { modifier: Modifier ->
            Text(
                stringResource(mode.caption, drawer.name),
                modifier,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The drawer itself, as big as the pickers around it.
        val tile = @Composable { modifier: Modifier ->
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = modifier.semantics(mergeDescendants = true) {},
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (drawer.id == HOME_ID) Icon(Icons.Filled.Home, null, Modifier.size(20.dp))
                    else Icon(painterResource(R.drawable.ic_drawer), null, Modifier.size(20.dp))
                    Text(drawer.name, style = MaterialTheme.typography.titleSmall, maxLines = if (stacked) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (stacked) {
            // At a large font the cross would squeeze the pickers: every one takes a full-width row.
            caption(Modifier.fillMaxWidth())
            Picker(mode.up, Modifier.fillMaxWidth())
            Picker(mode.left, Modifier.fillMaxWidth())
            tile(Modifier.fillMaxWidth().heightIn(min = 56.dp))
            Picker(mode.right, Modifier.fillMaxWidth())
            Picker(mode.down, Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                caption(Modifier.weight(1f))
                Picker(mode.up, Modifier.weight(PAD_MIDDLE))
                Spacer(Modifier.weight(1f))
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker(mode.left, Modifier.weight(1f))
                tile(Modifier.weight(PAD_MIDDLE).fillMaxHeight())
                Picker(mode.right, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.weight(1f))
                Picker(mode.down, Modifier.weight(PAD_MIDDLE))
                Spacer(Modifier.weight(1f))
            }
        }
        if (stacked) {
            Picker(Gesture.PinchIn, Modifier.fillMaxWidth())
            Picker(Gesture.PinchOut, Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Picker(Gesture.PinchIn, Modifier.weight(1f))
                Picker(Gesture.PinchOut, Modifier.weight(1f))
            }
        }
        Text(
            stringResource(R.string.pinch_caption, drawer.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val doubleTapDescription = stringResource(R.string.double_tap)
        PickerBox(
            Modifier.fillMaxWidth(),
            doubleTapDescription,
            filled = drawer.doubleTap != null,
            header = { Icon(painterResource(R.drawable.ic_double_tap), null, Modifier.size(18.dp)) },
            label = doubleTapDescription,
            value = drawer.doubleTap?.let { actionName(it, apps) } ?: stringResource(R.string.gesture_nothing),
            apps = apps,
            themed = settings.themedIcons,
            current = drawer.doubleTap,
            drawers = emptyList(),
            targetId = null,
            onPickDrawer = {},
            onNothing = { onSettingsChange(settings.setDoubleTap(drawer.id, null)) },
            onAction = { onSettingsChange(settings.setDoubleTap(drawer.id, it)) },
        )
        Text(
            stringResource(R.string.double_tap_caption, drawer.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * What tapping the search pill of [drawer] does: stay here, or open another drawer that holds Search. A saved target
 * that no longer holds Search still shows as the current choice and in the menu.
 */
@Composable
private fun SearchTapPicker(settings: LauncherSettings, drawer: DrawerConfig, onSettingsChange: (LauncherSettings) -> Unit) {
    val targets = settings.drawers.filter { d -> d.id != drawer.id && (d.id == drawer.searchTap || d.items.any { it.section == Section.Search }) }
    val target = targets.firstOrNull { it.id == drawer.searchTap }
    val label = stringResource(R.string.search_tap)
    val value = target?.let { stringResource(R.string.search_tap_open, it.name) } ?: stringResource(R.string.search_tap_stay)
    val description = stringResource(R.string.picker_description, label, value)
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            onClick = { open = true },
            shape = MaterialTheme.shapes.large,
            color = if (target != null) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            border = if (target != null) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        ) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                    Text(label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.Filled.ArrowDropDown, null)
                }
                Text(
                    value,
                    Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                )
            }
        }
        LauncherMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_tap_stay)) },
                trailingIcon = { if (target == null) Icon(Icons.Filled.Check, null) },
                onClick = {
                    open = false
                    onSettingsChange(settings.setSearchTap(drawer.id, null))
                },
            )
            targets.forEach { d ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_tap_open, d.name)) },
                    leadingIcon = {
                        if (d.id == HOME_ID) Icon(Icons.Filled.Home, null) else Icon(painterResource(R.drawable.ic_drawer), null)
                    },
                    trailingIcon = { if (d.id == drawer.searchTap) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        open = false
                        onSettingsChange(settings.setSearchTap(drawer.id, d.id))
                    },
                )
            }
        }
    }
}

/** The name of what [action] does: "Notifications", "Quick settings", or the app's label (or "App not installed"). */
@Composable
internal fun actionName(action: GestureAction, apps: List<AppEntry>): String = when (action) {
    GestureAction.Notifications -> stringResource(R.string.gesture_notifications)
    GestureAction.QuickSettings -> stringResource(R.string.gesture_quick_settings)
    is GestureAction.OpenApp -> apps.firstOrNull { it.key == action.key }?.label ?: stringResource(R.string.gesture_app_missing)
}

/** One swipe direction showing what it does, with a menu of [others], "Nothing" and the actions. */
@Composable
private fun GesturePicker(
    gesture: Gesture,
    targetId: String?,
    action: GestureAction?,
    others: List<DrawerConfig>,
    apps: List<AppEntry>,
    themed: Boolean,
    modifier: Modifier,
    usedBy: Gesture? = null,
    onPick: (String) -> Unit,
    onNothing: () -> Unit,
    onAction: (GestureAction) -> Unit,
) {
    val target = others.firstOrNull { it.id == targetId }
    val label = gestureLabel(gesture)
    val direction = label.lowercase()
    PickerBox(
        modifier,
        gestureDescription(gesture, direction),
        filled = usedBy == null && (target != null || action != null),
        enabled = usedBy == null,
        header = { GestureArrow(gesture) },
        label = label,
        value = if (usedBy != null) stringResource(R.string.gesture_used_by, gestureLabel(usedBy).lowercase())
        else target?.name ?: action?.let { actionName(it, apps) } ?: stringResource(R.string.gesture_nothing),
        apps = apps,
        themed = themed,
        current = action,
        drawers = others,
        targetId = targetId,
        onPickDrawer = onPick,
        onNothing = onNothing,
        onAction = onAction,
    )
}

/**
 * The filled (or outlined, while it does nothing) picker of the gesture pad: [header] and [label] over [value], and a
 * menu of "Nothing", [drawers], and Notifications, Quick settings and an app chooser, with a check on the current choice.
 * "Nothing" calls [onNothing].
 */
@Composable
private fun PickerBox(
    modifier: Modifier,
    description: String,
    filled: Boolean,
    enabled: Boolean = true,
    header: @Composable () -> Unit,
    label: String,
    value: String,
    apps: List<AppEntry>,
    themed: Boolean,
    current: GestureAction?,
    drawers: List<DrawerConfig>,
    targetId: String?,
    onPickDrawer: (String) -> Unit,
    onNothing: () -> Unit,
    onAction: (GestureAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val pickerDescription = stringResource(R.string.picker_description, description, value)
    Box(modifier) {
        Surface(
            onClick = { open = true },
            enabled = enabled,
            shape = MaterialTheme.shapes.large,
            color = if (filled) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            border = if (filled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { contentDescription = pickerDescription },
        ) {
            Column(Modifier.alpha(if (enabled) 1f else DISABLED_ALPHA).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    header()
                    Text(label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.Filled.ArrowDropDown, null)
                }
                Text(value, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        LauncherMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.gesture_nothing)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_block), null) },
                trailingIcon = { if (!filled) Icon(Icons.Filled.Check, null) },
                onClick = {
                    open = false
                    onNothing()
                },
            )
            drawers.forEach { d ->
                DropdownMenuItem(
                    text = { Text(d.name) },
                    leadingIcon = {
                        if (d.id == HOME_ID) Icon(Icons.Filled.Home, null) else Icon(painterResource(R.drawable.ic_drawer), null)
                    },
                    trailingIcon = { if (d.id == targetId) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        open = false
                        onPickDrawer(d.id)
                    },
                )
            }
            if (drawers.isNotEmpty()) HorizontalDivider()
            listOf(
                GestureAction.Notifications to R.drawable.ic_notifications,
                GestureAction.QuickSettings to R.drawable.ic_quick_settings,
            ).forEach { (a, icon) ->
                DropdownMenuItem(
                    text = { Text(actionName(a, apps)) },
                    leadingIcon = { Icon(painterResource(icon), null) },
                    trailingIcon = { if (current == a) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        open = false
                        onAction(a)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.gesture_open_app)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_apps), null) },
                trailingIcon = { if (current is GestureAction.OpenApp) Icon(Icons.Filled.Check, null) },
                onClick = {
                    open = false
                    choosing = true
                },
            )
        }
    }
    if (choosing) {
        AppChooser(apps, themed, onPick = {
            choosing = false
            onAction(GestureAction.OpenApp(it.key))
        }, onDismiss = { choosing = false })
    }
}

/** "Open an app": a search field over the installed [apps] to pick one from, and Cancel. */
@Composable
private fun AppChooser(apps: List<AppEntry>, themed: Boolean, onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) { filterApps(visibleApps(apps, context.packageName, MainActivity::class.java.name), query) }
    val sizePx = with(LocalDensity.current) { 40.dp.roundToPx() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_chooser_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Fixed to the dialog's text slot width: a fill-width field inside a dialog never goes idle under Robolectric.
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.app_chooser_search)) },
                    singleLine = true,
                    modifier = Modifier.width(232.dp),
                )
                LazyColumn(Modifier.width(232.dp).heightIn(max = 320.dp)) {
                    items(shown, key = { it.key }) { app ->
                        val icon = rememberAppIcon(app.packageName, app.className, sizePx, themed, app.profile)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onPick(app) },
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                                if (icon != null) Image(icon.asImageBitmap(), null, Modifier.matchParentSize())
                            }
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_chooser_cancel)) } },
    )
}

@Composable
internal fun gestureLabel(g: Gesture): String = stringResource(
    when (g) {
        Gesture.SwipeUp, Gesture.TwoFingerUp, Gesture.SwipeTwiceUp -> R.string.gesture_up
        Gesture.SwipeDown, Gesture.TwoFingerDown, Gesture.SwipeTwiceDown -> R.string.gesture_down
        Gesture.SwipeLeft, Gesture.TwoFingerLeft, Gesture.SwipeTwiceLeft -> R.string.gesture_left
        Gesture.SwipeRight, Gesture.TwoFingerRight, Gesture.SwipeTwiceRight -> R.string.gesture_right
        Gesture.PinchIn -> R.string.gesture_pinch_in
        Gesture.PinchOut -> R.string.gesture_pinch_out
    },
)

/** What a picker of [g] is called to accessibility: "Swipe up", "Swipe up with two fingers", "Swipe up twice", "Pinch in". */
@Composable
private fun gestureDescription(g: Gesture, direction: String): String = when (g) {
    Gesture.PinchIn, Gesture.PinchOut -> gestureLabel(g)
    Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight ->
        stringResource(R.string.gesture_picker_description_two, direction)
    Gesture.SwipeTwiceUp, Gesture.SwipeTwiceDown, Gesture.SwipeTwiceLeft, Gesture.SwipeTwiceRight ->
        stringResource(R.string.gesture_picker_description_twice, direction)
    else -> stringResource(R.string.gesture_picker_description, direction)
}

// ---- Background ----

@Composable
private fun BackgroundTiles(background: DrawerBackground, onPick: (DrawerBackground) -> Unit) {
    val tiles = listOf(
        Triple(DrawerBackground.Theme, R.string.background_theme, false),
        Triple(DrawerBackground.Wallpaper, R.string.background_wallpaper, false),
        Triple(DrawerBackground.DimmedWallpaper, R.string.background_tile_dimmed, false),
        Triple(DrawerBackground.Solid(SWATCHES[2]), R.string.background_colour, true),
    )
    // At a large font the labels no longer fit four across: the tiles go 2 by 2.
    val perRow = if (LocalDensity.current.fontScale >= STACKED_FONT_SCALE) 2 else tiles.size
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { tiles.chunked(perRow).forEach { rowTiles ->
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rowTiles.forEach { (value, label, patchwork) ->
            val selected = if (value is DrawerBackground.Solid) background is DrawerBackground.Solid else background == value
            Column(
                Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton) {
                    // Keep the colour that is already picked.
                    if (!selected) onPick(value)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.1f)) {
                    BackgroundTile(if (patchwork) DrawerBackground.Wallpaper else value, patchwork, Modifier.fillMaxWidth().aspectRatio(1.1f))
                    if (selected) {
                        Box(
                            Modifier.matchParentSize()
                                .border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large),
                        )
                        Box(
                            Modifier.align(Alignment.BottomEnd).padding(8.dp).size(24.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    } }
}

/** The colours to pick from, under "Pick colour"; muted at 0.38 and not clickable unless the background is Colour. */
@Composable
private fun SwatchRow(background: DrawerBackground, onPick: (Int) -> Unit) {
    val enabled = background is DrawerBackground.Solid
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA)) {
        Text(
            stringResource(R.string.background_pick_colour),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 8 targets of 48 dp are 384 dp: the row bleeds 8 dp past the page margins to fit a 400 dp screen, and wraps below that.
        FlowRow(
            Modifier.bleed(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SWATCHES.forEach { argb ->
                Swatch(argb, (background as? DrawerBackground.Solid)?.argb == argb, enabled) { onPick(argb) }
            }
        }
    }
}

/** Fills the width of its parent plus [by] dp on each side, so it reaches past the page margins. */
private fun Modifier.bleed(by: androidx.compose.ui.unit.Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val width = constraints.maxWidth + 2 * extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** A 32 dp colour circle in a 48 dp target. */
@Composable
private fun Swatch(argb: Int, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val hex = "#%06X".format(argb and 0xFFFFFF)
    val description = stringResource(R.string.swatch_description, hex)
    val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(32.dp)
                .background(Color(argb), CircleShape)
                .border(if (selected) 3.dp else 1.dp, ring, CircleShape),
        )
    }
}

// ---- Items ----

/** What the items list shows: one item of the drawer, or all its pinned apps as one row; [fits] is false when the grid has no room for it. */
private sealed interface Item {
    /** Item [index] of the drawer's items, [item] as the drawer shows it (as saved when it doesn't fit). */
    data class One(val index: Int, val item: GridItem, val fits: Boolean) : Item

    data class Pinned(val keys: List<String>, val fits: Boolean) : Item
}

/**
 * The drawer's items on its grid, [columns] by [rows]: [placed] says where each shows.
 */
private class ItemLayout(val items: List<GridItem>, val columns: Int, val rows: Int) {
    /** Where each item shows, as the drawer works it out: in reading order of the saved cells, each result at its item's index. */
    val placed = resolvedInReadingOrder(items, columns, rows)

    /** The rows of the list: the shown items in reading order of their cells, the pinned apps as one row where the first sits, then those that don't fit. */
    val list: List<Item> = run {
        val shown = items.indices.filter { placed[it] != null }
            .sortedWith(compareBy({ placed[it]!!.row }, { placed[it]!!.column }))
        val hidden = items.indices.filter { placed[it] == null }
        val pinned = (shown + hidden).mapNotNull { (items[it].section as? Section.App)?.key }
        (shown.map { it to true } + hidden.map { it to false }).mapNotNull { (i, fits) ->
            when (val section = items[i].section) {
                is Section.App -> Item.Pinned(pinned, fits).takeIf { section.key == pinned.first() }
                else -> Item.One(i, placed[i] ?: items[i], fits)
            }
        }
    }
}

/** Whether a swipe can open [drawerId]: Home always, any other drawer when another drawer's gesture targets it. */
internal fun isReachable(settings: LauncherSettings, drawerId: String): Boolean =
    drawerId == HOME_ID || settings.drawers.any { other -> other.id != drawerId && drawerId in other.gestures.values }

/** The Edit layout row (when [onEditLayout] is given) and the items as one group of rows in the order the drawer shows them, each with its remove button (not the pinned apps'). */
@Composable
private fun ItemList(
    settings: LauncherSettings,
    drawerId: String,
    onEditLayout: ((String) -> Unit)?,
    onSettingsChange: (LauncherSettings) -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val drawer = settings.drawers.first { it.id == drawerId }
    val screen = currentScreenDp()
    val searchEngine = drawer.search.engineLabel()
    val (columns, rows) = settings.gridSizeOf(drawerId, screen)
    val layout = remember(drawer.items, columns, rows) { ItemLayout(drawer.items, columns, rows) }
    val offset = if (onEditLayout != null) 1 else 0
    val count = layout.list.size + offset
    SettingsGroup {
        if (onEditLayout != null) {
            SettingsRow(
                headline = stringResource(R.string.edit_layout),
                supporting = stringResource(R.string.edit_layout_hint),
                leading = { Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                shape = groupShape(0, count),
                onClick = { onEditLayout(drawerId) },
            )
        }
        layout.list.forEachIndexed { k, item ->
            ItemRow(
                settings, item,
                searchEngine = searchEngine,
                shape = groupShape(k + offset, count),
                onRemove = { if (item is Item.One) onSettingsChange(settings.removeSection(drawerId, item.index)) },
                onOpen = when (val section = (item as? Item.One)?.item?.section) {
                    is Section.AppBox -> ({ onOpenPage(boxPage(section.boxId)) })
                    Section.Search -> ({ onOpenPage(searchPage(drawerId)) })
                    else -> null
                },
            )
        }
    }
}

@Composable
private fun ItemRow(
    settings: LauncherSettings,
    item: Item,
    searchEngine: String,
    shape: Shape,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    val section = (item as? Item.One)?.item?.section
    val label = (item as? Item.Pinned)?.let { stringResource(R.string.section_pinned_apps, it.keys.size) } ?: sectionLabel(section!!, settings)
    val remove = stringResource(R.string.section_remove, label)
    val fits = when (item) {
        is Item.One -> item.fits
        is Item.Pinned -> item.fits
    }
    val icon = when (section) {
        null -> painterResource(R.drawable.ic_pin)
        Section.Search, Section.SearchWith, Section.QuickResults -> rememberVectorPainter(Icons.Filled.Search)
        is Section.AppBox -> painterResource(R.drawable.ic_apps)
        is Section.Widget -> painterResource(R.drawable.ic_widgets)
        is Section.App, is Section.Shortcut -> painterResource(R.drawable.ic_pin)
    }
    val supporting = when {
        item is Item.Pinned -> stringResource(R.string.pinned_apps_hint)
        section is Section.Shortcut -> stringResource(R.string.section_shortcut)
        !fits -> stringResource(R.string.item_does_not_fit)
        section == Section.Search -> searchEngine
        else -> null
    }
    val extra: (@Composable () -> Unit)? = when {
        item is Item.Pinned -> ({ PinnedContent(settings, item.keys) })
        else -> null
    }
    val removeButton = @Composable {
        // 40 dp wide in the layout keeps a one-line row at 56 dp; the touch target stays 48 dp.
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp).semantics { contentDescription = remove }) {
            Icon(Icons.Filled.Close, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // Pinned apps are unpinned app by app, from the apps' own menu.
    val removable = item is Item.One
    // A row with extra content hides its list item's semantics, which would hide a trailing button from the
    // accessibility tree: its button sits over the row's end instead, where the trailing slot is.
    val overlay = removable && extra != null
    val open = stringResource(R.string.app_boxes_open, label)
    Box {
        SettingsRow(
            headline = label,
            modifier = if (onOpen != null) Modifier.semantics { contentDescription = open } else Modifier,
            onClick = onOpen,
            supporting = supporting,
            leading = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailing = if (removable && !overlay) removeButton else if (overlay) ({ Spacer(Modifier.size(40.dp)) }) else null,
            shape = shape,
            extra = extra,
        )
        if (overlay) Box(Modifier.align(Alignment.TopEnd).padding(top = if (supporting != null) 16.dp else 8.dp, end = 16.dp)) { removeButton() }
    }
}

/** The first pinned apps' icons overlapping, and "+N" for the rest. */
@Composable
private fun PinnedContent(settings: LauncherSettings, keys: List<String>) {
    val ring = MaterialTheme.colorScheme.surfaceContainer
    Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
        val sizePx = with(LocalDensity.current) { PINNED_ICON.roundToPx() }
        keys.take(PINNED_ICONS).forEach { key ->
            val app = parseAppKey(key)
            val icon = rememberAppIcon(app.packageName, app.className, sizePx, settings.themedIcons, app.profile)
            Box(Modifier.border(2.dp, ring, CircleShape).padding(2.dp).size(PINNED_ICON).clip(CircleShape)) {
                if (icon != null) Image(icon.asImageBitmap(), null, Modifier.matchParentSize())
                else ThemedIconPlaceholder(PINNED_ICON)
            }
        }
        if (keys.size > PINNED_ICONS) {
            Box(
                Modifier.border(2.dp, ring, CircleShape).padding(2.dp).size(PINNED_ICON)
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+${keys.size - PINNED_ICONS}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** The boxes [drawerId] can take: undocked ones it doesn't hold yet. */
internal fun placeableBoxes(settings: LauncherSettings, drawerId: String): List<AppBox> {
    val held = settings.drawers.firstOrNull { it.id == drawerId }?.items.orEmpty().map { it.section }.toSet()
    return settings.appBoxes.filter { it.dock == null && Section.AppBox(it.id) !in held }
}

/**
 * A dialog listing [boxes] by name and kind; picking one calls [onPick], its settings button [onSettings]. The last
 * row, "New app box", asks for a name and kind and calls [onCreate].
 */
@Composable
private fun AppBoxPicker(
    boxes: List<AppBox>,
    groups: List<AppGroup>,
    onPick: (AppBox) -> Unit,
    onSettings: (AppBox) -> Unit,
    onCreate: (String, AppBoxKind) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) {
        NewBoxDialog(groups = groups, onCreate = onCreate, onDismiss = { naming = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_box_pick_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (boxes.isEmpty()) Text(stringResource(R.string.app_box_pick_none))
                for (box in boxes) {
                    val description = stringResource(R.string.app_box_pick_settings, box.name)
                    SettingsRow(
                        headline = box.name,
                        supporting = stringResource(
                            when (box.kind) {
                                is AppBoxKind.List -> R.string.app_box_kind_list
                                is AppBoxKind.FreeGrid -> R.string.app_box_kind_free_grid
                                is AppBoxKind.Folder -> R.string.app_box_kind_folder
                            },
                        ),
                        trailing = {
                            IconButton(onClick = { onSettings(box) }, modifier = Modifier.size(40.dp).semantics { contentDescription = description }) {
                                Icon(Icons.Filled.Settings, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        onClick = { onPick(box) },
                    )
                }
                SettingsRow(
                    headline = stringResource(R.string.app_boxes_new),
                    leading = { Icon(Icons.Filled.Add, null) },
                    shape = MaterialTheme.shapes.medium,
                    onClick = { naming = true },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.drawer_delete_cancel)) } },
    )
}

@Composable
private fun AddChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.items_add_description, label)
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) },
        modifier = Modifier.semantics { contentDescription = description },
    )
}

/** What [s] is called: a box by its name in [settings] ("All apps" for an unknown one). */
@Composable
internal fun sectionLabel(s: Section, settings: LauncherSettings): String = when (s) {
    Section.Search -> stringResource(R.string.section_search)
    is Section.AppBox -> settings.appBox(s.boxId)?.name ?: stringResource(R.string.section_all_apps)
    is Section.Widget -> widgetLabel(s.appWidgetId)
    is Section.App -> s.key
    is Section.Shortcut -> s.label
    Section.SearchWith -> stringResource(R.string.search_with)
    Section.QuickResults -> stringResource(R.string.section_quick_results)
}

/** The label of the widget bound to [appWidgetId], or "Widget (unavailable)" when its provider is gone. */
@Composable
private fun widgetLabel(appWidgetId: Int): String {
    val context = LocalContext.current
    val info = rememberWidgetInfo(appWidgetId)
    val label: String? = remember(info) { info?.loadLabel(context.packageManager) }
    return label ?: stringResource(R.string.section_widget_unavailable)
}

/** The provider of the widget bound to [appWidgetId], or null when it is gone. */
@Composable
private fun rememberWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? {
    val context = LocalContext.current
    return remember(appWidgetId) { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) }
}
