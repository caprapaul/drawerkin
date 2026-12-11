# Settings

[← User guide](../USER_GUIDE.md)

<img src="../screenshots/settings.png" width="270" alt="The Settings list with Drawers, App boxes, Groups, Search, Theme and Backup">

## Opening Settings

The launcher's settings are an app of their own. Open them in any of these ways:

- Press and hold an empty spot on a drawer and choose **Launcher settings**.
- Open **Launcher settings** like any other app, from the **Apps** drawer or search.
- From a drawer's menu, **Drawer settings** opens that drawer's page; **App box settings**, **Search bar settings**, **Search with settings** and **Quick results settings** open the page of that item.

Back goes up one page. It has its own card in Android's recent apps. The list has one page for each area:

| Page | What it covers |
| --- | --- |
| **Drawers** | [Home and drawers](home-and-drawers.md), [Gestures](gestures.md), [Edit layout mode](home-and-drawers.md#edit-layout-mode) and [Apps and items](apps-and-items.md) |
| **App boxes** | [App boxes](app-boxes.md) and [Folders](folders.md) |
| **Groups** | [Groups](groups.md) and the work and private space rows in [Private space and work apps](private-space-and-work-apps.md) |
| **Search** | [The Search settings page](search.md#the-search-settings-page) and [Quick results](search.md#quick-results) |
| **Theme** | [Theme](#theme) |
| **Backup** | [Backup](#backup) |

## Theme

Open **Launcher settings** > **Theme**. Three picture tiles choose the launcher's colours:

- **Light**
- **Dark**
- **Follow system** (light or dark as your phone is)

Below them are two switches, each with a small sample of what it does:

- **System colours (Material You)**: use the colours of your phone's own colour setting, taken from the wallpaper ("Wallpaper & style"), instead of the launcher's own colours. Android 12 and later; off and greyed out before that.
- **Themed icons**: tint app icons with the theme where the app offers a themed icon, shown next to the same icons in their original colours. Android 13 and later.

The theme applies to the launcher and to Settings. A drawer's own **Background** (see [The Settings list and the drawer pages](home-and-drawers.md#the-settings-list-and-the-drawer-pages)) can follow the theme, or use the wallpaper or a colour. There is no separate contrast setting.

## Backup

Open **Launcher settings** > **Backup**. A backup is one file that holds your drawers, apps, widgets, groups and theme.

- **Export settings** ("Save drawers, apps, widgets, groups and theme to a file"): Android asks where to save it. The file is named `drawerkin-settings-` and the date, ending in `.json`. The launcher says "Settings exported", or "Couldn't save the file".
- **Import settings** ("Replace them with a saved file"): pick a file. Before anything changes, the launcher asks **Replace your layout?**: "Your drawers, pinned apps, widgets, groups and theme are replaced by the ones in the file." Tap **Replace** (or **Cancel**), and it says "Settings imported". If widgets can't come back, the question says how many: they show as unavailable, and you add them again.

A file that isn't a launcher backup says "This file isn't launcher settings"; one from a newer version says "This file is from a newer version of the launcher"; an unreadable one says "Couldn't read the file". Your launch history (what search ranks by) is not part of a backup. Work apps in a backup move to the work profile this phone has.

## Permissions the launcher may ask for

The launcher has no network permission and no access to your contacts, files or location. Web searches open in your browser. It uses these:

- **Default home app**: asked when you press Home (see the start of this guide). Pausing work apps, the private space lock, app shortcuts and the notification shade gestures work only while it is.
- **Usage access** (optional): shown as **Grant usage access** on a dynamic group's page ([Dynamic groups](groups.md#dynamic-groups)). It opens Android's own Usage access screen for the launcher. With it, **Most used**, **Recently used** and search ranking count every app you open, not only those you start from the launcher. Work and private apps are not in that history. Without it the launcher still works.
- **Unrestricted battery use** (optional): the **Allow** button of **Pause when the phone locks** on the Work group's page, so pausing works from any app.
- **Biometrics or screen lock** (optional): only with **Ask for biometrics to turn on**, using your phone's own prompt.
- **Notification shade**: lets the **Notifications** and **Quick settings** gestures open the shade. No prompt.
- **Uninstall**: **Uninstall** in an app's menu asks Android to remove it; Android asks you to confirm.
- **Widgets**: Android may ask permission to bind a widget when you add it ([Widgets](apps-and-items.md#widgets)).
- **Private space**: the launcher lists the private space's apps only as the default home app.
- **Pinned shortcuts**: another app's "Add to Home screen" opens the launcher's own dialog ([Pinned shortcuts](apps-and-items.md#pinned-shortcuts)).

Back to the [user guide](../USER_GUIDE.md)
