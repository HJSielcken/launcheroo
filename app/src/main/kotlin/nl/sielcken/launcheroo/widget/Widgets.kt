package nl.sielcken.launcheroo.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.UserManager
import android.view.Gravity
import android.view.View
import android.widget.TextView
import nl.sielcken.launcheroo.R
import nl.sielcken.launcheroo.home.HomeGrids
import nl.sielcken.launcheroo.home.WidgetItem

/** Adds widgets to the phone's widget system: permission first, then the widget's own setup screen. */
class Widgets(
    private val activity: Activity,
    /** Starts an activity for a result that comes back through [onBindResult]. */
    private val askPermission: (Intent) -> Unit,
) {
    private class Pending(val id: Int, val info: AppWidgetProviderInfo, val onReady: (WidgetItem) -> Unit, val onCancelled: () -> Unit)

    private val manager = AppWidgetManager.getInstance(activity)
    private val host = WidgetHost(activity.applicationContext)
    private var pending: Pending? = null

    fun start() = host.startListening()
    fun stop() = host.stopListening()

    /** Columns and rows a new widget takes. */
    fun cellsOf(info: AppWidgetProviderInfo, grids: HomeGrids, cellWidth: Float, cellHeight: Float) = Pair(
        cellsFor(info.targetCellWidth, info.minWidth, cellWidth, grids.page.columns),
        cellsFor(info.targetCellHeight, info.minHeight, cellHeight, grids.page.rows),
    )

    fun find(provider: String): AppWidgetProviderInfo? {
        val name = ComponentName.unflattenFromString(provider) ?: return null
        return activity.getSystemService(UserManager::class.java).userProfiles
            .flatMap(manager::getInstalledProvidersForProfile)
            .find { it.provider == name }
    }

    fun setUp(info: AppWidgetProviderInfo, onCancelled: () -> Unit = {}, onReady: (WidgetItem) -> Unit) {
        pending?.let { host.deleteAppWidgetId(it.id) }
        val id = host.allocateAppWidgetId()
        pending = Pending(id, info, onReady, onCancelled)
        if (manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            configure()
        } else {
            askPermission(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
            )
        }
    }

    fun onBindResult(allowed: Boolean) = if (allowed) configure() else cancel()

    private fun configure() {
        val widget = pending ?: return
        val optional = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or
            AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        if (widget.info.configure == null || widget.info.widgetFeatures and optional == optional) return finish()
        try {
            host.startAppWidgetConfigureActivityForResult(activity, widget.id, 0, CONFIGURE_REQUEST, null)
        } catch (_: ActivityNotFoundException) {
            finish()
        } catch (_: SecurityException) {
            finish()
        }
    }

    /** Returns true when the result belonged to a widget's setup screen. */
    fun onActivityResult(request: Int, result: Int): Boolean {
        if (request != CONFIGURE_REQUEST) return false
        if (result == Activity.RESULT_OK) finish() else cancel()
        return true
    }

    private fun finish() {
        val widget = pending ?: return
        widget.onReady(WidgetItem(widget.info.provider.flattenToString(), widget.id))
    }

    private fun cancel() {
        val widget = pending ?: return
        pending = null
        host.deleteAppWidgetId(widget.id)
        widget.onCancelled()
    }

    /** Gives back the ids of widgets that are no longer on the home screen. */
    fun deleteUnused(used: Set<Int>) {
        if (pending?.id in used) pending = null
        host.appWidgetIds.filter { it !in used && it != pending?.id }.forEach(host::deleteAppWidgetId)
    }

    fun createView(context: Context, widget: WidgetItem, onSetUp: () -> Unit): View {
        val info = manager.getAppWidgetInfo(widget.widgetId)
        return if (info != null) host.createView(activity.applicationContext, widget.widgetId, info)
        else placeholder(context, widget, onSetUp)
    }

    private fun placeholder(context: Context, widget: WidgetItem, onSetUp: () -> Unit) = TextView(context).apply {
        val name = find(widget.provider)?.loadLabel(context.packageManager)
            ?: ComponentName.unflattenFromString(widget.provider)?.packageName.orEmpty()
        text = context.getString(R.string.widget_set_up, name)
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(0x80121212.toInt())
        setOnClickListener { onSetUp() }
    }

    private companion object {
        const val CONFIGURE_REQUEST = 100
    }
}
