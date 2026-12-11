# Architecture

A developer's map of the launcher: what the code holds, how settings are stored, how the tests run and what the scripts do. For using the launcher, see the README and the user guide.

## Overview

The launcher is one Android module, `app/`, with the namespace and Kotlin package `com.paul.launcher` and the application id `io.github.caprapaul.drawerkin`. It is written in Kotlin with Jetpack Compose and Material 3. The build uses minSdk 26, compileSdk 36 and targetSdk 35.

There are three entry points, all declared in `app/src/main/AndroidManifest.xml`:

- `MainActivity` is the home activity (the `HOME` category). It is `singleTask` and resizes for the keyboard. It draws Home and the drawers, and opens the app drawer, search and the long-press menus.
- `SettingsActivity` is the launcher's Settings, an app of its own: it has its own launcher icon, and its own task affinity, so it gets its own card in Recents.
- `PinItemActivity` confirms another app's "Add to Home screen" request for a shortcut or a widget. Only the default launcher is sent these.

`WorkPauseService` is a short foreground service that pauses the work profile when the screen turns off.

The activities share state through the settings. All of the settings are one JSON string in a SharedPreferences file (see [Settings storage](#settings-storage)). Each activity reads it through `SettingsStore`, and `MainActivity` listens for changes to that file, so a change made in `SettingsActivity` shows on Home at once without any further wiring.

## Code map

All files are under `app/src/main/kotlin/com/paul/launcher/`, except the theme, which is in `ui/theme/`.

### Entry points

| File | Holds |
| --- | --- |
| `MainActivity.kt` | The home activity: window setup, the settings listener, back and home handling. |
| `SettingsActivity.kt` | The Settings app's activity and its navigation. |
| `PinItemActivity.kt` | The confirm sheet for pin requests from other apps (shortcuts and widgets). |

### Home and drawers

| File | Holds |
| --- | --- |
| `HomeScreen.kt` | The home screen: drawers, paging between them, the grid and its items. |
| `AppDrawer.kt` | The app drawer and its search screen. |
| `GridLayout.kt` | Placing items on a drawer's unit grid, and packing them. |
| `GridSettings.kt` | The Grid settings rows and their previews. |
| `DrawerEditMode.kt` | Edit mode: moving, resizing and removing items on a drawer. |
| `DrawerEditor.kt` | The settings page of one drawer: name, background, gestures, items. |
| `ItemFrame.kt` | The frame (card, translucent card or bare) around a placed item. |
| `ItemLook.kt` | The look of a widget, search bar or result list, and how a list scrolls. |
| `ItemLookSettings.kt` | The rows that edit an item's look. |
| `LookTiles.kt` | The Card, Translucent card and Bare look choice. |
| `KeyboardRules.kt` | How a drawer's entries move or shrink when the keyboard comes up. |
| `KeyboardHeight.kt` | The last keyboard height per orientation, kept in its own preferences file. |
| `LoadedApps.kt` | Loading the installed apps of every profile and reloading them when they change. |
| `AppEntry.kt` | One launchable activity, with its profile and install time. |
| `AppIcon.kt` | Loading and drawing app icons, including themed (monochrome) icons. |
| `AppMenu.kt` | An app's long-press menu: its shortcuts, App info, Uninstall. |
| `AddToMenu.kt` | The "Add to" entries of the menu: which drawers hold an app. |
| `LaunchHistory.kt` | Launch times per app, in a preferences file of its own. |
| `UsageAccess.kt` | Checks for the Usage access permission and opens its Android screen. |

### Gestures

| File | Holds |
| --- | --- |
| `GestureActions.kt` | Opening the notification shade or the quick settings from a gesture. |
| `MultiTouchGestures.kt` | Two-finger swipes and pinches on a drawer. |
| `AppDrag.kt` | Dragging an app, and holding it at a screen edge to move to another drawer. |

### App boxes

| File | Holds |
| --- | --- |
| `AppBoxes.kt` | The app box model: kinds, styles and display options. |
| `AppBoxView.kt` | Drawing one app box in its own look. |
| `AppBoxesPage.kt` | Settings > App boxes: the list and the page of one box. |
| `DockedBoxes.kt` | Boxes docked to a screen edge, and the stack they form. |

### Folders

| File | Holds |
| --- | --- |
| `Folders.kt` | The folder model and its icon looks. |
| `FolderCell.kt` | How a folder's cell draws its icon. |
| `FolderPopup.kt` | The popup that opens a folder and lets its apps be rearranged. |

### Groups

| File | Holds |
| --- | --- |
| `AppGroups.kt` | Groups of apps (Personal, Work, Private space and your own) and their members. |
| `DynamicGroups.kt` | Dynamic groups: which groups they draw from, how they order apps, and how many they show. |
| `GroupsPage.kt` | Settings > Groups. |

### Search

| File | Holds |
| --- | --- |
| `AppSearch.kt` | Matching apps and shortcuts against a query. |
| `AppShortcutIndex.kt` | The apps' shortcuts, as search finds them. |
| `SearchPill.kt` | The search field. |
| `SearchProviders.kt` | Which app opens a Search with site's links, and the icon shown for it. |
| `SearchResults.kt` | The results of the Search with and Quick results items. |
| `SearchTargets.kt` | The sites that Search with offers, and their keywords. |
| `SearchSettings.kt` | The search configuration of a drawer and its settings rows. |
| `SearchItemPages.kt` | The settings page of a drawer's Search with item. |
| `Calculator.kt` | The calculator behind search's quick results. |
| `SystemSettings.kt` | The standard Android Settings screens that search lists. |

### Private space and work profile

| File | Holds |
| --- | --- |
| `PrivateSpace.kt` | Showing, locking and unlocking the private space. |
| `WorkProfile.kt` | Listing the work profile and turning it on or off. |
| `WorkPauseOnLock.kt` | Pausing work apps when the screen turns off, and the service that does it. |
| `WorkUnlockGate.kt` | The biometric check before turning work apps on. |
| `BatteryExemption.kt` | Whether the launcher is exempt from battery optimisation, which the pause needs. |

### Widgets and shortcuts

| File | Holds |
| --- | --- |
| `WidgetHost.kt` | The launcher's AppWidgetHost and the views of placed widgets. |
| `WidgetPicker.kt` | The widget picker. |
| `AddWidgetFlow.kt` | Allocating, binding and configuring a new widget. |
| `PinnedShortcuts.kt` | Pinned shortcuts: their icons and whether they can run. |

### Settings UI

| File | Holds |
| --- | --- |
| `SettingsScreen.kt` | The Settings main screen and its navigation. |
| `SettingsRows.kt` | The rows and section titles the settings pages share. |
| `SettingsPreviews.kt` | The small previews drawn next to settings. |
| `BackupPage.kt` | Settings > Backup: export and import of the settings file. |

### Settings model and storage

| File | Holds |
| --- | --- |
| `LauncherSettings.kt` | The settings data model, `toJson`, and parsing and migrating every saved version. |
| `SettingsStore.kt` | Loading and saving the settings in SharedPreferences. |
| `SettingsBackup.kt` | Export and import of the settings file. |

### Theme

| File | Holds |
| --- | --- |
| `ThemeSettings.kt` | The Theme setting (Light, Dark, Follow system, wallpaper colours) and its page. |
| `ui/theme/Theme.kt` | The Material 3 color schemes and the app theme. |
| `ui/theme/Shapes.kt` | The shapes. |

## Settings storage

All settings are one JSON string. `SettingsStore` keeps it in the SharedPreferences file `launcher`, under the key `settings`. `SettingsStore.save` writes the whole string and `load` reads it back. Because it is one value, the settings are written and reloaded as a whole.

### Version and migration

The JSON has a version in `"v"` (`SETTINGS_VERSION` in `LauncherSettings.kt`, currently 7). On load:

- Version 7 is parsed as it is.
- Versions 1 to 6 are read by the parser of that version and converted to the current model. Versions 1 to 3 are also saved back once in the current format; versions 4 to 6 are converted in memory on each load (the exact conversions per version are in the doc comment of `parseSettings`). Version 1 also took the old home pins, which were kept as a separate `pinned` preference key; they become the apps on Home and the key is removed.
- No saved settings, or a missing file with no old pins, gives the defaults for the screen.
- A file that cannot be read (it is not valid JSON, or it is a known version that does not parse) is not overwritten. The launcher runs on the defaults and leaves the file as it is.
- A file with a newer version than the launcher knows is handled the same way: defaults in memory, and the file is left alone, so installing an older build does not destroy newer settings.

`SettingsStore.savedReadable()` tells callers whether the saved file is absent or readable.

### Export and import

`SettingsBackup.kt` implements the file the Backup page exports and imports. The export is the settings JSON from `toJson`, plus a `provider` entry on each widget item: the flattened component name of the widget's provider. An import goes through the same version migration as a load. It reports:

- `NotSettings` for a file that is not a settings file (the Backup page also gives this for a file over 1,000,000 characters).
- `NewerVersion` for a file from a newer launcher.
- `Ok` with the settings and the number of widgets that could not be restored.

A widget keeps its id only when the live widget has the provider the file saved for it. Every other widget comes back as a placeholder at the same cell and size with a fresh negative id. On import, work app keys and work shortcuts can be moved to the current work profile.

### Android backup

The launcher is not part of Android's backup. The manifest sets `allowBackup="false"`, and the two resource files exclude every domain: `res/xml/backup_rules.xml` (Android 11 and lower) and `res/xml/data_extraction_rules.xml` (Android 12 and higher, for both cloud backup and device transfer). Use the Backup page to move settings between devices.

### Other preference files

Apart from the `launcher` file, the app keeps these. None of them is part of the settings export:

| SharedPreferences file | Holds | Code |
| --- | --- | --- |
| `launch_history` | Per app, `last:<key>` (the time of its last launch) and `opens:<key>` (its launch times in the last 30 days, at most 200). | `LaunchHistory.kt` |
| `keyboard` | The keyboard's full height per orientation. | `KeyboardHeight.kt` |
| `work_pause` | Whether the work profile still waits to be paused. | `WorkPauseOnLock.kt` |

The settings are in a file of their own on purpose: the listeners on the `launcher` file reload the settings on every change, so frequently written values live elsewhere.

## Tests

Unit tests are in `app/src/test/kotlin/com/paul/launcher/` and run on the JVM with Robolectric (Android 35) and Compose's JUnit4 test rule. Roborazzi is applied as a Gradle plugin and its library is a test dependency, for screenshot-style checks of Compose UI.

```
./gradlew testDebugUnitTest                                           # all unit tests
./gradlew testDebugUnitTest --tests 'com.paul.launcher.SettingsStoreTest'   # one class
./gradlew testDebugUnitTest --tests 'com.paul.launcher.SettingsStoreTest.someTest'   # one test
```

Robolectric loads the large android-all jars, and the test JVM's default 512 MB heap is too small for them, so `app/build.gradle.kts` sets `maxHeapSize = "2g"` and a metaspace cap of 1 GB (`-XX:MaxMetaspaceSize=1g`) for every unit test task.

Two test classes guard the app's wiring:

- `ManifestTest` parses `AndroidManifest.xml` and checks it: `MainActivity` is `singleTask`, resizes for the keyboard and can be chosen as home. `PinItemActivity` is exported for both pin actions. `SettingsActivity` is an exported launcher entry of its own. It also checks the queries (launcher intents, the app store, widget providers, browsers and each Settings screen that search lists) and that `PACKAGE_USAGE_STATS` is declared. `QUERY_ALL_PACKAGES` must not be requested.
- `ApplicationIdTest` checks that `MainActivity` lives in `com.paul.launcher`, which is the namespace (no longer the application id), so a package rename does not leave the manifest's `.MainActivity` pointing nowhere. It also checks that the installed package name is `io.github.caprapaul.drawerkin` and that the `PKG=` line of `emulator.sh`, `emulator-smoke.sh` and `install-phone.sh` equals it.

## Build and scripts

### Build environment

The Nix dev shell in `flake.nix` provides everything the build needs: JDK 17, Gradle, and an Android SDK (platforms 35 and 36, build tools 36.0.0, the emulator and an x86_64 system image). It also points Gradle at the SDK's `aapt2`, because the `aapt2` binary Gradle downloads from Maven does not run on NixOS. Run any command inside it with `nix develop -c <command>`, for example `nix develop -c ./gradlew assembleDebug`.

Without Nix, install JDK 17 and an Android SDK with platform 36 and build tools 36.0.0, set `ANDROID_HOME` (or `sdk.dir` in `local.properties`), and run `./gradlew assembleDebug` directly. The `aapt2` override is only needed where Maven's binary does not run.

The build treats warnings as errors: Kotlin has `allWarningsAsErrors`, and lint has `warningsAsErrors = true` (the version-check lints are informational only, so a new release of a library does not fail the build). The release build is minified and resource-shrunk with R8.

### Scripts

| Script | What it does |
| --- | --- |
| `scripts/gate.sh` | The check to pass before a change is done. It runs, in the current directory: `assembleDebug`, `lintDebug`, `testDebugUnitTest`, `assembleRelease` and `:app:minifyReleaseWithR8` inside `nix develop`; then `scripts/check-build-warnings.sh` on the build log; then every `scripts/*-test.sh` that is present; then `git add -N .` and `git diff --check` for whitespace errors, new files included. It exits 0 only when every step passes. `--rerun` is always passed to Gradle, so R8 runs even when the build cache holds its output and its warnings always show. |
| `scripts/check-build-warnings.sh <log>` | Fails when a Gradle log has a line starting with `WARNING:` (AGP, R8, Gradle) or `w: ` (Kotlin). |
| `scripts/emulator.sh [start\|stop] [--window]` | Boots the project's emulator (AVD `launcher-api35`, API 35 x86_64) headless, installs the debug APK and sets it as home; `stop` kills it. `--window` boots it with a window. Every `adb` call is for `emulator-5580`, so the script cannot reach a connected phone. |
| `scripts/emulator-smoke.sh [--keep] [--tour] [--docs]` | Builds the debug APK, boots the emulator, installs and checks that the launcher is the resumed activity, shows its UI and opens the drawer (screenshots in `build/emulator-smoke/`). It holds a lock, so two checkouts never use the emulator at once. See the flags below. |
| `scripts/install-phone.sh` | Builds the release APK and installs it on a phone over `adb`. |
| `scripts/release-workflow-test.sh` | Checks `.github/workflows/release.yml`: `actionlint` (with shellcheck on the `run:` blocks) through `nix run`, the `v*` tag trigger, `contents: write`, and that every `uses:` is pinned to a full commit SHA. |

`emulator-smoke.sh` flags:

- `--keep` leaves the emulator running afterwards; by default it stops it on exit.
- `--tour` after the smoke checks, walks every screen with Theme set to Light and then Dark and saves a PNG of each in `build/emulator-tour/<light|dark>/`.
- `--docs` regenerates the screenshots in `docs/screenshots/` (`home`, `drawer`, `app-box`, `folder`, `search`, `settings`). It seeds the demo layout `scripts/docs-demo-settings.json` (an app box and a folder on Home) into the launcher's preferences and sets Theme to Light. When it finishes, the emulator's own `launcher.xml` comes back (or is removed if there was none) and Theme goes back to Follow system.

`install-phone.sh` builds `assembleRelease`: minified with R8. The release build is signed with the release key when `DRAWERKIN_KEYSTORE` (path to the keystore), `DRAWERKIN_KEYSTORE_PASSWORD`, `DRAWERKIN_KEY_ALIAS` and `DRAWERKIN_KEY_PASSWORD` are all set and non-empty, and with the debug key when none is set; a partial set, or a keystore path that is no file, fails the build. `install-phone.sh` builds without these variables, so its APK is debug-signed: for local installs only, and it installs over a debug build but not over a release-signed install (uninstall first). It picks the phone in this order: `PHONE_SERIAL` from the environment; else the untracked file `.phone.env` in the repo root, which may set the variables below; else the one non-emulator device `adb devices` lists (none or several is an error). It refuses `emulator-*` serials.

| Variable | Meaning |
| --- | --- |
| `PHONE_SERIAL` | The phone's adb serial: `host:port` for wireless debugging, or a USB serial. |
| `PHONE_ADB_HOST` | `host:port` to `adb connect` to first, usually the same as `PHONE_SERIAL`. |
| `PHONE_LAUNCH=1` | Start the launcher after installing. |
| `PHONE_VARIANT` | `release` (the default) or `debug` for the unminified debug build. |

### Releases

Pushing a `v*` tag runs `.github/workflows/release.yml` on GitHub Actions. The workflow checks that the tag minus `v` equals `versionName` in `app/build.gradle.kts` and that the four repository secrets `DRAWERKIN_KEYSTORE_BASE64`, `DRAWERKIN_KEYSTORE_PASSWORD`, `DRAWERKIN_KEY_ALIAS` and `DRAWERKIN_KEY_PASSWORD` are set. It builds `assembleRelease` with the release key, fails if `apksigner` reports the debug certificate, and attaches `drawerkin-<version>.apk` to the GitHub release, with the commit subjects since the previous `v*` tag as notes. A rerun replaces the attached APK. CI builds with the runner's own Android SDK, not Nix. All actions are pinned to full commit SHAs.

How the project is developed is described in the README's Development section.
