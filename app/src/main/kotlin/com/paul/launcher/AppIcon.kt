package com.paul.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/** The monochrome layer to draw tinted, or null when [icon] is to be drawn in full colour. */
internal fun themedGlyph(icon: Drawable, themed: Boolean, sdk: Int = Build.VERSION.SDK_INT): Drawable? =
    if (themed && sdk >= Build.VERSION_CODES.TIRAMISU && icon is AdaptiveIconDrawable) icon.monochromeLayer() else null

@android.annotation.SuppressLint("NewApi")
private fun AdaptiveIconDrawable.monochromeLayer(): Drawable? = monochrome

/**
 * [icon] drawn into a [sizePx] square bitmap: its monochrome glyph in [glyphColor] on a [containerColor] circle when
 * [themedGlyph] finds one, else the icon in full colour. With a [legacyBackground], an icon that is not adaptive is
 * shrunk onto that colour inside the system's icon mask, like the adaptive ones; without one it is drawn as it is.
 */
internal fun renderAppIcon(
    icon: Drawable,
    sizePx: Int,
    themed: Boolean,
    containerColor: Int,
    glyphColor: Int,
    legacyBackground: Int? = null,
    sdk: Int = Build.VERSION.SDK_INT,
): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val glyph = themedGlyph(icon, themed, sdk)?.mutate()
    if (glyph == null) {
        // The inset is a fraction of the 108dp layer, so the legacy icon fills about 60% of the visible shape.
        val drawn = if (legacyBackground == null || icon is AdaptiveIconDrawable) icon
        else AdaptiveIconDrawable(legacyBackground.toDrawable(), InsetDrawable(icon, 0.30f))
        drawn.setBounds(0, 0, sizePx, sizePx)
        drawn.draw(canvas)
        return bitmap
    }
    val half = sizePx / 2f
    canvas.drawCircle(half, half, half, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = containerColor })
    canvas.clipPath(Path().apply { addCircle(half, half, half, Path.Direction.CW) })
    // An adaptive layer is 108dp with the 72dp visible window centred, so overscan by a quarter each side.
    val overscan = (sizePx * 0.25f).toInt()
    glyph.setTint(glyphColor)
    glyph.setBounds(-overscan, -overscan, sizePx + overscan, sizePx + overscan)
    glyph.draw(canvas)
    return bitmap
}

/** Everything a rendered icon depends on. */
internal data class AppIconKey(
    val packageName: String,
    val className: String,
    val version: Int,
    val sizePx: Int,
    val themed: Boolean,
    val container: Int,
    val glyph: Int,
    val legacy: Int,
    val profile: Long? = null,
)

/** Process-wide rendered icons, so a drawer composed afresh draws them in its first frame. Sized by bytes: 1/8 of max memory. */
internal object AppIconCache {
    private val cache = object : LruCache<AppIconKey, Bitmap>((Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) {
        override fun sizeOf(key: AppIconKey, value: Bitmap) = value.byteCount
    }

    /** The cache's capacity in bytes. */
    val maxBytes: Long get() = cache.maxSize().toLong()

    operator fun get(key: AppIconKey): Bitmap? = cache.get(key)
    operator fun set(key: AppIconKey, bitmap: Bitmap) { cache.put(key, bitmap) }
    fun clear() = cache.evictAll()
}

/**
 * Each package's icon version, part of its [AppIconKey]s: bumped when LauncherApps reports the package changed, so only
 * its icons render again. Absent is 0. Process-wide, like [AppIconCache].
 */
internal object AppIconVersions {
    private val versions = mutableStateMapOf<String, Int>()

