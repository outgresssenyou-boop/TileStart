package app.tilestart

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Wraps the system AppWidgetHost so TileStart can embed other apps' widgets. */
class WidgetHostManager(context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host: AppWidgetHost = AppWidgetHost(context.applicationContext, HOST_ID)

    private var listening = false

    /**
     * Start receiving widget updates. Must be paired with [stop] on
     * the activity lifecycle (onStart/onStop): updates a provider
     * sends while the host is stopped are held by the system and
     * replayed by the next startListening() call. A host that never
     * stops looks "listening" to the system even while its process
     * is frozen in the background, so those updates can be marked
     * delivered and never reach the view (stale Duolingo/Photos
     * widgets until the app is force-stopped).
     */
    fun start() {
        if (listening) return
        listening = true
        host.startListening()
    }

    fun stop() {
        if (!listening) return
        listening = false
        host.stopListening()
    }
    fun allocate(): Int = host.allocateAppWidgetId()
    fun delete(id: Int) = host.deleteAppWidgetId(id)
    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)
    fun providerInfoFor(component: ComponentName): AppWidgetProviderInfo? =
        manager.getInstalledProviders().firstOrNull { it.provider == component }
    fun bind(id: Int, provider: ComponentName): Boolean =
        manager.bindAppWidgetIdIfAllowed(id, provider, null)

    /**
     * Opens the widget's configure activity through the host's official
     * API. Some providers (Google Photos is the known case) reject a
     * configure intent built and launched by the app itself, so this is
     * the preferred route; the result comes back to the activity's
     * onActivityResult under [requestCode]. Returns false when the
     * launch itself failed, so the caller can fall back.
     */
    fun startConfigure(activity: Activity, id: Int, requestCode: Int): Boolean =
        runCatching {
            host.startAppWidgetConfigureActivityForResult(
                activity, id, 0, requestCode, null
            )
        }.isSuccess

    companion object {
        const val HOST_ID = 1024
    }
}

@Composable
fun WidgetTileView(
    widgets: WidgetHostManager,
    tile: TileItem,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val info = widgets.info(tile.widgetId) ?: return
    // The AndroidView factory below runs only once, so without this
    // the long-click listener would keep invoking the first
    // composition's lambda (closing over the placement-time tile).
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    BoxWithConstraints(modifier) {
        val wDp = maxWidth.value.toInt()
        val hDp = maxHeight.value.toInt()
        AndroidView(
            factory = { ctx ->
                widgets.host.createView(ctx, tile.widgetId, info).apply {
                    setAppWidget(tile.widgetId, info)
                    setOnLongClickListener {
                        currentOnLongClick()
                        true
                    }
                }
            },
            update = { view ->
                // If Compose reused this host view for a different tile
                // (e.g. after another tile was added or removed), re-bind
                // it to this tile's widget; otherwise it keeps showing
                // the previous tile's widget.
                if (view.appWidgetId != tile.widgetId) {
                    view.setAppWidget(tile.widgetId, info)
                }
                view.updateAppWidgetSize(Bundle(), wDp, hDp, wDp, hDp)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
