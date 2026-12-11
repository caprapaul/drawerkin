# Drawerkin

Drawerkin is an Android home-screen launcher written in Kotlin and Jetpack Compose. Instead of one fixed grid of icons you build your own **drawers**: screens that hold apps, widgets, app boxes and folders wherever you put them, joined by gestures you choose.

<p>
<img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="Drawerkin icon">
</p>

<p>
<img src="docs/screenshots/home.png" width="200" alt="Home drawer">
<img src="docs/screenshots/drawer.png" width="200" alt="Apps drawer">
<img src="docs/screenshots/app-box.png" width="200" alt="An app box">
<img src="docs/screenshots/folder.png" width="200" alt="A folder">
<img src="docs/screenshots/search.png" width="200" alt="Search">
<img src="docs/screenshots/settings.png" width="200" alt="Settings">
</p>

## Features

- [Drawers](docs/USER_GUIDE.md#home-and-drawers): add, arrange and edit your own screens, with a layout grid and an edit mode.
- [Gestures](docs/USER_GUIDE.md#gestures): choose which gesture leads from one drawer to another.
- [App boxes](docs/USER_GUIDE.md#app-boxes): resizable boxes of apps that you can dock or put on a drawer.
- [Folders](docs/USER_GUIDE.md#folders): group apps into folders with their own look and settings.
- [Groups](docs/USER_GUIDE.md#groups): collect apps in groups, including dynamic groups and a Hidden group.
- [Apps and items](docs/USER_GUIDE.md#apps-and-items): app menus, pinned shortcuts, item looks and widgets.
- [Search](docs/USER_GUIDE.md#search): ranked app search, search targets, keyword mode and quick results.
- [Private space and work apps](docs/USER_GUIDE.md#private-space-and-work-apps): private space and work profile apps.
- [Settings](docs/USER_GUIDE.md#settings): themes, backup and the permissions the launcher may ask for.

## Install

Signed APKs are on this repository's [Releases page](../../releases): each release has a `drawerkin-<version>.apk`. Alternatively, [build from source](#build-from-source).

The launcher needs Android 8.0 (API 26) or newer. To make it your home app, press the Home button and choose **Drawerkin** with "Always". If Android doesn't ask, open the Android Settings app, go to **Apps** > **Default apps** and set **Home app** to Drawerkin.

## Build from source

With Nix:

```sh
nix develop -c ./gradlew assembleDebug
```

Without Nix, use Android Studio, or install JDK 17 and the Android SDK (platform 36) and run `./gradlew assembleDebug`.

The APK is `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected phone with:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`scripts/install-phone.sh` builds and installs the release build. It builds without the `DRAWERKIN_*` signing variables, so the APK is signed with the debug key and is for local installs only. The release build is signed with the release key when those variables are set (see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)). A debug-signed build can't be installed over a release-signed install: uninstall first.

Run the unit tests with `./gradlew testDebugUnitTest`, and the full checks with `scripts/gate.sh`. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the rest.

## Documentation

- [User guide](docs/USER_GUIDE.md)
- [Architecture](docs/ARCHITECTURE.md)

## Development

This app is built by AI agents (Claude) through a ticket loop: the owner files work, and agents plan it into tickets, implement, review and merge it. Each commit on the published branch is one merged ticket, titled after it.

## License

Apache License 2.0, see [LICENSE](LICENSE).