    operator fun get(packageName: String): Int = versions[packageName] ?: 0
    fun bump(packageNames: Iterable<String>) = packageNames.forEach { versions[it] = this[it] + 1 }
    fun clear() = versions.clear()
}

/**
 * The launcher icon of [packageName]/[className] in [profile] (see [AppEntry.profile]) as a bitmap, reloaded when its
 * [AppIconVersions] entry, [sizePx], [themed] or the colours change. Legacy icons sit on the theme's highest surface
 * container.
 */
@Composable
internal fun rememberAppIcon(packageName: String, className: String, sizePx: Int, themed: Boolean, profile: Long? = null): Bitmap? {
    val context = LocalContext.current
    val container = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val glyph = MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
    val legacy = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    val key = AppIconKey(packageName, className, AppIconVersions[packageName], sizePx, themed, container, glyph, legacy, profile)
    // A cached icon is there in the first composition of a key, else nothing until the miss loads, never a changed
    // key's old icon.
    val icon = remember(key) { mutableStateOf(AppIconCache[key]) }
    LaunchedEffect(key) {
        if (icon.value != null) return@LaunchedEffect
        // The prefetch may have rendered it since.
        icon.value = AppIconCache[key]
            ?: withContext(Dispatchers.IO) { appIconLoader(context, packageName, className, profile, sizePx, themed, container, glyph, legacy) }
                ?.also { AppIconCache[key] = it }
    }
    return icon.value
}

/** Renders one icon on a miss; tests swap it. */
internal var appIconLoader: (Context, String, String, Long?, Int, Boolean, Int, Int, Int) -> Bitmap? = ::loadAppIcon

/**
 * Null when the app or its profile is gone. A work app's icon gets the system's briefcase badge, themed or not. A legacy
 * icon sits on [legacyBackground] when one is given (see [renderAppIcon]).
 */
internal fun loadAppIcon(
    context: Context,
    packageName: String,
    className: String,
    profile: Long?,
    sizePx: Int,
    themed: Boolean,
    container: Int,
    glyph: Int,
    legacyBackground: Int? = null,
): Bitmap? {
    val user = userOf(context, profile) ?: return null
    val info = context.getSystemService(LauncherApps::class.java)
        .getActivityList(packageName, user)
        .firstOrNull { it.componentName.className == className }
    return info?.let { renderLauncherIcon(context, it, user, profile, sizePx, themed, container, glyph, legacyBackground) }
}

/** [info]'s icon as [loadAppIcon] renders it, badged when [profile] is not the launcher's own. */
private fun renderLauncherIcon(
    context: Context,
    info: LauncherActivityInfo,
    user: UserHandle,
    profile: Long?,
    sizePx: Int,
    themed: Boolean,
    container: Int,
    glyph: Int,
    legacyBackground: Int?,
): Bitmap? {
    val icon = info.getIcon(0)?.let { renderAppIcon(it, sizePx, themed, container, glyph, legacyBackground) } ?: return null
    return if (profile == null) icon else badged(context, icon, user)
}

/**
 * The app store's icon in the private space, [rememberAppIcon]'s way: a bitmap reloaded when [packageName], [sizePx],
 * [themed] or the colours change, null while loading, for a null [packageName] or when the store is not in the space.
 */
@Composable
internal fun rememberPrivateStoreIcon(packageName: String?, sizePx: Int, themed: Boolean): Bitmap? {
    val context = LocalContext.current
    val container = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val glyph = MaterialTheme.colorScheme.onPrimaryContainer.toArgb()
    val legacy = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    val key = packageName?.let {
        AppIconKey(it, "privateStore", AppIconVersions[it], sizePx, themed, container, glyph, legacy, null)
    }
    val icon = remember(key) { mutableStateOf(key?.let { AppIconCache[it] }) }
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        if (icon.value != null) return@LaunchedEffect
        icon.value = AppIconCache[key]
            ?: withContext(Dispatchers.IO) { privateStoreIconLoader(context, packageName, sizePx, themed, container, glyph, legacy) }
                ?.also { AppIconCache[key] = it }
    }
    return icon.value
}

/** Renders the store's icon on a miss; tests swap it. */
internal var privateStoreIconLoader: (Context, String?, Int, Boolean, Int, Int, Int) -> Bitmap? = ::loadPrivateStoreIcon

