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
- A scrollable feed of widgets, left of the first page
- App search with the keyboard ready, forgiving typos and learning your picks
- App drawer with folders, and apps you can hide
- Your own name and icon for every app
- Swipe gestures, and motion that follows your finger
- Icon packs, icon size and grid size, with a live preview
- Searchable settings
- Import of Nova Launcher backups

| Gesture | Opens |
| --- | --- |
| Swipe up | App search |
| Swipe up on the dock | App drawer |
| Swipe down | Notifications |
| Swipe right on the first page | Widget feed |
| Long press | Menu |
| Pinch | Pages, widgets, wallpaper and settings |

## Build

Needs JDK 21 and the Android 17 (API 37) SDK.

```
./gradlew assembleDebug          # build the app
./gradlew testDebugUnitTest      # unit tests
./gradlew connectedDebugAndroidTest  # tests on a running emulator or phone
```
