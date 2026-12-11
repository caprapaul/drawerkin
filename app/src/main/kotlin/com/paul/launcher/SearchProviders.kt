package com.paul.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val SearchWithBarTag = "searchWithBar"
internal const val SearchWithListTag = "searchWithList"
internal const val SearchWithLineTag = "searchWithLine"
internal const val CalculatorLineTag = "calculatorLine"

/** The [AppIconKey.className] of a search provider's icon. */
private const val SearchProviderClass = "searchProvider"

/** The search term a target's url template is resolved with: the app that claims the template's links doesn't depend on it. */
private const val SampleTerm = "a"

/**
 * The package of the app that claims [template]'s links, as [openTarget] would open one: null when nothing does, or the
 * default browser or the system's chooser (`android`) would.
 */
internal fun targetProviderPackage(packageManager: PackageManager, template: String): String? {
    val intent = Intent(Intent.ACTION_VIEW, fillSearchUrl(template, SampleTerm).toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val claimed = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return claimed?.takeIf { it != "android" && it != defaultBrowser(packageManager) }
}

/** What draws a provider: the launcher icon of [packageName] (null: none at all), badged with a search glyph when the app is the default browser fallback. */
private data class ProviderApp(val packageName: String?, val badged: Boolean)

/** The app whose icon stands for [template] (null for the engine): the app claiming it, else the default browser, badged. */
private fun providerApp(context: Context, template: String?): ProviderApp {
    val pm = context.packageManager
    val claimed = template?.let { targetProviderPackage(pm, it) }
    return if (claimed != null) ProviderApp(claimed, false) else ProviderApp(defaultBrowser(pm), true)
}

/** Renders one provider app's icon on a miss; tests swap it. */
internal var searchProviderLoader: (Context, String, Int, Boolean, Int, Int, Int) -> Bitmap? = ::loadSearchProviderIcon

/** The icon of [packageName]'s first launcher activity, as [rememberAppIcon] renders it; null when it has none. */
internal fun loadSearchProviderIcon(
    context: Context,
    packageName: String,
    sizePx: Int,
    themed: Boolean,
    container: Int,
    glyph: Int,
    legacyBackground: Int,
): Bitmap? {
    val activity = context.getSystemService(LauncherApps::class.java).getActivityList(packageName, Process.myUserHandle()).firstOrNull()
    return activity?.let { loadAppIcon(context, packageName, it.componentName.className, null, sizePx, themed, container, glyph, legacyBackground) }
}

/** The icon to draw for a provider: [bitmap] is null when there is no app icon to show. */
private class LoadedProviderIcon(val bitmap: Bitmap?, val badged: Boolean)

/** The icon for the target with url [template] (null for the engine), null until resolved and loaded; reloaded when its inputs change, never with the query. */
@Composable
private fun rememberProviderIcon(template: String?, sizePx: Int, themed: Boolean): LoadedProviderIcon? {
    val context = LocalContext.current
    val container = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val glyph = MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
    val legacy = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    var icon by remember(template, sizePx, themed, container, glyph, legacy) { mutableStateOf<LoadedProviderIcon?>(null) }
    LaunchedEffect(template, sizePx, themed, container, glyph, legacy) {
        val app = withContext(Dispatchers.IO) { providerApp(context, template) }
        val packageName = app.packageName
        icon = if (packageName == null) LoadedProviderIcon(null, false) else {
            val key = AppIconKey(packageName, SearchProviderClass, AppIconVersions[packageName], sizePx, themed, container, glyph, legacy)
            val bitmap = AppIconCache[key]
                ?: withContext(Dispatchers.IO) { searchProviderLoader(context, packageName, sizePx, themed, container, glyph, legacy) }
                    ?.also { AppIconCache[key] = it }
            LoadedProviderIcon(bitmap, app.badged)
        }
    }
    return icon
}

/** One round provider icon of [size], with no click layer; [template] is the target's url template, null for the web search. */
@Composable
private fun ProviderIcon(
    template: String?,
    size: Dp,
    themed: Boolean,
    onTheme: Boolean,
    onPrimaryContainer: Boolean,
    modifier: Modifier = Modifier,
    clickLayer: @Composable BoxScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val content = LocalContentColor.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val icon = rememberProviderIcon(template, sizePx, themed)
    Box(
        modifier.size(size).background(if (onPrimaryContainer) scheme.primaryContainer else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        clickLayer()
        val bitmap = icon?.bitmap
        when {
            bitmap != null -> {
                Image(bitmap.asImageBitmap(), null, Modifier.size(if (onPrimaryContainer) size * 0.8f else size).clip(CircleShape))
                if (icon.badged) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(size / 3).clip(CircleShape).background(scheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Search, null, Modifier.size(size / 3 * 0.7f), tint = scheme.onPrimary)
                    }
                }
            }
            // Nothing loaded, or no app to take it from.
            icon != null -> Box(
                Modifier.size(size).background(if (onTheme) scheme.surfaceContainerHigh else content.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(size * 0.6f), tint = if (onTheme) scheme.onSurface else content)
            }
        }
    }
}


