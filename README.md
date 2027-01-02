# Launcheroo

A minimal, fast Android launcher for Android 17 and newer.

It has no ads, no tracking and no internet permission.

| Home | Search | Drawer |
| --- | --- | --- |
| ![Home screen](docs/screenshots/home.png) | ![App search](docs/screenshots/search.png) | ![App drawer](docs/screenshots/drawer.png) |

| Folder | Settings | Edit |
| --- | --- | --- |
| ![Open folder](docs/screenshots/folder.png) | ![Settings with live preview](docs/screenshots/settings.png) | ![Editing an app](docs/screenshots/edit.png) |

## Features

- Home pages and a dock without padding, with folders
- Widgets that fill their cells
- App search with the keyboard ready, forgiving typos and learning your picks
- App drawer with folders, and apps you can hide
- Your own name and icon for every app
- Swipe gestures
- Icon packs, icon size and grid size, with a live preview
- Searchable settings
- Import of Nova Launcher backups

| Gesture | Opens |
| --- | --- |
| Swipe up | App search |
| Swipe up on the dock | App drawer |
| Swipe down | Notifications |
| Long press | Menu |

## Build

Needs JDK 21 and the Android 17 (API 37) SDK.

```
./gradlew assembleDebug          # build the app
./gradlew testDebugUnitTest      # unit tests
./gradlew connectedDebugAndroidTest  # tests on a running emulator or phone
```

## Signing

Without keys, a debug build uses Android's own debug key and a release build is unsigned. Set these environment
variables to sign them. Both keystores use the alias `launcheroo`, with one password for the store and the key.

| Variable | Value |
| --- | --- |
| `DEBUG_KEYSTORE`, `RELEASE_KEYSTORE` | Path of the keystore file |
| `DEBUG_KEYSTORE_PASSWORD`, `RELEASE_KEYSTORE_PASSWORD` | Its password |

On GitHub, add the passwords as repository secrets with the same names, and the keystore files as
`DEBUG_KEYSTORE_BASE64` and `RELEASE_KEYSTORE_BASE64`.
