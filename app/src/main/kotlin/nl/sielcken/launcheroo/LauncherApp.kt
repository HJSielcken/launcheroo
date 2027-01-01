package nl.sielcken.launcheroo

import android.app.Application
import nl.sielcken.launcheroo.apps.AppRepository

/** Holds what must outlive the activity, so returning home never reloads the app list. */
class LauncherApp : Application() {
    val apps: AppRepository by lazy { AppRepository(this) }
}