/**
 * The icon of the app store [packageName] inside the private space, rendered and badged like a private app's; null when
 * [packageName] is null, the package or the space is gone, or the system refuses (only the default launcher may read it).
 */
internal fun loadPrivateStoreIcon(
    context: Context,
    packageName: String?,
    sizePx: Int,
    themed: Boolean,
    container: Int,
    glyph: Int,
    legacyBackground: Int? = null,
): Bitmap? {
    if (packageName == null) return null
    val user = SystemProfiles(context).pickProfiles().privateSpace ?: return null
    return try {
        val drawable = context.getSystemService(LauncherApps::class.java).getApplicationInfo(packageName, 0, user)
            .loadIcon(context.packageManager)
        badged(context, renderAppIcon(drawable, sizePx, themed, container, glyph, legacyBackground), user)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/**
 * Renders [entries]' icons at each of [sizesPx] into [AppIconCache] ahead of their cells, in list order, a few at a
 * time on the IO dispatcher, skipping those already there. One [appIconPrefetcher] per profile reads its activities.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun prefetchAppIcons(
    context: Context,
    entries: List<AppEntry>,
    sizesPx: Set<Int>,
    themed: Boolean,
    container: Int,
    glyph: Int,
    legacy: Int,
) = withContext(Dispatchers.IO) {
    val keys = entries.flatMap { app ->
        sizesPx.map { AppIconKey(app.packageName, app.className, AppIconVersions[app.packageName], it, themed, container, glyph, legacy, app.profile) }
    }.filter { AppIconCache[it] == null }.withinBudget(AppIconCache.maxBytes / 2)
    val renderers = keys.mapTo(LinkedHashSet()) { it.profile }.associateWith { appIconPrefetcher(context, it) }
    val workers = Dispatchers.IO.limitedParallelism(PrefetchParallelism)
    keys.map { key ->
        async(workers) {
            // A cell's own load may have got there first.
            if (AppIconCache[key] == null) renderers.getValue(key.profile)(key)?.let { AppIconCache[key] = it }
        }
    }.awaitAll()
}

private const val PrefetchParallelism = 4

/** The leading keys whose icons (4 bytes a pixel) add up to at most [budget] bytes, so a prefetch can't push its own icons out of the cache. */
private fun List<AppIconKey>.withinBudget(budget: Long): List<AppIconKey> {
    var bytes = 0L
    return takeWhile { key -> (bytes + 4L * key.sizePx * key.sizePx <= budget).also { if (it) bytes += 4L * key.sizePx * key.sizePx } }
}

/** For a profile, what renders its icons in a prefetch, from one activity list; tests swap it. */
internal var appIconPrefetcher: (Context, Long?) -> (AppIconKey) -> Bitmap? = ::appIconRenderer

/** Renders [profile]'s icons from one read of its activities; null for an app it no longer has, or when it is gone. */
internal fun appIconRenderer(context: Context, profile: Long?): (AppIconKey) -> Bitmap? {
    val user = userOf(context, profile) ?: return { null }
    val activities = try {
        context.getSystemService(LauncherApps::class.java).getActivityList(null, user).associateBy { it.componentName }
    } catch (_: SecurityException) {
        emptyMap()
    }
    return { key ->
        activities[ComponentName(key.packageName, key.className)]?.let {
            renderLauncherIcon(context, it, user, profile, key.sizePx, key.themed, key.container, key.glyph, key.legacy)
        }
    }
}

/** [icon] with the system's badge for [user] drawn over it, the same size. */
private fun badged(context: Context, icon: Bitmap, user: UserHandle): Bitmap {
    val plain = icon.toDrawable(context.resources)
    val badged = context.packageManager.getUserBadgedIcon(plain, user)
    return if (badged === plain) icon else renderAppIcon(badged, icon.width, themed = false, containerColor = 0, glyphColor = 0)
}
