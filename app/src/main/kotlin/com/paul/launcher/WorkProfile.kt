package com.paul.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager

/** Whether there is a work profile, and whether it is paused (quiet mode on). */
data class WorkProfileState(val exists: Boolean, val paused: Boolean)

/** The apps of the launcher's own profile, the work profile and the private space, and the states of the last two. */
internal data class ProfileApps(
    val apps: List<AppEntry>,
    val work: WorkProfileState,
    val privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
)

/** What [loadProfiles] reads from the system; tests feed it profiles of their own. */
internal interface ProfileSource<U> {
    /** The launcher's own profile. */
    val self: U

    /** Every profile the launcher may show, [self] among them. */
    val profiles: List<U>

    /** Whether [user] is a managed (work) profile, not private space or a clone; only asked on API 35+. */
    fun isManaged(user: U): Boolean

    /** Whether [user] is the private space's profile; only asked on API 35+. */
    fun isPrivate(user: U): Boolean

    /** Whether [user] has quiet mode on: a paused work profile, a locked private space. */
    fun isPaused(user: U): Boolean

    fun serial(user: U): Long

    /** [user]'s launchable activities, each without a profile. */
    fun activities(user: U): List<AppEntry>
}

/** The work profile and the private space's profile [pickProfiles] found, each null when there is none. */
internal data class PickedProfiles<U>(val work: U?, val privateSpace: U?)

/**
 * The other profiles shown beside [ProfileSource.self]: on API 35+ the first one [ProfileSource.isManaged] says is a
 * work profile and the first one [ProfileSource.isPrivate] says is the private space; below that the first other
 * profile is work and there is no private space.
 */
internal fun <U> ProfileSource<U>.pickProfiles(sdk: Int = Build.VERSION.SDK_INT): PickedProfiles<U> {
    val others = profiles.filter { it != self }
    if (sdk < Build.VERSION_CODES.VANILLA_ICE_CREAM) return PickedProfiles(others.firstOrNull(), null)
    return PickedProfiles(others.firstOrNull { isManaged(it) }, others.firstOrNull { isPrivate(it) })
}

/** The work profile [pickProfiles] finds. */
internal fun <U> ProfileSource<U>.workProfile(sdk: Int = Build.VERSION.SDK_INT): U? = pickProfiles(sdk).work

/**
 * The apps of [source]'s own profile, then those of its work profile and of its private space, each with that
 * profile's serial, and the states of both.
 */
internal fun <U> loadProfiles(source: ProfileSource<U>, sdk: Int = Build.VERSION.SDK_INT): ProfileApps {
    val (work, private) = source.pickProfiles(sdk)
    fun appsOf(user: U?, privateSpace: Boolean): List<AppEntry> = user?.let {
        val serial = source.serial(it)
        source.activities(it).map { app -> app.copy(profile = serial, privateSpace = privateSpace) }
    }.orEmpty()
    return ProfileApps(
        source.activities(source.self) + appsOf(work, false) + appsOf(private, true),
        WorkProfileState(work != null, work != null && source.isPaused(work)),
        PrivateSpaceState(private != null, private != null && source.isPaused(private)),
    )
}

/** The system's profiles, through [LauncherApps] and [UserManager]. */
internal class SystemProfiles(context: Context) : ProfileSource<UserHandle> {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)

    override val self: UserHandle = Process.myUserHandle()
    override val profiles: List<UserHandle> get() = launcherApps.profiles

    override fun isManaged(user: UserHandle): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            launcherApps.getLauncherUserInfo(user)?.userType == UserManager.USER_TYPE_PROFILE_MANAGED

    override fun isPrivate(user: UserHandle): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            launcherApps.getLauncherUserInfo(user)?.userType == UserManager.USER_TYPE_PROFILE_PRIVATE

    override fun isPaused(user: UserHandle): Boolean = users.isQuietModeEnabled(user)

    override fun serial(user: UserHandle): Long = users.getSerialNumberForUser(user)

    override fun activities(user: UserHandle): List<AppEntry> =
        // A profile removed since it was listed has no activities.
        try {
            launcherApps.getActivityList(null, user).map {
                AppEntry(it.label.toString(), it.componentName.packageName, it.componentName.className, installedAt = it.firstInstallTime)
            }
        } catch (_: SecurityException) {
            emptyList()
        }
}

/** The user of the profile [profile] names (null: the launcher's own), or null when that profile is gone. */
internal fun userOf(context: Context, profile: Long?): UserHandle? =
    if (profile == null) Process.myUserHandle() else context.getSystemService(UserManager::class.java).getUserForSerialNumber(profile)

/** [this] without the work apps while [work] is paused, nor the private ones while [privateSpace] is locked. */
internal fun List<AppEntry>.shownWith(
    work: WorkProfileState,
    privateSpace: PrivateSpaceState = PrivateSpaceState(false, false),
): List<AppEntry> =
    if (!work.paused && !privateSpace.locked) this else filterNot { (work.paused && it.work) || (privateSpace.locked && it.privateSpace) }

/** The broadcasts after which the work profile's state and apps are read again. */
internal val WorkProfileActions = listOf(
    Intent.ACTION_MANAGED_PROFILE_AVAILABLE,
    Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE,
    Intent.ACTION_MANAGED_PROFILE_ADDED,
    Intent.ACTION_MANAGED_PROFILE_REMOVED,
    Intent.ACTION_MANAGED_PROFILE_UNLOCKED,
)

/** Unpauses the work profile (API 28+; the launcher must be the default one). Nothing happens when there is none. */
internal fun turnOnWork(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val user = SystemProfiles(context).workProfile() ?: return
    try {
        context.getSystemService(UserManager::class.java).requestQuietModeEnabled(false, user)
    } catch (_: SecurityException) {
    }
}

/**
 * Pauses the work profile (API 28+; the launcher must be the default one, in front), and returns whether the system took
 * the request: false below API 28, without a work profile and when the system refuses.
 */
internal fun pauseWork(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    return try {
        val user = SystemProfiles(context).workProfile() ?: return false
        context.getSystemService(UserManager::class.java).requestQuietModeEnabled(true, user)
    } catch (_: SecurityException) {
        false
    }
}

/** Whether there is a work profile and whether it is paused, without loading any app. */
internal fun workState(context: Context): WorkProfileState {
    val source = SystemProfiles(context)
    val work = source.workProfile()
    return WorkProfileState(work != null, work != null && source.isPaused(work))
}

/** The work profile's serial number, or null without a work profile. */
internal fun workSerial(context: Context): Long? =
    SystemProfiles(context).let { source -> source.workProfile()?.let(source::serial) }