/** One round provider icon of [size] that calls [onClick]; [template] is the target's url template, null for the web search. */
@Composable
private fun ProviderButton(
    template: String?,
    description: String,
    size: Dp,
    themed: Boolean,
    onTheme: Boolean,
    onClick: () -> Unit,
    onPrimaryContainer: Boolean,
) {
    ProviderIcon(
        template, size, themed, onTheme, onPrimaryContainer,
        Modifier.semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        // The round ripple sits on its own layer so the badge, which overhangs the circle, is not clipped with it.
        Box(Modifier.matchParentSize().clip(CircleShape).clickable(role = Role.Button, onClick = onClick))
    }
}

/**
 * A list of [content]'s items scrolling sideways when [horizontal], else down; with [snap] [ScrollSnap.Item] a fling
 * comes to rest with a whole item at the start. Items are [spacing] apart, centred up and down in a sideways list when
 * [centered], else at its top.
 */
@Composable
internal fun SnapList(
    horizontal: Boolean,
    snap: ScrollSnap,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    spacing: Dp = 0.dp,
    centered: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val state = rememberLazyListState()
    val fling = if (snap == ScrollSnap.Item) rememberSnapFlingBehavior(state, SnapPosition.Start) else ScrollableDefaults.flingBehavior()
    if (horizontal) {
        LazyRow(
            modifier, state, contentPadding, flingBehavior = fling,
            horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Top,
            content = content,
        )
    } else {
        LazyColumn(
            modifier, state, contentPadding, flingBehavior = fling,
            verticalArrangement = Arrangement.spacedBy(spacing), horizontalAlignment = Alignment.Start,
            content = content,
        )
    }
}

/** The width of one line in a [SnapList]: the list's own when it scrolls sideways, so one line shows at a time. */
internal fun Modifier.lineWidth(scope: LazyItemScope, horizontal: Boolean): Modifier =
    if (horizontal) with(scope) { this@lineWidth.fillParentMaxWidth() } else this

/**
 * The "Search with" row: the label, then a round icon for each of [results]' web search and targets in order, drawn with
 * the icon of the app a tap opens (see [rememberProviderIcon]); other results are left out. At least 48 dp tall, filling
 * the height it is given, scrolling sideways when it overflows, or down as a column of icons with [scroll] Vertical; [snap] Item stops on a whole icon. Icons are [iconSize] or 40 dp if that is smaller.
 * [targets] give each target's url template, by name. A target picked by its keyword is the only icon, on the primary
 * container. A tap on the web search calls [onWebSearch] with its URL, one on a target [onOpenTarget]
 * with its URL; a target with no term yet does nothing. [onTheme] colours it as the box's other lines do.
 */
