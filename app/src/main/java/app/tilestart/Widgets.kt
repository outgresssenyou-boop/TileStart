package app.tilestart

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Wraps the system AppWidgetHost so TileStart can embed other apps' widgets. */
class WidgetHostManager(context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host: AppWidgetHost = AppWidgetHost(context.applicationContext, HOST_ID)

    fun start() = host.startListening()
    fun stop() = host.stopListening()
    fun allocate(): Int = host.allocateAppWidgetId()
    fun delete(id: Int) = host.deleteAppWidgetId(id)
    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)
    fun providerInfoFor(component: ComponentName): AppWidgetProviderInfo? =
        manager.getInstalledProviders().firstOrNull { it.provider == component }
    fun bind(id: Int, provider: ComponentName): Boolean =
        manager.bindAppWidgetIdIfAllowed(id, provider, null)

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
    BoxWithConstraints(modifier) {
        val wDp = maxWidth.value.toInt()
        val hDp = maxHeight.value.toInt()
        AndroidView(
            factory = { ctx ->
                widgets.host.createView(ctx, tile.widgetId, info).apply {
                    setAppWidget(tile.widgetId, info)
                    setOnLongClickListener {
                        onLongClick()
                        true
                    }
                }
            },
            update = { view ->
                view.updateAppWidgetSize(Bundle(), wDp, hDp, wDp, hDp)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
