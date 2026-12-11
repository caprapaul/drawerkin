# Private space and work apps

[← User guide](../USER_GUIDE.md)

Android can keep two sets of apps apart from your normal ones: a **private space** (Android 15 and later) and a **work profile** (set up by an employer or an app). The launcher shows them as the groups **Private space** and **Work** (see [Groups](groups.md)). Neither appears on a phone that doesn't have it.

## The private space

The private space is a locked area of apps that only shows after you unlock it. The launcher must be your default home app to lock and unlock it. Unlocking asks for the space's own PIN or fingerprint.

- **Unlock** and **Lock** are on the private space's group page (**Launcher settings** > **Groups** > **Private space**), on the app box bar, and on a line above the private apps in a list that shows several groups.
- **Private space settings** (while unlocked) opens Android's own page for the space. It needs Android 16.
- **Hide when locked** (switch on the group page): while the space is locked, its apps are left out of lists and search. Off, they show with a lock badge ("Locked"), and tapping one asks to unlock the space.
- Moving to a drawer that has a private app box, or switching to the **Private space** tab of a list, asks to unlock the space.

## Private app boxes and the app box bar

A private app box is a list app box that shows only **Private space**. A work app box is the same for **Work** (see [App boxes](app-boxes.md)). A box like that has a bar at its bottom:

- Private: **Unlock** with a lock icon while it is locked. Unlocked, **Lock** and **Private space settings**.
- Work: **Turn on** while the work apps are paused, else **Pause**.

A list that shows several groups has a line for each in place of the bar.

## Install in private space

Long-press a personal app and choose **Install in private space** to put a copy of the app in the private space (the personal one stays). It is offered while the space is unlocked. The launcher opens the app's page in the store inside the space. If the page can't be opened directly, the launcher copies the app's package name ("Copied … Paste it into … search") for you to paste into the store's search.

The store appears as a tile among the private apps, named **App store** or the store's own name. Where the space has no store, the tile says **No app store**, and so does **Install in private space**: a sheet explains **No app store in your private space**. A store has to be inside the space to install there, and the launcher can't put one in. The sheet gives the way: look in **Private space settings** for a Google account or Play Store entry, or put a store (such as Aurora Store or F-Droid) into the space from a computer with USB debugging, with the commands to copy. When the app was picked, it leads with the command that puts a copy of that one app into the space. After that, lock and unlock the space and the store shows among the private apps. **Close** dismisses the sheet; the other button opens **Private space settings**, or Android's **Security settings** if the phone has no such page.

## Work profile apps

Work apps are listed under the **Work** group (and the **Work** tab of a list). While the work profile is paused, they are left out and a list says "Work apps are paused" with **Turn on**; when it is on, a line "Work apps" has **Pause**. Pause and turn on from the launcher need it to be your default home app. On the group's page (**Launcher settings** > **Groups** > **Work**):

- **Pause when the phone locks**: work apps pause as the screen turns off. On Android 14 and later the launcher pauses them from a short background service; where Android doesn't allow it, or on older Android, they pause when you next return to the home screen. When this is on, a row shows **Battery: optimised** with **Allow**: that asks Android to let the launcher use the battery without limits ("Battery: unrestricted" once granted), so the pause works from any app and not only from the home screen.
- **Ask for biometrics to turn on** (Android 11 and later): **Turn on** first asks for your fingerprint, face or screen lock. It is meant for a work profile that uses one lock with the phone. It only guards the launcher's button: the Work tile in quick settings and Android Settings can still turn work apps on without asking.

## What needs Android 15 or a work profile

- Private space, its apps, lock and unlock, hide when locked and **Install in private space**: Android 15 and later and a private space. **Private space settings** from the launcher: Android 16 and later.
- Work apps, **Turn on**, **Pause**, **Pause when the phone locks** and **Ask for biometrics to turn on** (Android 11 and later): a work profile. Pausing from the launcher needs Android 9 or later.
- On both: the launcher must be your default home app.

Next: [Settings](settings.md)