@Composable
internal fun SearchWithBar(
    results: List<SearchResult>,
    targets: List<SearchTarget>,
    onTheme: Boolean,
    onWebSearch: (String) -> Unit,
    onOpenTarget: (String) -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 40.dp,
    themedIcons: Boolean = false,
    scroll: BoxScroll = BoxScroll.Auto,
    snap: ScrollSnap = ScrollSnap.Free,
) {
    val scheme = MaterialTheme.colorScheme
    val text = if (onTheme) scheme.onSurface else LocalContentColor.current
    val size = minOf(iconSize, 40.dp)
    SnapList(
        scroll != BoxScroll.Vertical, snap,
        modifier.heightIn(min = 48.dp).fillMaxHeight().testTag(SearchWithBarTag),
        PaddingValues(horizontal = 16.dp), 8.dp, centered = true,
    ) {
        item { Text(stringResource(R.string.search_with), color = text, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        items(results.filter { it !is SearchResult.Calculation }) { result ->
            when (result) {
                is SearchResult.Calculation -> {}
                is SearchResult.WebSearch -> ProviderButton(
                    null, stringResource(R.string.search_target, result.engine), size, themedIcons, onTheme,
                    { onWebSearch(result.url) }, onPrimaryContainer = false,
                )
                is SearchResult.Target -> ProviderButton(
                    targets.firstOrNull { it.enabled && it.name == result.name }?.url?.trim(),
                    stringResource(R.string.search_target, result.name), size, themedIcons, onTheme,
                    { if (result.url != null) onOpenTarget(result.url) }, onPrimaryContainer = result.keyword,
                )
            }
        }
    }
}

/**
 * The list form of [SearchWithBar]: one 48 dp line per provider, [results]' web search and targets in order, each its
 * round icon (as the bar draws it, at [iconSize] or 40 dp if smaller) and "Search X for “term”", [term] being the web
 * search's term. The whole line is clickable, calling [onWebSearch] / [onOpenTarget] as the bar's icons do. Top-aligned,
 * scrolling vertically when the lines overflow the height it is given; with [scroll] Horizontal the lines sit side by
 * side, each as wide as the list. [snap] Item stops on a whole line.
 */
@Composable
internal fun SearchWithList(
    results: List<SearchResult>,
    targets: List<SearchTarget>,
    term: String,
    onTheme: Boolean,
    onWebSearch: (String) -> Unit,
    onOpenTarget: (String) -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 40.dp,
    themedIcons: Boolean = false,
    scroll: BoxScroll = BoxScroll.Auto,
    snap: ScrollSnap = ScrollSnap.Free,
) {
    val size = minOf(iconSize, 40.dp)
    val horizontal = scroll == BoxScroll.Horizontal
    SnapList(horizontal, snap, modifier.testTag(SearchWithListTag)) {
        items(results.filter { it !is SearchResult.Calculation }) { result ->
            Box(Modifier.lineWidth(this, horizontal)) {
                when (result) {
                    is SearchResult.Calculation -> {}
                    is SearchResult.WebSearch -> SearchWithLine(
                        null, result.engine, term, size, themedIcons, onTheme, false,
                    ) { onWebSearch(result.url) }
                    is SearchResult.Target -> SearchWithLine(
                        targets.firstOrNull { it.enabled && it.name == result.name }?.url?.trim(),
                        result.name, result.term, size, themedIcons, onTheme, result.keyword,
                    ) { if (result.url != null) onOpenTarget(result.url) }
                }
            }
        }
    }
}

@Composable
private fun SearchWithLine(
    template: String?,
    name: String,
    term: String,
    size: Dp,
    themed: Boolean,
    onTheme: Boolean,
    onPrimaryContainer: Boolean,
    onClick: () -> Unit,
) {
    val text = stringResource(R.string.search_with_line, name, term)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag(SearchWithLineTag)
            .semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderIcon(template, size, themed, onTheme, onPrimaryContainer)
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            color = if (onTheme) MaterialTheme.colorScheme.onSurface else LocalContentColor.current,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The calculator's [result] as one line, "= 42", starting where a grid line's text does; a tap copies it ([copyResult]). */
@Composable
internal fun CalculatorLine(result: String, onTheme: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { copyResult(context, result) }.padding(horizontal = 16.dp).testTag(CalculatorLineTag),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            "= $result",
            color = if (onTheme) MaterialTheme.colorScheme.onSurface else LocalContentColor.current,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
