package com.paul.launcher

/**
 * A launchable activity; [profile] is null in the launcher's own profile, else the user serial number of the work
 * profile or, with [privateSpace], of the private space. [installedAt] is when the app was first installed (epoch
 * milliseconds, 0 when unknown); it is no part of the [key].
 */
data class AppEntry(
    val label: String,
    val packageName: String,
    val className: String,
    val profile: Long? = null,
    val privateSpace: Boolean = false,
    val installedAt: Long = 0L,
)

/** Whether the app is in the work profile. */
val AppEntry.work: Boolean get() = profile != null && !privateSpace

/**
 * Apps to show on the home screen: the launcher's home activity ([homeClass] of [selfPackage]) is dropped, so its
 * other activities (Launcher settings) stay, the rest sorted by label ignoring case, a personal
 * app before a work app and a work app before a private one with the same label.
 */
fun visibleApps(apps: List<AppEntry>, selfPackage: String, homeClass: String): List<AppEntry> =
    apps.filter { it.packageName != selfPackage || it.className != homeClass }
        .sortedWith(compareBy<AppEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.label }.thenBy { it.work }.thenBy { it.privateSpace })

/** Id used for pins and grid item keys: `package/class`, with `@serial` after it for a work or private app. */
val AppEntry.key: String get() = if (profile == null) "$packageName/$className" else "$packageName/$className@$profile"

/** The parts of an [AppEntry.key]: [profile] is the work profile's or private space's serial, null for a personal app. */
data class AppKey(val packageName: String, val className: String, val profile: Long?)

/** Splits a key made by [AppEntry.key] (`package/class` or `package/class@serial`); an unreadable serial counts as none. */
fun parseAppKey(key: String): AppKey {
    val packageName = key.substringBefore('/')
    val rest = key.substringAfter('/', "")
    val serial = rest.substringAfterLast('@', "").toLongOrNull()
    val className = if (serial != null) rest.substringBeforeLast('@') else rest
    return AppKey(packageName, className, serial)
}

/** The apps whose key is in [pinnedKeys], in pin order; keys with no matching app are skipped. */
fun pinnedApps(apps: List<AppEntry>, pinnedKeys: List<String>): List<AppEntry> {
    val byKey = apps.associateBy { it.key }
    return pinnedKeys.mapNotNull { byKey[it] }
}
