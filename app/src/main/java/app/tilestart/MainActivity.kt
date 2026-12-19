package app.tilestart

import android.app.Activity
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.BatteryManager
import android.os.Bundle
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import org.json.JSONObject
import java.time.format.DateTimeFormatter

/**
 * Dodge-slide animation spec, hoisted to a single stable instance.
 * Creating a fresh tween on every recomposition hands
 * animateOffsetAsState a new spec mid-flight; reusing one instance
 * keeps the running animation's timing untouched when only the
 * target cell changes.
 */
private val DodgeAnimationSpec = tween<Offset>(
    durationMillis = 280,
    easing = FastOutSlowInEasing
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Lets the system wallpaper show through when the background
        // choice is "wallpaper" (the root draws nothing then). The
        // window background itself must be transparent too, or the
        // wallpaper stays hidden behind it.
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                android.graphics.Color.TRANSPARENT
            )
        )
        requestMaxRefreshRate()
        setContent { TileStartApp() }
    }

    /**
     * Bridge for the widget configure flow: the host API delivers its
     * result to onActivityResult (below), while the add-widget state
     * lives in the TileStartApp composable. The composable registers
     * this handler; it receives the result code.
     */
    var widgetConfigureResultHandler: ((Int) -> Unit)? = null

    @Deprecated("Widget configure results arrive through the host API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            widgetConfigureResultHandler?.invoke(resultCode)
        }
    }

    companion object {
        const val REQUEST_CONFIGURE_WIDGET = 9001
    }

    /**
     * Ask the display for its highest refresh rate (at the current
     * resolution) so drag/dodge animations render at the panel's
     * full rate instead of a 60 Hz cap. This is only a hint: the
     * system may still drop the rate for battery/thermal reasons,
     * and on a 60 Hz panel it changes nothing. minSdk is 30, so
     * Activity.getDisplay() and Display.getSupportedModes() are
     * always available; no version guard needed.
     */
    private fun requestMaxRefreshRate() {
        val disp = display ?: return
        val current = disp.mode
        val maxRate = disp.supportedModes
            .filter {
                it.physicalWidth == current.physicalWidth &&
                    it.physicalHeight == current.physicalHeight
            }
            .maxOfOrNull { it.refreshRate } ?: return
        if (maxRate <= current.refreshRate) return
        val attrs = window.attributes
        attrs.preferredRefreshRate = maxRate
        window.attributes = attrs
    }
}

private fun Drawable.toBitmap(sizePx: Int = 192): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    return bmp
}

/**
 * Outcome of a wallpaper fetch: the bitmap (null on failure) plus a
 * short status string shown in Settings, so a black glass backdrop can
 * be diagnosed on the device itself ("OK (file) 1080x2400",
 * "NG: drawable null", ...).
 */
private data class WallpaperFetch(val bitmap: Bitmap?, val status: String)

/**
 * Current system wallpaper as a bitmap, center-cropped to the screen
 * size. Glass mode draws this inside the app as the backdrop the tiles
 * blur (Compose backdrop effects cannot see the wallpaper behind the
 * window). Two stages: decode the wallpaper file directly, then fall
 * back to drawing WallpaperManager's drawable.
 */
private fun loadWallpaperBitmap(context: Context): WallpaperFetch {
    val wm = WallpaperManager.getInstance(context)
    val dm = context.resources.displayMetrics
    val tw = dm.widthPixels
    val th = dm.heightPixels
    if (tw <= 0 || th <= 0) return WallpaperFetch(null, "NG: screen size 0")

    // Stage 1: decode the wallpaper file itself, downscaled towards
    // the screen size when it is much larger.
    var fileError = "?"
    val fromFile = try {
        val pfd = wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)
        if (pfd == null) {
            fileError = "file null"
            null
        } else {
            pfd.use {
                val full = BitmapFactory.decodeFileDescriptor(it.fileDescriptor)
                if (full == null) {
                    fileError = "decode null"
                    null
                } else if (full.width <= tw * 2 && full.height <= th * 2) {
                    full
                } else {
                    val scale = min(
                        tw.toFloat() / full.width,
                        th.toFloat() / full.height
                    ).coerceAtMost(1f)
                    val scaled = Bitmap.createScaledBitmap(
                        full,
                        (full.width * scale).roundToInt().coerceAtLeast(1),
                        (full.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== full) full.recycle()
                    scaled
                }
            }
        }
    } catch (e: Exception) {
        fileError = "${e.javaClass.simpleName}: ${e.message}"
        null
    }
    if (fromFile != null) {
        return WallpaperFetch(
            fromFile,
            "OK (file) ${fromFile.width}x${fromFile.height}"
        )
    }

    // Stage 2: draw the manager's drawable onto a screen-size bitmap.
    val fromDrawable = try {
        val drawable = wm.drawable
            ?: return WallpaperFetch(
                null,
                "NG: drawable null (file: $fileError)"
            )
        val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        if (iw < 1 || ih < 1) {
            // No usable intrinsic size: solid-color and gradient
            // wallpapers report -1 here, and scaling from a coerced
            // 1x1 produced a garbage (black) bitmap. Stretch over the
            // whole screen instead.
            drawable.setBounds(0, 0, tw, th)
        } else {
            val scale = max(tw.toFloat() / iw, th.toFloat() / ih)
            val sw = (iw * scale).roundToInt().coerceAtLeast(1)
            val sh = (ih * scale).roundToInt().coerceAtLeast(1)
            drawable.setBounds(
                (tw - sw) / 2, (th - sh) / 2, (tw + sw) / 2, (th + sh) / 2
            )
        }
        drawable.draw(canvas)
        bmp
    } catch (e: Exception) {
        return WallpaperFetch(
            null,
            "NG: ${e.javaClass.simpleName}: ${e.message} (file: $fileError)"
        )
    }
    return WallpaperFetch(
        fromDrawable,
        "OK (drawable) ${fromDrawable.width}x${fromDrawable.height}" +
            " (file: $fileError)"
    )
}

@Composable
fun TileStartApp() {
    val context = LocalContext.current
    val appsState = remember { mutableStateOf(AppStore.loadApps(context)) }
    val apps by appsState
    val appsByPkg = remember(apps) { apps.associateBy { it.pkg } }
    val tiles = remember {
        mutableStateListOf<TileItem>().apply { addAll(AppStore.loadTiles(context, apps)) }
    }
    // The all-apps list is a state-driven overlay above the tile
    // screen (below the dock), not a pager page: no swipe navigation.
    var showAppList by remember { mutableStateOf(false) }
    val menuTileKeyState = remember { mutableStateOf<String?>(null) }
    var menuTileKey by menuTileKeyState
    var bgChoice by remember { mutableStateOf(AppStore.loadBg(context)) }
    var showBgDialog by remember { mutableStateOf(false) }
    var tilesDragging by remember { mutableStateOf(false) }
    var lockTiles by remember { mutableStateOf(AppStore.loadLock(context)) }
    // Hoisted so unlocking in Settings can drop straight into edit
    // mode: unlocking is the user saying they want to touch tiles,
    // so making them press the dock edit button afterwards is a
    // wasted step.
    var editMode by remember { mutableStateOf(false) }
    var tiltEnabled by remember { mutableStateOf(AppStore.loadTilt(context)) }
    var showLabels by remember { mutableStateOf(AppStore.loadShowLabels(context)) }
    var showSettings by remember { mutableStateOf(false) }
    var tileStyle by remember {
        mutableStateOf(AppStore.loadTileStyle(context))
    }
    var clearFrame by remember {
        mutableStateOf(AppStore.loadClearFrame(context))
    }
    val glassMode = tileStyle == TILE_STYLE_GLASS
    var launchEffect by remember { mutableStateOf(AppStore.loadEffect(context)) }

    // Back closes the app list before anything else.
    BackHandler(enabled = showAppList) { showAppList = false }

    // ---- Glass mode (frosted tiles) ----
    // Backdrop effects can only blur content drawn inside the app, so
    // glass mode renders the wallpaper itself as the haze source layer
    // instead of showing the system wallpaper through the window.
    val hazeState = rememberHazeState()
    var wallpaper by remember { mutableStateOf<Bitmap?>(null) }
    var wallpaperStatus by remember { mutableStateOf("未取得") }
    var wallpaperRev by remember { mutableStateOf(0) }
    DisposableEffect(glassMode) {
        if (!glassMode) {
            onDispose { }
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    wallpaperRev++
                }
            }
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_WALLPAPER_CHANGED)
            )
            onDispose { context.unregisterReceiver(receiver) }
        }
    }
    // Also re-fetch on every ON_RESUME while glass mode is on: the
    // wallpaper may have been changed while this launcher was in the
    // background (e.g. via Settings or a photo app) and the broadcast
    // above does not always reach us.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, glassMode) {
        if (!glassMode) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    wallpaperRev++
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
    LaunchedEffect(glassMode, wallpaperRev) {
        if (glassMode) {
            // Retry a few times on failure: right after a wallpaper
            // change the fetch can briefly come back empty. And never
            // overwrite a good bitmap with null — the backdrop would
            // lose the wallpaper it already has. Every attempt records
            // its outcome in wallpaperStatus for the Settings screen.
            for (waitMs in longArrayOf(0L, 300L, 800L)) {
                if (waitMs > 0) delay(waitMs)
                val fetch = withContext(Dispatchers.Default) {
                    loadWallpaperBitmap(context)
                }
                wallpaperStatus = fetch.status
                if (fetch.bitmap != null) {
                    wallpaper = fetch.bitmap
                    break
                }
            }
        }
    }
    // The window itself is never touched at runtime: FLAG_SHOW_WALLPAPER
    // and the transparent background are set once in onCreate. Toggling
    // them when glass mode changed left the window opaque afterwards, so
    // the system wallpaper stopped showing through even in non-glass
    // mode. In glass mode the in-app backdrop layer (hazeSource) covers
    // the whole screen opaquely instead, so nothing shows through.

    // ---- Widget hosting ----
    val widgets = remember { WidgetHostManager(context) }
    // Follow the documented AppWidgetHost lifecycle: startListening
    // in onStart, stopListening in onStop. Updates sent while stopped
    // are held by the system and replayed on the next start, so
    // returning home always re-syncs widget views. Starting once and
    // never stopping left stale views on stock devices (Duolingo on
    // Pixel 10a, Google Photos) until a force-stop recreated them.
    DisposableEffect(lifecycleOwner, widgets) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> widgets.start()
                Lifecycle.Event.ON_STOP -> widgets.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            widgets.stop()
        }
    }

    // ---- Custom tiles (.tile definition files) ----
    var customDefs by remember {
        CustomTiles.ensureSamples(context)
        mutableStateOf(CustomTiles.loadDefs(context))
    }
    // Reload on resume (files may have been edited while away) and
    // watch the directory so saving a .tile file reflects at once.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                customDefs = CustomTiles.loadDefs(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val handler = Handler(Looper.getMainLooper())
        val fileObserver = object : FileObserver(
            CustomTiles.dir(context),
            CLOSE_WRITE or CREATE or DELETE or MOVED_FROM or MOVED_TO
        ) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && !path.endsWith(".tile")) return
                handler.post { customDefs = CustomTiles.loadDefs(context) }
            }
        }
        fileObserver.startWatching()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            fileObserver.stopWatching()
        }
    }
    var pendingWidgetId by remember { mutableStateOf(-1) }
    var pendingWidgetPkg by remember { mutableStateOf<String?>(null) }

    fun persist() = AppStore.saveTiles(context, tiles)

    // Keep the launcher list and home tiles in sync with package
    // installs, updates, and uninstalls while TileStart is running.
    // Only ordinary app tiles are pruned: custom (.tile) tiles use a
    // file name in pkg, and widget tiles must survive even when their
    // provider package has no launcher entry in the refreshed list.
    fun refreshInstalledApps() {
        val refreshedApps = AppStore.loadApps(context)
        appsState.value = refreshedApps
        val installedPkgs = refreshedApps.map { it.pkg }.toSet()
        val removedTileKeys = tiles
            .filter { it.kind == TileKind.APP && it.pkg !in installedPkgs }
            .map { it.key }
            .toSet()
        if (removedTileKeys.isEmpty()) return
        tiles.removeAll { it.key in removedTileKeys }
        if (menuTileKeyState.value?.let { it in removedTileKeys } == true) {
            menuTileKeyState.value = null
        }
        persist()
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                // An update first broadcasts PACKAGE_REMOVED with
                // EXTRA_REPLACING=true, then PACKAGE_ADDED/REPLACED.
                // Do not prune the tile during that intermediate step.
                val replacing = intent?.getBooleanExtra(
                    Intent.EXTRA_REPLACING,
                    false
                ) == true
                if (
                    intent?.action == Intent.ACTION_PACKAGE_REMOVED &&
                    replacing
                ) {
                    return
                }
                refreshInstalledApps()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter)
        onDispose { context.unregisterReceiver(receiver) }
    }

    fun finishAddWidget(id: Int) {
        // Prefer the live provider info; fall back to the package captured
        // at pick time so the tile is never dropped silently.
        val info = widgets.info(id)
        val pkg = info?.provider?.packageName ?: pendingWidgetPkg
        if (pkg != null) {
            // Start from the size the provider declares for itself.
            // firstFit scans rows downward without bound, so a spot is
            // always found eventually and the add is never dropped for
            // lack of room; the declared size is what gets placed.
            val chosen = initialWidgetSize(info)
            val (fc, fr) = tiles.firstFit(chosen)
            tiles += TileItem(
                pkg = pkg,
                size = chosen,
                colorIndex = 0,
                widgetId = id,
                col = fc,
                row = fr
            )
            persist()
        } else {
            widgets.delete(id)
            Toast.makeText(
                context,
                "ウィジェットを配置できませんでした",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingWidgetId = -1
        pendingWidgetPkg = null
    }

    fun cancelAddWidget(id: Int, reason: String? = null) {
        if (id >= 0) widgets.delete(id)
        pendingWidgetId = -1
        pendingWidgetPkg = null
        if (reason != null) {
            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        }
    }

    // The host's configure API reports back through the activity's
    // onActivityResult, not an ActivityResultLauncher: forward that
    // result into the add-widget flow here.
    DisposableEffect(Unit) {
        val activity = context as? MainActivity
        activity?.widgetConfigureResultHandler = { resultCode ->
            val id = pendingWidgetId
            if (id >= 0) {
                if (resultCode == Activity.RESULT_OK) finishAddWidget(id)
                else cancelAddWidget(id)
            }
        }
        onDispose {
            if (activity?.widgetConfigureResultHandler != null) {
                activity.widgetConfigureResultHandler = null
            }
        }
    }

    val configLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        if (id >= 0) {
            if (result.resultCode == Activity.RESULT_OK) finishAddWidget(id)
            else cancelAddWidget(id)
        }
    }

    fun proceedToConfigOrFinish(id: Int) {
        val configure: ComponentName? = widgets.info(id)?.configure
        if (configure != null) {
            // Prefer the host's official configure API: some providers
            // (Google Photos' frame-style setup is the reported case)
            // fail with "a problem occurred" when the configure intent
            // is built and launched by the app itself. The result comes
            // back through onActivityResult -> the handler above.
            val activity = context as? Activity
            val launchedByHost = activity != null && widgets.startConfigure(
                activity, id, MainActivity.REQUEST_CONFIGURE_WIDGET
            )
            if (launchedByHost) return
            // Fallback: launch the configure activity ourselves. It must
            // be addressed explicitly by component: an implicit
            // ACTION_APPWIDGET_CONFIGURE intent does not resolve to it.
            // If it still cannot be launched, place the widget anyway
            // instead of dropping the whole add.
            val launched = runCatching {
                configLauncher.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                        .setComponent(configure)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                )
            }.isSuccess
            if (!launched) finishAddWidget(id)
        } else {
            finishAddWidget(id)
        }
    }

    val bindLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        if (id >= 0) {
            when {
                result.resultCode == Activity.RESULT_OK ->
                    proceedToConfigOrFinish(id)
                // Even if the bind screen reports a cancel, the widget may
                // already be bound (e.g. by the picker): proceed if so.
                widgets.info(id) != null -> proceedToConfigOrFinish(id)
                else -> cancelAddWidget(
                    id,
                    "ウィジェットの追加が許可されませんでした"
                )
            }
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            // The user backed out of the picker: clean up silently.
            cancelAddWidget(pendingWidgetId)
            return@rememberLauncherForActivityResult
        }
        // Some pickers do not echo the id back; fall back to the id we
        // allocated before launching the picker.
        val pickedId = result.data
            ?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
        val id = if (pickedId >= 0) pickedId else pendingWidgetId
        if (id < 0) {
            cancelAddWidget(-1, "ウィジェットIDを取得できませんでした")
            return@rememberLauncherForActivityResult
        }
        pendingWidgetId = id
        // getAppWidgetInfo can still be null right after picking on some
        // devices; the result intent may carry the provider instead.
        val extraProvider = result.data?.extras
            ?.get(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER) as? ComponentName
        val info = widgets.info(id)
        val providerInfo = info ?: extraProvider?.let { widgets.providerInfoFor(it) }
        val provider = info?.provider ?: extraProvider
        pendingWidgetPkg = provider?.packageName
        when {
            provider == null ->
                cancelAddWidget(id, "ウィジェット情報を取得できませんでした")
            // If the provider info resolves, the system picker has already
            // bound the widget for us. Do NOT call bind() here: its
            // permission check can return false for an already-bound
            // widget and send us into a bind screen that cancels.
            info != null -> proceedToConfigOrFinish(id)
            widgets.bind(id, provider) -> proceedToConfigOrFinish(id)
            else -> bindLauncher.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                    if (providerInfo != null) {
                        putExtra(
                            AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE,
                            providerInfo.profile
                        )
                    }
                }
            )
        }
    }

    fun startAddWidget() {
        val id = widgets.allocate()
        pendingWidgetId = id
        pickLauncher.launch(
            Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        )
    }

    // ---- Layout export / import (SAF, no permission needed) ----
    // CI debug APKs change signing key per build, so updating means
    // uninstall + reinstall; the backup file restores the layout.
    var pendingImport by remember {
        mutableStateOf<LayoutBackup.Parsed?>(null)
    }

    fun applyImport(parsed: LayoutBackup.Parsed) {
        // Old widget ids are released; imported widgets get fresh ids.
        tiles.forEach { if (it.widgetId >= 0) widgets.delete(it.widgetId) }
        LayoutBackup.writeCustomFiles(context, parsed.customFiles)
        customDefs = CustomTiles.loadDefs(context)
        var droppedWidgets = 0
        val restored = mutableListOf<TileItem>()
        parsed.tiles.forEach { entry ->
            val t = entry.tile
            when (t.kind) {
                TileKind.WIDGET -> {
                    val provider = entry.provider
                    val id = if (provider != null) widgets.allocate() else -1
                    if (provider != null && id >= 0 &&
                        widgets.bind(id, provider)
                    ) {
                        restored += t.copy(
                            pkg = provider.packageName,
                            widgetId = id
                        )
                    } else {
                        if (id >= 0) widgets.delete(id)
                        droppedWidgets++
                    }
                }
                TileKind.APP -> {
                    // Skip apps that are not installed on this device.
                    if (t.pkg in appsByPkg) restored += t
                }
                TileKind.CUSTOM -> restored += t
            }
        }
        tiles.clear()
        tiles.addAll(restored)
        persist()
        parsed.lockTiles?.let {
            lockTiles = it
            AppStore.saveLock(context, it)
            editMode = !it
        }
        parsed.tiltEnabled?.let {
            tiltEnabled = it
            AppStore.saveTilt(context, it)
        }
        parsed.tileStyle?.let {
            tileStyle = it
            AppStore.saveTileStyle(context, it)
        }
        parsed.clearFrame?.let {
            clearFrame = it
            AppStore.saveClearFrame(context, it)
        }
        parsed.launchEffect?.let {
            launchEffect = it
            AppStore.saveEffect(context, it)
        }
        val message = if (droppedWidgets > 0) {
            "配置を復元しました（ウィジェット" + droppedWidgets +
                "件は再追加が必要です）"
        } else {
            "配置を復元しました"
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val json = LayoutBackup.exportJson(context, tiles) { t ->
                    widgets.info(t.widgetId)?.provider
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("openOutputStream returned null")
            }.isSuccess
            Toast.makeText(
                context,
                if (ok) "配置をエクスポートしました"
                else "エクスポートに失敗しました",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val parsed = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    LayoutBackup.parse(
                        input.readBytes().toString(Charsets.UTF_8)
                    )
                }
            }.getOrNull()
            if (parsed != null) {
                pendingImport = parsed
            } else {
                Toast.makeText(
                    context,
                    "読み込めないファイルです",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun launch(pkg: String) {
        if (pkg.startsWith("http://") || pkg.startsWith("https://")) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(pkg))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .then(
                if (glassMode || bgChoice == BG_WALLPAPER) Modifier
                else Modifier.background(Color(BgColors[bgChoice]))
            )
    ) {
        if (glassMode) {
            // Backdrop for the frosted tiles: the wallpaper (or the
            // chosen background color), drawn in-app as the haze
            // source layer behind everything else.
            Box(
                Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState)
            ) {
                val wp = wallpaper
                if (bgChoice != BG_WALLPAPER) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(BgColors[bgChoice]))
                    )
                } else if (wp != null) {
                    Image(
                        wp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                // When the fetch failed (wp == null) draw nothing here:
                // the window is transparent, so the real system
                // wallpaper shows through instead of a black fill.
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            StartScreen(
                tiles = tiles,
                appsByPkg = appsByPkg,
                widgets = widgets,
                customDefs = customDefs,
                onTileClick = { tile ->
                    if (tile.kind == TileKind.CUSTOM) {
                        val tap = customDefs[tile.pkg]?.tapPkg.orEmpty()
                        if (tap.isNotEmpty()) launch(tap)
                    } else {
                        launch(tile.pkg)
                    }
                },
                onTileLongClick = { menuTileKey = it.key },
                onToggleApps = { showAppList = !showAppList },
                showAppList = showAppList,
                onCloseAppList = { showAppList = false },
                appListContent = {
                    AppListScreen(
                        apps = apps,
                        customDefs = customDefs.values.toList(),
                        pinnedCustom = tiles
                            .filter { it.kind == TileKind.CUSTOM }
                            .map { it.pkg }.toSet(),
                        onPinCustom = { def ->
                            // Panel lock: no adding tiles from the
                            // app list either (guarded here as well
                            // as in the list UI).
                            if (!lockTiles && tiles.none {
                                    it.kind == TileKind.CUSTOM &&
                                        it.pkg == def.fileName
                                }
                            ) {
                                val (fc, fr) = tiles.firstFit(def.size)
                                tiles += TileItem(
                                    pkg = def.fileName,
                                    size = def.size,
                                    colorIndex = def.colorIndex,
                                    col = fc,
                                    row = fr,
                                    kind = TileKind.CUSTOM
                                )
                                persist()
                            }
                            if (!lockTiles) showAppList = false
                        },
                        backgroundColor = if (bgChoice == BG_WALLPAPER) {
                            Color(0xFF101418)
                        } else {
                            Color(BgColors[bgChoice])
                        },
                        pinned = tiles.map { it.pkg }.toSet(),
                        onAppClick = { launch(it.pkg) },
                        onPin = { app ->
                            if (!lockTiles) {
                            val (fc, fr) = tiles.firstFit(TileSize.MEDIUM)
                            tiles += TileItem(
                                pkg = app.pkg,
                                size = TileSize.MEDIUM,
                                colorIndex = 0,
                                col = fc,
                                row = fr
                            )
                            persist()
                            showAppList = false
                            }
                        },
                        // Clear of the dock and its tap dead zone.
                        bottomPadding = 112.dp,
                        locked = lockTiles
                    )
                },
                onAddWidget = {
                    showAppList = false
                    startAddWidget()
                },
                onShowBackground = { showBgDialog = true },
                locked = lockTiles,
                editMode = editMode,
                onEditModeChange = { editMode = it },
                tiltEnabled = tiltEnabled,
                showLabels = showLabels,
                tileStyle = tileStyle,
                clearFrame = clearFrame,
                launchEffect = launchEffect,
                hazeState = hazeState,
                onShowSettings = {
                    showAppList = false
                    showSettings = true
                },
                onRelocate = { tile, c, r ->
                    val i = tiles.indexOfFirst { it.key == tile.key }
                    if (i >= 0) tiles[i] = tiles[i].copy(col = c, row = r)
                },
                onPersist = { persist() },
                onDraggingChanged = { tilesDragging = it }
            )
        }
    }

    if (showSettings) {
        SettingsScreen(
            lockTiles = lockTiles,
            onLockChange = {
                lockTiles = it
                AppStore.saveLock(context, it)
                // Unlocking means "let me touch the tiles": enter
                // edit mode right away so home is editable on
                // return. Locking leaves edit mode as before.
                editMode = !it
            },
            tiltEnabled = tiltEnabled,
            onTiltChange = {
                tiltEnabled = it
                AppStore.saveTilt(context, it)
            },
            showLabels = showLabels,
            onShowLabelsChange = {
                showLabels = it
                AppStore.saveShowLabels(context, it)
            },
            tileStyle = tileStyle,
            onTileStyleChange = {
                tileStyle = it
                AppStore.saveTileStyle(context, it)
            },
            clearFrame = clearFrame,
            onClearFrameChange = {
                clearFrame = it
                AppStore.saveClearFrame(context, it)
            },
            launchEffect = launchEffect,
            onEffectChange = {
                launchEffect = it
                AppStore.saveEffect(context, it)
            },
            wallpaperStatus = wallpaperStatus,
            onShowBackground = {
                showSettings = false
                showBgDialog = true
            },
            onExportLayout = {
                exportLauncher.launch("tilestart-layout.json")
            },
            onImportLayout = {
                importLauncher.launch(
                    arrayOf("application/json", "text/plain", "*/*")
                )
            },
            onClose = { showSettings = false }
        )
    }

    pendingImport?.let { parsed ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("配置をインポート") },
            text = {
                Text(
                    "現在のタイル配置と設定を、ファイルの内容で" +
                        "上書きします。よろしいですか？"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    showSettings = false
                    applyImport(parsed)
                }) { Text("上書きする") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) {
                    Text("キャンセル")
                }
            }
        )
    }

    menuTileKey?.let { key ->
        // Resolve the tile fresh from the current list; never act on a
        // snapshot captured when the menu was opened. A stale snapshot
        // made resize target the placement-time tile, so it visibly
        // applied only once per session.
        val tile = tiles.firstOrNull { it.key == key }
        if (tile != null) {
            TileMenuDialog(
                tile = tile,
                isWidget = tile.widgetId >= 0,
                locked = lockTiles,
                onDismiss = { menuTileKey = null },
                onResize = { newSize ->
                    val index = tiles.indexOfFirst { it.key == key }
                    if (!lockTiles && index >= 0) {
                        val current = tiles[index]
                        val resized = current.copy(size = newSize)
                        val fitsHere = resized.col + resized.size.colSpan <= 6 &&
                            tiles.isAreaFree(
                                resized.col, resized.row, resized.size,
                                setOf(current.key)
                            )
                        if (fitsHere) {
                            tiles[index] = resized
                        } else {
                            val others = tiles.filter { it.key != current.key }
                            val (fc, fr) = others.firstFit(resized.size)
                            tiles[index] = resized.copy(col = fc, row = fr)
                        }
                        persist()
                    }
                    menuTileKey = null
                },
                onRecolor = { idx ->
                    val index = tiles.indexOfFirst { it.key == key }
                    if (!lockTiles && index >= 0) {
                        tiles[index] = tiles[index].copy(colorIndex = idx)
                        persist()
                    }
                    menuTileKey = null
                },
                onUnpin = {
                    val index = tiles.indexOfFirst { it.key == key }
                    if (!lockTiles && index >= 0) {
                        val current = tiles[index]
                        if (current.widgetId >= 0) widgets.delete(current.widgetId)
                        tiles.removeAt(index)
                        persist()
                    }
                    menuTileKey = null
                },
                tapTarget = if (tile.kind == TileKind.CUSTOM) customDefs[tile.pkg]?.tapPkg ?: "" else null,
                onSetTap = { value ->
                    val dir = CustomTiles.dir(context)
                    dir.mkdirs()
                    val f = java.io.File(dir, tile.pkg)
                    val lines = if (f.exists()) f.readLines().filterNot { it.trim().lowercase().startsWith("tap=") } else listOf("type=weather", "title=天気")
                    f.writeText((lines + ("tap=" + value)).joinToString("\n") + "\n")
                    customDefs = CustomTiles.loadDefs(context)
                    // Verify by reading back: only claim success when
                    // the reloaded definition actually holds the value.
                    val ok = customDefs[tile.pkg]?.tapPkg == value
                    Toast.makeText(
                        context,
                        if (ok) "タップ先を保存しました"
                        else "保存を確認できませんでした（" + f.name + "）",
                        Toast.LENGTH_LONG
                    ).show()
                    menuTileKey = null
                },
                bodyTarget = if (tile.kind == TileKind.CUSTOM && customDefs[tile.pkg]?.type == "text") customDefs[tile.pkg]?.body ?: "" else null,
                onSetBody = { value ->
                    val dir = CustomTiles.dir(context); dir.mkdirs()
                    val f = java.io.File(dir, tile.pkg)
                    val lines = if (f.exists()) f.readLines().filterNot { it.trim().lowercase().startsWith("body=") } else listOf("type=text", "title=メモ")
                    f.writeText((lines + ("body=" + value.replace("\n", "\\n"))).joinToString("\n") + "\n")
                    customDefs = CustomTiles.loadDefs(context)
                    val ok = customDefs[tile.pkg]?.body?.trim() == value.trim()
                    Toast.makeText(
                        context,
                        if (ok) "メモを保存しました"
                        else "保存を確認できませんでした（" + f.name + "）",
                        Toast.LENGTH_LONG
                    ).show()
                    menuTileKey = null
                }
            )
        }
    }

    if (showBgDialog) {
        BackgroundDialog(
            current = bgChoice,
            onPick = { idx ->
                bgChoice = idx
                AppStore.saveBg(context, idx)
                showBgDialog = false
            },
            onDismiss = { showBgDialog = false }
        )
    }
}

/** Dock icon button: simple white line icons drawn on a Canvas. */
@Composable
fun DockButton(
    kind: Int,
    editActive: Boolean,
    onClick: () -> Unit,
    dimmed: Boolean = false
) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            // Dimmed = locked out: no click, no ripple.
            .clickable(enabled = !dimmed, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(26.dp)) {
            val white =
                if (dimmed) Color.White.copy(alpha = 0.35f) else Color.White
            val stroke = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
            when (kind) {
                0 -> {
                    // App list: 3x3 dot grid.
                    val r = 2.2.dp.toPx()
                    for (i in 0..2) {
                        for (j in 0..2) {
                            drawCircle(
                                white,
                                r,
                                Offset(
                                    size.width * (0.22f + 0.28f * i),
                                    size.height * (0.22f + 0.28f * j)
                                )
                            )
                        }
                    }
                }
                1 -> {
                    // Add widget: plus inside a rounded square.
                    drawRoundRect(
                        white,
                        style = stroke,
                        cornerRadius = CornerRadius(5.dp.toPx())
                    )
                    val cx = size.width / 2
                    val cy = size.height / 2
                    val a = 5.dp.toPx()
                    drawLine(
                        white,
                        Offset(cx - a, cy),
                        Offset(cx + a, cy),
                        stroke.width,
                        StrokeCap.Round
                    )
                    drawLine(
                        white,
                        Offset(cx, cy - a),
                        Offset(cx, cy + a),
                        stroke.width,
                        StrokeCap.Round
                    )
                }
                2 -> {
                    // Background: picture icon (frame, sun, mountains).
                    drawRoundRect(
                        white,
                        style = stroke,
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    drawCircle(
                        white,
                        2.4.dp.toPx(),
                        Offset(size.width * 0.34f, size.height * 0.34f)
                    )
                    val path = Path().apply {
                        moveTo(size.width * 0.14f, size.height * 0.82f)
                        lineTo(size.width * 0.42f, size.height * 0.52f)
                        lineTo(size.width * 0.58f, size.height * 0.68f)
                        lineTo(size.width * 0.70f, size.height * 0.56f)
                        lineTo(size.width * 0.86f, size.height * 0.82f)
                        close()
                    }
                    drawPath(path, white)
                }
                4 -> {
                    // Settings: three slider rows with knobs.
                    val rows = listOf(0.28f to 0.62f, 0.52f to 0.36f, 0.76f to 0.58f)
                    for ((fy, knob) in rows) {
                        val y = size.height * fy
                        drawLine(
                            white,
                            Offset(size.width * 0.12f, y),
                            Offset(size.width * 0.88f, y),
                            stroke.width,
                            StrokeCap.Round
                        )
                        drawCircle(
                            white,
                            3.4.dp.toPx(),
                            Offset(size.width * knob, y)
                        )
                    }
                }
                else -> {
                    if (editActive) {
                        // Done: check mark.
                        val path = Path().apply {
                            moveTo(size.width * 0.18f, size.height * 0.55f)
                            lineTo(size.width * 0.42f, size.height * 0.78f)
                            lineTo(size.width * 0.84f, size.height * 0.28f)
                        }
                        drawPath(path, white, style = stroke)
                    } else {
                        // Edit: pencil outline.
                        val path = Path().apply {
                            moveTo(size.width * 0.22f, size.height * 0.78f)
                            lineTo(size.width * 0.30f, size.height * 0.58f)
                            lineTo(size.width * 0.72f, size.height * 0.20f)
                            lineTo(size.width * 0.80f, size.height * 0.28f)
                            lineTo(size.width * 0.38f, size.height * 0.86f)
                            close()
                        }
                        drawPath(path, white, style = stroke)
                    }
                }
            }
        }
    }
}

/** Full-screen settings overlay (opened from the dock gear icon). */
@Composable
fun SettingsScreen(
    lockTiles: Boolean,
    onLockChange: (Boolean) -> Unit,
    tiltEnabled: Boolean,
    onTiltChange: (Boolean) -> Unit,
    showLabels: Boolean,
    onShowLabelsChange: (Boolean) -> Unit,
    tileStyle: Int,
    onTileStyleChange: (Int) -> Unit,
    clearFrame: Int,
    onClearFrameChange: (Int) -> Unit,
    launchEffect: Int,
    onEffectChange: (Int) -> Unit,
    wallpaperStatus: String,
    onShowBackground: () -> Unit,
    onExportLayout: () -> Unit = {},
    onImportLayout: () -> Unit = {},
    onClose: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF202020))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) {
                    Text("← 戻る", color = Color.White, fontSize = 16.sp)
                }
                Text(
                    "設定",
                    color = Color.White,
                    fontSize = 20.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "パネルを固定する",
                        color = Color.White,
                        fontSize = 16.sp
                    )
                    Text(
                        "編集モードに入れなくなり、タイルが動かなくなります。" +
                            "解除するとそのまま編集モードに入ります",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
                Switch(checked = lockTiles, onCheckedChange = onLockChange)
            }
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "傾き3Dエフェクト",
                        color = Color.White,
                        fontSize = 16.sp
                    )
                    Text(
                        "端末の傾きでタイルが傾いて厚みが見えます",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
                Switch(checked = tiltEnabled, onCheckedChange = onTiltChange)
            }
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "アプリ名を表示する",
                        color = Color.White,
                        fontSize = 16.sp
                    )
                    Text(
                        "オフにするとタイルのアイコン名が消えます",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
                Switch(checked = showLabels, onCheckedChange = onShowLabelsChange)
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "タイルの表示",
                color = Color.White,
                fontSize = 16.sp
            )
            Text(
                "ガラスはすりガラス状に背面がぼけて透け、" +
                    "透明は塗りなしで枠だけになり背景がそのまま出ます",
                color = Color.Gray,
                fontSize = 12.sp
            )
            TileStyleLabels.forEachIndexed { index, label ->
                TextButton(onClick = { onTileStyleChange(index) }) {
                    Text(
                        (if (index == tileStyle) "● " else "○ ") + label,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                }
            }
            if (tileStyle == TILE_STYLE_CLEAR) {
                Text(
                    "透明タイルの枠の色",
                    color = Color.White,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(start = 16.dp)
                )
                Text(
                    "明るい背景では黒枠にすると文字も黒くなります",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 16.dp)
                )
                ClearFrameLabels.forEachIndexed { index, label ->
                    TextButton(
                        onClick = { onClearFrameChange(index) },
                        modifier = Modifier.padding(start = 16.dp)
                    ) {
                        Text(
                            (if (index == clearFrame) "● " else "○ ") +
                                label,
                            color = Color.White,
                            fontSize = 16.sp
                        )
                    }
                }
            }
            Text(
                "壁紙の取り込み：$wallpaperStatus",
                color = Color.Gray,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "起動エフェクト",
                color = Color.White,
                fontSize = 16.sp
            )
            Text(
                "タイルをタップしたときの演出と起動タイミング",
                color = Color.Gray,
                fontSize = 12.sp
            )
            LaunchEffectLabels.forEachIndexed { index, label ->
                TextButton(onClick = { onEffectChange(index) }) {
                    Text(
                        (if (index == launchEffect) "● " else "○ ") + label,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = onShowBackground) {
                Text(
                    "背景を選ぶ（色・壁紙）",
                    color = Color.White,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "配置のバックアップ",
                color = Color.White,
                fontSize = 16.sp
            )
            Text(
                "タイル配置・設定・自作タイル定義をファイルに保存／復元します。" +
                    "再インストール後の復元用です",
                color = Color.Gray,
                fontSize = 12.sp
            )
            TextButton(onClick = onExportLayout) {
                Text(
                    "配置をエクスポート",
                    color = Color.White,
                    fontSize = 16.sp
                )
            }
            TextButton(onClick = onImportLayout) {
                Text(
                    "配置をインポート",
                    color = Color.White,
                    fontSize = 16.sp
                )
            }
        }
    }
}

@Composable
fun BackgroundDialog(
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("背景") },
        text = {
            Column {
                // Wrap the swatches: a single Row of all colors is
                // wider than the dialog, so the later (brighter)
                // colors were pushed off-screen and unreachable.
                for (rowColors in BgColors.chunked(5)) {
                    Row {
                        for (argb in rowColors) {
                            val idx = BgColors.indexOf(argb)
                            Box(
                                Modifier
                                    .size(52.dp)
                                    .padding(5.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        if (idx == current) 3.dp else 1.dp,
                                        if (idx == current) Color.White
                                        else Color.Gray,
                                        CircleShape
                                    )
                                    .clickable { onPick(idx) }
                            )
                        }
                    }
                }
                TextButton(onClick = { onPick(BG_WALLPAPER) }) {
                    Text(
                        if (current == BG_WALLPAPER) "● 壁紙（システムの壁紙）"
                        else "○ 壁紙（システムの壁紙）"
                    )
                }
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SET_WALLPAPER)
                    context.startActivity(
                        Intent.createChooser(intent, "壁紙を変更")
                    )
                }) {
                    Text("壁紙を変更する")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartScreen(
    tiles: List<TileItem>,
    appsByPkg: Map<String, AppInfo>,
    widgets: WidgetHostManager,
    customDefs: Map<String, CustomTileDef> = emptyMap(),
    onTileClick: (TileItem) -> Unit,
    onTileLongClick: (TileItem) -> Unit,
    onToggleApps: () -> Unit,
    showAppList: Boolean,
    onCloseAppList: () -> Unit,
    appListContent: @Composable () -> Unit,
    onAddWidget: () -> Unit,
    onShowBackground: () -> Unit,
    onRelocate: (TileItem, Int, Int) -> Unit,
    onPersist: () -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    locked: Boolean,
    editMode: Boolean,
    onEditModeChange: (Boolean) -> Unit,
    tiltEnabled: Boolean,
    showLabels: Boolean,
    tileStyle: Int,
    clearFrame: Int,
    launchEffect: Int,
    hazeState: HazeState,
    onShowSettings: () -> Unit
) {
    val glassMode = tileStyle == TILE_STYLE_GLASS
    val clearMode = tileStyle == TILE_STYLE_CLEAR
    // Clear-mode frame and the text drawn inside it share the
    // chosen tone: a black frame is for bright backgrounds, where
    // white labels would wash out, so the text goes black too.
    val clearFrameColor = if (clearFrame == CLEAR_FRAME_BLACK) {
        Color.Black.copy(alpha = 0.55f)
    } else {
        Color.White.copy(alpha = 0.55f)
    }
    val clearContentColor = if (clearFrame == CLEAR_FRAME_BLACK) {
        Color.Black
    } else {
        Color.White
    }
    // Launch effect: on tap, tiles animate away (style depends on
    // launchEffect) and the app launches partway through the animation
    // instead of after it, so the tap feels responsive.
    val flip = remember { Animatable(0f) }
    val flipScope = rememberCoroutineScope()
    var flipping by remember { mutableStateOf(false) }
    var flipKey by remember { mutableStateOf<String?>(null) }
    var flipJob by remember { mutableStateOf<Job?>(null) }
    // Bumped on every ON_RESUME to recreate the frost plates (see
    // the key() around FrostLayer below), forcing Haze to recapture
    // its backdrop instead of reusing the pre-transition capture.
    var frostEpoch by remember { mutableStateOf(0) }

    // The app launches partway through the effect, so the activity
    // stops with flip mid-animation (or the animation finishes in
    // the background and snaps back unseen). Either way, on return
    // the frost plates can keep a stale backdrop capture from the
    // translated/rotated position, seen as vertical streaks that
    // never repaint. Reset the effect as soon as we stop, and on
    // resume reset again plus force a frost recapture. This covers
    // every effect style, since they all share the flip progress.
    val flipLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(flipLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP ||
                event == Lifecycle.Event.ON_RESUME
            ) {
                flipJob?.cancel()
                flipJob = null
                flipping = false
                flipKey = null
                flipScope.launch { flip.snapTo(0f) }
                if (event == Lifecycle.Event.ON_RESUME) frostEpoch++
            }
        }
        flipLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { flipLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun onTileTap(tile: TileItem) {
        // Display-only custom tile (no tap= package): do nothing,
        // except a text (memo) tile, where a tap opens the editor
        // (the long-press menu) so it can be written casually.
        // Running the launch effect with nothing to launch leaves
        // the tiles flipped away with no transition.
        if (tile.kind == TileKind.CUSTOM &&
            customDefs[tile.pkg]?.tapPkg.isNullOrEmpty()
        ) {
            if (customDefs[tile.pkg]?.type == "text") {
                onTileLongClick(tile)
            }
            return
        }
        if (launchEffect == EFFECT_NONE) {
            onTileClick(tile)
            return
        }
        if (flipping) return
        flipping = true
        flipKey = tile.key
        val (totalMs, launchAt) = when (launchEffect) {
            EFFECT_SINGLE -> 260 to 0.7f
            // Fade & zoom runs longer than the others: at 320 ms
            // each tile's share of the cascade was over before
            // the shrink/fade registered. Launch a bit past
            // halfway so the effect is visible before the app
            // takes over.
            EFFECT_FADE -> 500 to 0.6f
            EFFECT_SLIDE -> 360 to 0.5f
            EFFECT_WP -> 520 to 0.55f
            else -> 550 to 0.5f // EFFECT_TURNSTILE
        }
        flipJob = flipScope.launch {
            launch {
                snapshotFlow { flip.value }.first { it >= launchAt }
                onTileClick(tile)
            }
            flip.animateTo(
                1f,
                tween(durationMillis = totalMs, easing = FastOutSlowInEasing)
            )
            delay(350)
            flip.snapTo(0f)
            flipping = false
            flipKey = null
        }
    }

    // ---- Free-placement drag state ----
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragVisual by remember { mutableStateOf(Offset.Zero) }
    var dragStartCol by remember { mutableStateOf(0) }
    var dragStartRow by remember { mutableStateOf(0) }
    // Snapped drop cell, updated in dragBy with hysteresis (see
    // there) instead of plain rounding, so hovering on a cell
    // boundary does not flip the preview back and forth.
    var snapCol by remember { mutableStateOf(0) }
    var snapRow by remember { mutableStateOf(0) }
    var dragDistance by remember { mutableStateOf(0f) }
    var dragStartTime by remember { mutableStateOf(0L) }
    // Edit mode state is hoisted to the caller (unlocking in
    // Settings enters it directly). It covers widget tiles with
    // our own touch surface: many widgets swallow long-presses,
    // so their menu cannot rely on it.

    // Locking (from settings) also drops edit mode immediately.
    LaunchedEffect(locked) {
        if (locked) onEditModeChange(false)
    }

    // App list slide: 0 = fully open, 1 = slid below the screen.
    // The list stays composed while it slides down (mounted flag),
    // then leaves composition. The slide value is read only inside
    // graphicsLayer (draw phase), so animating it does not
    // recompose the tile grid underneath.
    var appListMounted by remember { mutableStateOf(false) }
    val appListSlide = animateFloatAsState(
        targetValue = if (showAppList) 0f else 1f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "appListSlide"
    )
    LaunchedEffect(showAppList) {
        if (showAppList) {
            appListMounted = true
        } else if (appListMounted) {
            delay(280)
            appListMounted = false
        }
    }

    // Device tilt (accelerometer), calibrated to the first reading and
    // low-passed. Drives the tiles' 3D tilt and the fake thickness edge.
    // Kept in float states that are read only inside graphicsLayer /
    // offset lambdas (draw and layout phases), so sensor updates do
    // NOT recompose the whole grid every tick.
    val tiltXState = remember { mutableFloatStateOf(0f) }
    val tiltYState = remember { mutableFloatStateOf(0f) }
    val sensorContext = LocalContext.current
    DisposableEffect(tiltEnabled) {
        if (!tiltEnabled) {
            tiltXState.floatValue = 0f
            tiltYState.floatValue = 0f
            onDispose { }
        } else {
        val sm = sensorContext.getSystemService(Context.SENSOR_SERVICE)
            as SensorManager
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var neutralPitch: Float? = null
        var neutralRoll: Float? = null
        var curX = 0f
        var curY = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val gx = e.values[0]
                val gy = e.values[1]
                val gz = e.values[2]
                val pitch = Math.toDegrees(
                    atan2(gy.toDouble(), gz.toDouble())
                ).toFloat()
                val roll = Math.toDegrees(
                    atan2(gx.toDouble(), gz.toDouble())
                ).toFloat()
                if (neutralPitch == null) {
                    neutralPitch = pitch
                    neutralRoll = roll
                } else {
                    // Slowly track the holding pose. Without this, a
                    // neutral captured while the phone lay flat leaves
                    // one axis saturated at the clamp (no visible tilt).
                    neutralPitch =
                        neutralPitch!! + (pitch - neutralPitch!!) * 0.003f
                    neutralRoll =
                        neutralRoll!! + (roll - neutralRoll!!) * 0.003f
                }
                // Pitch gets a gain: forward/back tilt reads weaker
                // than roll on a flat tile, so scale it up a little.
                val targetX = ((pitch - (neutralPitch ?: pitch)) * 1.3f)
                    .coerceIn(-13f, 13f)
                val targetY = ((roll - (neutralRoll ?: roll)))
                    .coerceIn(-13f, 13f)
                curX += (targetX - curX) * 0.2f
                curY += (targetY - curY) * 0.2f
                tiltXState.floatValue = curX
                tiltYState.floatValue = curY
            }

            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (accel != null) {
            sm.registerListener(
                listener,
                accel,
                SensorManager.SENSOR_DELAY_GAME
            )
        }
        onDispose { sm.unregisterListener(listener) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val padDp = 10.dp
            val padTopDp = 18.dp
            val gapDp = 6.dp
            val cellDp = (maxWidth - padDp * 2 - gapDp * 5) / 6
            val cellPx = with(density) { cellDp.toPx() }
            val gapPx = with(density) { gapDp.toPx() }
            val padPx = with(density) { padDp.toPx() }
            val padTopPx = with(density) { padTopDp.toPx() }
            val unitPx = cellPx + gapPx

            fun cellOffset(col: Int, row: Int): Offset =
                Offset(padPx + col * unitPx, padTopPx + row * unitPx)

            fun tileWidth(size: TileSize) =
                cellDp * size.colSpan + gapDp * (size.colSpan - 1)

            fun tileHeight(size: TileSize) =
                cellDp * size.rowSpan + gapDp * (size.rowSpan - 1)

            fun snappedCell(tile: TileItem): Pair<Int, Int> =
                snapCol.coerceIn(0, 6 - tile.size.colSpan) to
                    snapRow.coerceAtLeast(0)

            fun currentTile(key: String): TileItem? =
                tiles.firstOrNull { it.key == key }

            fun beginDrag(key: String) {
                val tile = currentTile(key) ?: return
                dragKey = key
                dragStartCol = tile.col
                dragStartRow = tile.row
                snapCol = tile.col
                snapRow = tile.row
                dragVisual = cellOffset(tile.col, tile.row)
                dragDistance = 0f
                dragStartTime = System.currentTimeMillis()
                onDraggingChanged(true)
            }

            fun dragBy(amount: Offset) {
                dragVisual += amount
                dragDistance += amount.getDistance()
                // Hysteresis: the snapped cell only changes once the
                // tile's top-left passes the midpoint between cells
                // by a margin (0.5 + 0.12 cells), so finger jitter
                // on a boundary cannot flip the dodge preview (and
                // the tiles animating to it) back and forth.
                val tile = dragKey?.let { currentTile(it) } ?: return
                val fx = (dragVisual.x - padPx) / unitPx
                val fy = (dragVisual.y - padTopPx) / unitPx
                var c = snapCol
                while (fx > c + 0.62f) c++
                while (fx < c - 0.62f) c--
                snapCol = c.coerceIn(0, 6 - tile.size.colSpan)
                var r = snapRow
                while (fy > r + 0.62f) r++
                while (fy < r - 0.62f) r--
                snapRow = r.coerceAtLeast(0)
            }

            fun cancelDrag() {
                dragKey = null
                onDraggingChanged(false)
            }

            // Sequential-shift proposal (iOS-style): walk the dragged
            // tile from its start cell to the drop cell one cell at a
            // time (horizontal leg first, then vertical). Each tile the
            // dragged tile steps onto slides back toward the vacated
            // start by the dragged tile's span along that axis, so
            // tiles between start and target shuffle along in order
            // instead of one tile swapping all the way back. With
            // a b c in a row, dragging c onto b gives a c b, and
            // continuing onto a gives c a b: b stays put on the second
            // step rather than snapping back to the middle. Returns
            // the changed positions (dragged tile included), or null
            // when the result would be inconsistent (out of bounds or
            // overlapping, e.g. a small tile stepping onto a larger
            // one); callers then fall back to push / swap. Pure, like
            // pushProposal, so preview and drop share the result.
            fun shiftProposal(
                dragged: TileItem,
                tc: Int,
                tr: Int
            ): Map<String, Pair<Int, Int>>? {
                if (tc == dragStartCol && tr == dragStartRow) return null
                val positions = tiles.associate {
                    it.key to (it.col to it.row)
                }.toMutableMap()
                var curCol = dragStartCol
                var curRow = dragStartRow
                while (curCol != tc || curRow != tr) {
                    val stepCol = when {
                        curCol < tc -> 1
                        curCol > tc -> -1
                        else -> 0
                    }
                    val stepRow = if (stepCol != 0) 0 else when {
                        curRow < tr -> 1
                        curRow > tr -> -1
                        else -> 0
                    }
                    val nextCol = curCol + stepCol
                    val nextRow = curRow + stepRow
                    val overlapped = tiles.filter { t ->
                        t.key != dragged.key && rectsOverlap(
                            positions.getValue(t.key).first,
                            positions.getValue(t.key).second,
                            t.size,
                            nextCol, nextRow, dragged.size
                        )
                    }
                    for (t in overlapped) {
                        val (c, r) = positions.getValue(t.key)
                        positions[t.key] =
                            (c - stepCol * dragged.size.colSpan) to
                                (r - stepRow * dragged.size.rowSpan)
                    }
                    curCol = nextCol
                    curRow = nextRow
                    positions[dragged.key] = curCol to curRow
                }
                for (t in tiles) {
                    val (c, r) = positions.getValue(t.key)
                    if (c < 0 || r < 0 || c + t.size.colSpan > 6) {
                        return null
                    }
                }
                for (a in tiles) {
                    val (ac, ar) = positions.getValue(a.key)
                    for (b in tiles) {
                        if (b.key <= a.key) continue
                        val (bc, br) = positions.getValue(b.key)
                        if (rectsOverlap(ac, ar, a.size, bc, br, b.size)) {
                            return null
                        }
                    }
                }
                val changed = positions.filter { (k, pos) ->
                    val t = tiles.first { it.key == k }
                    k == dragged.key || t.col != pos.first || t.row != pos.second
                }
                return if (changed.size <= 1) null else changed
            }

            // Compute where tiles would end up if the dragged tile were
            // dropped at (tc, tr): tiles overlapped by the drop target
            // are pushed one cell at a time in the drag direction
            // (sign of dc/dr, both components when diagonal), and a
            // tile pushed into a further tile pushes that one a cell
            // too, chaining until no overlap remains. Pushing a cell
            // at a time (instead of shoving by the whole drag
            // distance at once) keeps each dodge as small as the
            // overlap requires: tiles in the drag direction shuffle
            // aside in a chain rather than one tile flying the full
            // drag distance or the proposal failing out of bounds.
            // When the chain cannot resolve (it would leave the
            // grid), relocate below still gets its chance to slide
            // a wide tile to a nearby free spot. Returns the proposed
            // positions (dragged tile included), or null when the
            // chain would leave the grid, nothing is pushed, or the
            // result would still overlap. Pure: changes nothing, so
            // the same calculation drives both the live drag preview
            // (tiles visibly dodging out of the way) and the drop
            // itself, keeping what you see while dragging equal to
            // what lands.
            fun pushProposal(
                dragged: TileItem,
                tc: Int,
                tr: Int,
                dc: Int,
                dr: Int
            ): Map<String, Pair<Int, Int>>? {
                if (dc == 0 && dr == 0) return null
                val stepCol = when {
                    dc > 0 -> 1
                    dc < 0 -> -1
                    else -> 0
                }
                val stepRow = when {
                    dr > 0 -> 1
                    dr < 0 -> -1
                    else -> 0
                }
                val positions = tiles.associate {
                    it.key to (it.col to it.row)
                }.toMutableMap()
                positions[dragged.key] = tc to tr
                // Chain of pushers, starting with the dragged tile:
                // a pusher pushes every tile overlapping it one
                // cell at a time until that tile clears it, and
                // each pushed tile becomes a pusher in turn, so
                // tiles further along the drag direction shuffle
                // aside in sequence. Processing one pusher at a
                // time matters: scanning for any overlap with any
                // moved tile instead lets a pushed tile shove its
                // own pusher further along, inflating the chain.
                // Every push moves a tile further along the step
                // direction, so the chain must end: columns are
                // bounded by the grid, rows by the top edge or by
                // passing below every other tile. The iteration
                // cap is only a safety net.
                val moved = mutableSetOf(dragged.key)
                val queue = mutableListOf(dragged.key)
                var head = 0
                var iterations = 0
                while (head < queue.size) {
                    // Take the key out first: head++ inside the
                    // first{} predicate would run once per tile
                    // scanned and run past the end of the queue.
                    val pusherKey = queue[head++]
                    val pusher = tiles.first { it.key == pusherKey }
                    for (t in tiles) {
                        if (t.key == pusher.key) continue
                        var pushedHere = false
                        while (rectsOverlap(
                                positions.getValue(t.key).first,
                                positions.getValue(t.key).second,
                                t.size,
                                positions.getValue(pusher.key).first,
                                positions.getValue(pusher.key).second,
                                pusher.size
                            )
                        ) {
                            if (++iterations > 1024) return null
                            val (c, r) = positions.getValue(t.key)
                            val nextCol = c + stepCol
                            val nextRow = r + stepRow
                            if (nextCol < 0 || nextRow < 0 ||
                                nextCol + t.size.colSpan > 6
                            ) {
                                return null
                            }
                            positions[t.key] = nextCol to nextRow
                            moved += t.key
                            pushedHere = true
                        }
                        // A tile pushed again by a later pusher
                        // must chain again from its new position,
                        // so enqueue on every push, duplicates
                        // included; each entry is paid for by at
                        // least one push under the cap above.
                        if (pushedHere) queue += t.key
                    }
                }
                if (moved.size <= 1) return null
                for (t in tiles) {
                    val (c, r) = positions.getValue(t.key)
                    if (c < 0 || r < 0 || c + t.size.colSpan > 6) return null
                }
                for (a in tiles) {
                    val (ac, ar) = positions.getValue(a.key)
                    for (b in tiles) {
                        if (b.key <= a.key) continue
                        val (bc, br) = positions.getValue(b.key)
                        if (rectsOverlap(ac, ar, a.size, bc, br, b.size)) {
                            return null
                        }
                    }
                }
                return positions.filterKeys { it in moved }
            }

            // Single-tile swap proposal: the one overlapped tile
            // takes the dragged tile's start cell. Null unless the
            // result is overlap-free. The dragged tile's target must
            // not still overlap the other tile at the start cell:
            // with a 2-wide tile dropped half a cell onto its
            // neighbour (a b c, c onto the b/c boundary), swapping
            // b into c's start cell leaves b and c sharing a cell,
            // which used to be applied as an overlapping layout.
            fun swapProposal(
                dragged: TileItem,
                tc: Int,
                tr: Int
            ): Map<String, Pair<Int, Int>>? {
                val overlapped = tiles.filter {
                    it.key != dragged.key && it.overlaps(tc, tr, dragged.size)
                }
                if (overlapped.size != 1) return null
                val other = overlapped[0]
                if (dragStartCol + other.size.colSpan > 6) return null
                if (!tiles.isAreaFree(
                        dragStartCol, dragStartRow, other.size,
                        setOf(dragged.key, other.key)
                    )
                ) {
                    return null
                }
                if (rectsOverlap(
                        tc, tr, dragged.size,
                        dragStartCol, dragStartRow, other.size
                    )
                ) {
                    return null
                }
                return mapOf(
                    other.key to (dragStartCol to dragStartRow),
                    dragged.key to (tc to tr)
                )
            }

            // Relocate proposal: overlapped wide-or-larger tiles
            // escape to the nearest free area, preferring spots
            // toward the dragged tile's start cell. This exists
            // for large tiles (wide widgets, wide custom tiles
            // like date/weather), which shift/push/swap often
            // cannot move without overlap. It must not fire for
            // small tiles: at in-between cells where shift/push
            // fail, it used to fling the overlapped neighbour to
            // the nearest free area far away (a b c, c onto b
            // sending b across the screen) instead of letting
            // effectiveCell settle on the neighbouring valid
            // cell. The escape distance is capped at 3 cells so
            // the tile slides aside rather than teleporting; if
            // no spot fits within the cap, the drop falls back
            // to the nearest cell with a valid outcome.
            fun relocateProposal(
                dragged: TileItem,
                tc: Int,
                tr: Int
            ): Map<String, Pair<Int, Int>>? {
                val overlapped = tiles.filter {
                    it.key != dragged.key && it.overlaps(tc, tr, dragged.size)
                }
                if (overlapped.isEmpty()) return null
                // Only wide-or-larger overlapped tiles relocate,
                // whatever their kind (app / custom / widget):
                // a wide date or weather tile dodges like a wide
                // widget. Small tiles never relocate, so dragging
                // a large tile onto small ones cannot send them
                // flying, and small-on-small keeps the plain
                // sequential-shift behaviour.
                if (overlapped.any { it.size.colSpan < 4 }) {
                    return null
                }
                val proposed = mutableMapOf(dragged.key to (tc to tr))
                fun posOf(t: TileItem): Pair<Int, Int> =
                    proposed[t.key] ?: (t.col to t.row)
                fun freeAt(t: TileItem, c: Int, r: Int): Boolean {
                    if (c < 0 || r < 0 || c + t.size.colSpan > 6) {
                        return false
                    }
                    return tiles.none { u ->
                        u.key != t.key && rectsOverlap(
                            c, r, t.size,
                            posOf(u).first, posOf(u).second, u.size
                        )
                    }
                }
                for (t in overlapped) {
                    var best: Pair<Int, Int>? = null
                    var bestScore = Int.MAX_VALUE
                    // Manhattan cap on the escape distance: at
                    // most 3 cells, so the tile visibly slides
                    // aside instead of teleporting across the
                    // screen. No free spot within the cap means
                    // no relocate; the tile stays put.
                    val maxDist = 3
                    val maxRow = t.row + maxDist
                    for (r in maxOf(0, t.row - maxDist)..maxRow) {
                        for (c in 0..(6 - t.size.colSpan)) {
                            if (c == t.col && r == t.row) continue
                            val dist = abs(c - t.col) + abs(r - t.row)
                            if (dist > maxDist) continue
                            if (!freeAt(t, c, r)) continue
                            val towardStart =
                                abs(c - dragStartCol) + abs(r - dragStartRow)
                            val score = dist * 4 + towardStart
                            if (score < bestScore) {
                                bestScore = score
                                best = c to r
                            }
                        }
                    }
                    val spot = best ?: return null
                    proposed[t.key] = spot
                }
                return proposed
            }

            // Outcome of dropping at (tc, tr): the changed positions
            // (empty when the area is free or it is the start cell),
            // or null when no overlap-free layout exists there.
            // Sequential shift first, then chain push, then
            // relocate, then single swap.
            fun outcomeProposal(
                dragged: TileItem,
                tc: Int,
                tr: Int
            ): Map<String, Pair<Int, Int>>? {
                if (tc == dragStartCol && tr == dragStartRow) {
                    return emptyMap()
                }
                if (tiles.isAreaFree(tc, tr, dragged.size, setOf(dragged.key))) {
                    return emptyMap()
                }
                return shiftProposal(dragged, tc, tr)
                    ?: pushProposal(
                        dragged, tc, tr,
                        tc - dragStartCol, tr - dragStartRow
                    )
                    ?: relocateProposal(dragged, tc, tr)
                    ?: swapProposal(dragged, tc, tr)
            }

            // The cell the drop will actually use. Some snapped
            // cells have no valid outcome at all: a 2-wide tile
            // dragged across a b c passes through the in-between
            // cells (c half onto b, then half onto a), where the
            // shift result overlaps and no swap fits. Previewing
            // those cells as "nobody moves" made b glide back to
            // its original cell for a moment before dodging again.
            // Instead, fall back to the nearest cell with a valid
            // outcome, preferring the direction of travel, so the
            // preview (and the drop) settle on c a b / a c b and
            // the in-between tiles never snap back.
            fun effectiveCell(dragged: TileItem): Pair<Int, Int> {
                val (tc, tr) = snappedCell(dragged)
                if (outcomeProposal(dragged, tc, tr) != null) {
                    return tc to tr
                }
                var best: Pair<Int, Int>? = null
                var bestDist = Int.MAX_VALUE
                var bestPenalty = Int.MAX_VALUE
                for (dc in -2..2) {
                    for (dr in -2..2) {
                        if (dc == 0 && dr == 0) continue
                        val c = tc + dc
                        val r = tr + dr
                        if (c < 0 || r < 0 ||
                            c + dragged.size.colSpan > 6
                        ) {
                            continue
                        }
                        if (outcomeProposal(dragged, c, r) == null) {
                            continue
                        }
                        var penalty = 0
                        if (dc != 0) {
                            penalty += if (tc == dragStartCol) {
                                1
                            } else if ((dc > 0) != (tc > dragStartCol)) {
                                1
                            } else {
                                0
                            }
                        }
                        if (dr != 0) {
                            penalty += if (tr == dragStartRow) {
                                1
                            } else if ((dr > 0) != (tr > dragStartRow)) {
                                1
                            } else {
                                0
                            }
                        }
                        val dist = abs(dc) + abs(dr)
                        if (dist < bestDist ||
                            (dist == bestDist && penalty < bestPenalty)
                        ) {
                            best = c to r
                            bestDist = dist
                            bestPenalty = penalty
                        }
                    }
                }
                return best ?: (dragStartCol to dragStartRow)
            }

            // Apply a proposed layout, but only after verifying the
            // full result is in bounds and overlap-free; false
            // (changing nothing) otherwise. Last line of defence
            // so a drop can never persist overlapping tiles.
            fun applyProposal(
                proposed: Map<String, Pair<Int, Int>>
            ): Boolean {
                fun posOf(t: TileItem): Pair<Int, Int> =
                    proposed[t.key] ?: (t.col to t.row)
                for (t in tiles) {
                    val (c, r) = posOf(t)
                    if (c < 0 || r < 0 || c + t.size.colSpan > 6) {
                        return false
                    }
                }
                for (a in tiles) {
                    val (ac, ar) = posOf(a)
                    for (b in tiles) {
                        if (b.key <= a.key) continue
                        val (bc, br) = posOf(b)
                        if (rectsOverlap(ac, ar, a.size, bc, br, b.size)) {
                            return false
                        }
                    }
                }
                for ((k, pos) in proposed) {
                    val t = tiles.firstOrNull { it.key == k } ?: continue
                    if (t.col != pos.first || t.row != pos.second) {
                        onRelocate(t, pos.first, pos.second)
                    }
                }
                onPersist()
                return true
            }

            // Live preview positions while dragging: where each
            // existing tile should dodge to for the effective drop
            // cell. Same outcome calculation as endDrag, so the
            // animation settles into the layout the drop produces.
            fun dragPreviewPositions(
                dragged: TileItem
            ): Map<String, Pair<Int, Int>> {
                val (tc, tr) = effectiveCell(dragged)
                return outcomeProposal(dragged, tc, tr) ?: emptyMap()
            }

            fun endDrag(key: String, allowMenu: Boolean) {
                val tile = currentTile(key)
                if (tile != null) {
                    val (tc, tr) = effectiveCell(tile)
                    val sameCell = tc == dragStartCol && tr == dragStartRow
                    if (!sameCell) {
                        val outcome = outcomeProposal(tile, tc, tr)
                        if (outcome != null) {
                            // Empty outcome = free area: only the
                            // dragged tile itself moves.
                            applyProposal(
                                if (outcome.isEmpty()) {
                                    mapOf(tile.key to (tc to tr))
                                } else {
                                    outcome
                                }
                            )
                        }
                    }
                    val quick = System.currentTimeMillis() - dragStartTime < 700
                    if (allowMenu && sameCell && quick && dragDistance < 30f) {
                        onTileLongClick(tile)
                    }
                }
                dragKey = null
                onDraggingChanged(false)
            }

            val rowsNeeded = tiles.maxOfOrNull { it.row + it.size.rowSpan } ?: 0
            val contentHeight = maxOf(
                maxHeight,
                padTopDp + cellDp * rowsNeeded +
                    gapDp * max(0, rowsNeeded - 1) + 110.dp
            )
            val scrollState = rememberScrollState()
            Box(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = dragKey == null)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(contentHeight)
                ) {
                    // Drop preview: where the dragged tile will land, and
                    // where existing tiles dodge to while it hovers.
                    val dragged = dragKey?.let { currentTile(it) }
                    // Remembered on the inputs that can change the
                    // outcome (dragged tile, snapped cell, layout),
                    // so unrelated recompositions during a drag do
                    // not rerun the proposal search for every tile.
                    val previewPositions = remember(
                        dragged?.key, snapCol, snapRow, tiles
                    ) {
                        dragged?.let { dragPreviewPositions(it) }
                            ?: emptyMap()
                    }
                    if (dragged != null) {
                        val (pc, pr) = remember(
                            dragged.key, snapCol, snapRow, tiles
                        ) { effectiveCell(dragged) }
                        Box(
                            Modifier
                                .offset(
                                    x = padDp + (cellDp + gapDp) * pc,
                                    y = padTopDp + (cellDp + gapDp) * pr
                                )
                                .size(
                                    tileWidth(dragged.size),
                                    tileHeight(dragged.size)
                                )
                                .background(
                                    Color.White.copy(alpha = 0.16f),
                                    RoundedCornerShape(6.dp)
                                )
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.55f),
                                    RoundedCornerShape(6.dp)
                                )
                        )
                    }
                    tiles.forEachIndexed { index, tile ->
                        key(tile.key) {
                            val isDragged = tile.key == dragKey
                            val previewPos = previewPositions[tile.key]
                            val base = if (previewPos != null && !isDragged) {
                                cellOffset(previewPos.first, previewPos.second)
                            } else {
                                cellOffset(tile.col, tile.row)
                            }
                            // iOS-style slide: existing tiles glide
                            // without bouncing to the cell the preview
                            // assigns them (and glide back when the
                            // hover moves away). No overlap-proportional
                            // shove and no spring overshoot, so the
                            // landing layout stays easy to read. The
                            // state is read inside the offset lambda
                            // (layout phase), so the animation does not
                            // recompose the tile. The dragged tile itself
                            // follows the finger directly, with no lag.
                            val animatedBase = animateOffsetAsState(
                                targetValue = base,
                                animationSpec = DodgeAnimationSpec,
                                label = "tileDodge"
                            )
                            Box(
                                Modifier
                                    // Translation in the draw phase
                                    // (graphicsLayer), not offset in
                                    // the layout phase: animation
                                    // frames move the tile without
                                    // relayout, and the animated /
                                    // drag state is read only here,
                                    // so neither recomposes the tile.
                                    .graphicsLayer {
                                        val shown = if (isDragged) {
                                            dragVisual
                                        } else {
                                            animatedBase.value
                                        }
                                        // Windows Phone style: every
                                        // tile flips around its left
                                        // edge while escaping off
                                        // the left of the screen,
                                        // left columns first with a
                                        // slight row stagger. The
                                        // flip is what sets it apart
                                        // from the plain slide: the
                                        // right side folds away as
                                        // the tile leaves, like the
                                        // WP start screen turnstile
                                        // exit. Applied to the whole
                                        // tile (face, frost,
                                        // silhouette, widget) here,
                                        // outside the clipped face
                                        // box, so tiles really leave
                                        // the screen instead of
                                        // wiping inside their own
                                        // cell. flip is read in the
                                        // draw phase.
                                        var escapeX = 0f
                                        if (launchEffect == EFFECT_WP) {
                                            val delayFrac = (
                                                tile.col * 0.05f +
                                                    tile.row * 0.02f
                                                ).coerceAtMost(0.35f)
                                            val p = (
                                                (flip.value - delayFrac) /
                                                    0.65f
                                                ).coerceIn(0f, 1f)
                                            escapeX = p * (
                                                (tile.col +
                                                    tile.size.colSpan) *
                                                    (cellPx + gapPx) +
                                                    padPx
                                                )
                                            // Pivot on the left edge
                                            // and fold the right side
                                            // away as it escapes.
                                            transformOrigin =
                                                TransformOrigin(0f, 0.5f)
                                            rotationY = p * 80f
                                            cameraDistance = 14f * this.density
                                            alpha = 1f - p * 0.25f
                                        }
                                        translationX = shown.x - escapeX
                                        translationY = shown.y
                                    }
                                    .size(tileWidth(tile.size), tileHeight(tile.size))
                                    .zIndex(if (isDragged) 2f else 0f)
                            ) {
                                if (glassMode && tile.widgetId < 0) {
                                    // Glass mode, app tile: no fake-thickness
                                    // silhouette behind the tile (it showed
                                    // through the translucent frost as dark
                                    // bands). The frost itself is this static
                                    // layer, outside the rotating face below,
                                    // so backdrop sampling never shifts with
                                    // the tilt.
                                    // Keyed by frostEpoch so returning
                                    // from another app recreates the
                                    // plate and Haze recaptures the
                                    // backdrop (stale captures left
                                    // vertical streaks after a slide).
                                    key(frostEpoch) {
                                        FrostLayer(
                                            tile = tile,
                                            hazeState = hazeState,
                                            modifier = Modifier.fillMaxSize(),
                                            flipProgress = { flip.value },
                                            effect = launchEffect,
                                            isFlipTarget = tile.key == flipKey,
                                            index = index
                                        )
                                    }
                                } else if (clearMode && tile.widgetId < 0) {
                                    // Clear mode: no fill and no
                                    // fake-thickness silhouette; the
                                    // face draws only a frame over
                                    // the background. Widgets keep
                                    // the silhouette below.
                                } else {
                                    // Fake thickness: a darkened silhouette
                                    // of the tile peeking out on the side the
                                    // tilt exposes.
                                    val baseColor = if (tile.widgetId >= 0) {
                                        Color(0xFF3A3A3A)
                                    } else {
                                        Color(
                                            TilePalette[
                                                tile.colorIndex % TilePalette.size
                                            ]
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                translationX =
                                                    -tiltYState.floatValue *
                                                        0.8f * density.density
                                                translationY =
                                                    tiltXState.floatValue *
                                                        0.8f * density.density
                                            }
                                            .background(
                                                baseColor.copy(
                                                    red = baseColor.red * 0.45f,
                                                    green = baseColor.green * 0.45f,
                                                    blue = baseColor.blue * 0.45f
                                                ),
                                                RoundedCornerShape(6.dp)
                                            )
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .graphicsLayer {
                                            rotationX =
                                                if (isDragged) 0f
                                                else tiltXState.floatValue
                                            rotationY =
                                                if (isDragged) 0f
                                                else tiltYState.floatValue
                                            cameraDistance = 10f * this.density
                                        }
                                ) {
                                if (tile.widgetId >= 0) {
                                    Box(Modifier.fillMaxSize()) {
                                        if (widgets.info(tile.widgetId) != null) {
                                            WidgetTileView(
                                                widgets = widgets,
                                                tile = tile,
                                                onLongClick = { onTileLongClick(tile) },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .background(Color.DarkGray)
                                                    .combinedClickable(
                                                        onClick = {},
                                                        onLongClick = {
                                                            onTileLongClick(tile)
                                                        }
                                                    )
                                            ) {
                                                Text(
                                                    "ウィジェット（読み込めません）",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                )
                                            }
                                        }
                                        if (editMode) {
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Color.White.copy(alpha = 0.22f)
                                                    )
                                                    .border(
                                                        2.dp,
                                                        Color.White,
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .pointerInput(tile.key) {
                                                        detectTapGestures(
                                                            onTap = {
                                                                onTileLongClick(tile)
                                                            }
                                                        )
                                                    }
                                                    .pointerInput(tile.key) {
                                                        detectDragGestures(
                                                            onDragStart = {
                                                                beginDrag(tile.key)
                                                            },
                                                            onDrag = { change, amount ->
                                                                change.consume()
                                                                dragBy(amount)
                                                            },
                                                            onDragEnd = {
                                                                endDrag(
                                                                    tile.key,
                                                                    allowMenu = false
                                                                )
                                                            },
                                                            onDragCancel = {
                                                                cancelDrag()
                                                            }
                                                        )
                                                    }
                                            ) {
                                                Text(
                                                    "ドラッグで移動／タップでメニュー",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                )
                                            }
                                        }
                                    }
                                } else if (tile.kind == TileKind.CUSTOM) {
                                    // Custom (.tile) tile: same gestures
                                    // as an app tile, text content inside
                                    // the existing tile surface.
                                    val gestureMod = if (editMode) {
                                        Modifier.pointerInput(
                                            tile.key, editMode
                                        ) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    beginDrag(tile.key)
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    dragBy(amount)
                                                },
                                                onDragEnd = {
                                                    endDrag(
                                                        tile.key,
                                                        allowMenu = true
                                                    )
                                                },
                                                onDragCancel = { cancelDrag() }
                                            )
                                        }
                                    } else {
                                        Modifier.pointerInput(
                                            tile.key, editMode
                                        ) {
                                            detectTapGestures(
                                                onLongPress = {
                                                    onTileLongClick(tile)
                                                }
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .then(gestureMod)
                                    ) {
                                        CustomTileView(
                                            tile = tile,
                                            def = customDefs[tile.pkg],
                                            index = index,
                                            flipProgress = { flip.value },
                                            effect = launchEffect,
                                            isFlipTarget = tile.key == flipKey,
                                            onClick = {
                                                if (editMode) {
                                                    onTileLongClick(tile)
                                                } else {
                                                    onTileTap(tile)
                                                }
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                            tiltXState = tiltXState,
                                            tiltYState = tiltYState,
                                            clearMode = clearMode,
                                            clearFrameColor = clearFrameColor,
                                            contentColor = if (clearMode) {
                                                clearContentColor
                                            } else {
                                                Color.White
                                            },
                                            externalFrost = glassMode
                                        )
                                    }
                                } else {
                                    val app = appsByPkg[tile.pkg]
                                    if (app != null) {
                                        // Normal mode: NO drag at all (tiles
                                        // cannot be moved by accident); a plain
                                        // long-press opens the menu, so reaching
                                        // the color/size actions never competes
                                        // with a drag. Edit mode keeps the
                                        // long-press drag.
                                        val gestureMod = if (editMode) {
                                            Modifier.pointerInput(
                                                tile.key, editMode
                                            ) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        beginDrag(tile.key)
                                                    },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        dragBy(amount)
                                                    },
                                                    onDragEnd = {
                                                        endDrag(
                                                            tile.key,
                                                            allowMenu = true
                                                        )
                                                    },
                                                    onDragCancel = { cancelDrag() }
                                                )
                                            }
                                        } else {
                                            Modifier.pointerInput(
                                                tile.key, editMode
                                            ) {
                                                detectTapGestures(
                                                    onLongPress = {
                                                        onTileLongClick(tile)
                                                    }
                                                )
                                            }
                                        }
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .then(gestureMod)
                                        ) {
                                            TileView(
                                                tile = tile,
                                                app = app,
                                                index = index,
                                                flipProgress = { flip.value },
                                                effect = launchEffect,
                                                isFlipTarget = tile.key == flipKey,
                                                onClick = {
                                                    // In edit mode a tap opens
                                                    // the menu (same as widget
                                                    // tiles); it must not launch.
                                                    if (editMode) {
                                                        onTileLongClick(tile)
                                                    } else {
                                                        onTileTap(tile)
                                                    }
                                                },
                                                modifier = Modifier.fillMaxSize(),
                                                tiltXState = tiltXState,
                                                tiltYState = tiltYState,
                                            showLabels = showLabels,
                                                glassMode = glassMode,
                                                clearMode = clearMode,
                                                clearFrameColor = clearFrameColor,
                                                labelColor = if (clearMode) {
                                                    clearContentColor
                                                } else {
                                                    Color.White
                                                },
                                                hazeState = hazeState,
                                                externalFrost = glassMode
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                }
            }
        }
        // All-apps list overlay: above the tile grid, below the dock,
        // so the dock stays visible and tappable while it is open.
        // Slides up from the bottom on open and back down on close
        // (dock toggle and Back both just flip showAppList).
        if (appListMounted) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = appListSlide.value * size.height
                    }
            ) {
                appListContent()
                // Dead zone around the dock: rows scrolling under
                // or beside the dock must not take taps meant for
                // the dock buttons. The dock itself is drawn after
                // (above) this overlay, so its buttons still work.
                // While closing, the whole sliding list is inert.
                val deadZone = if (showAppList) {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(104.dp)
                } else {
                    Modifier.fillMaxSize()
                }
                Box(
                    deadZone.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach {
                                    it.consume()
                                }
                            }
                        }
                    }
                )
            }
        }
        // Bottom dock: replaces the old text header.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .fillMaxWidth()
                .background(
                    Color(0xFF161616).copy(alpha = 0.94f),
                    RoundedCornerShape(28.dp)
                )
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.14f),
                    RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockButton(kind = 0, editActive = false, onClick = onToggleApps)
            DockButton(
                kind = 1,
                editActive = false,
                dimmed = locked,
                onClick = { if (!locked) onAddWidget() }
            )
            DockButton(
                kind = 3,
                editActive = editMode,
                dimmed = locked,
                onClick = {
                    if (!locked) {
                        // From the app list, go back home first; edit
                        // mode belongs to the tile screen.
                        if (showAppList) onCloseAppList()
                        onEditModeChange(!editMode)
                    }
                }
            )
            DockButton(kind = 4, editActive = false, onClick = onShowSettings)
        }
    }
}

/**
 * Static frosted-glass background for one app tile in glass mode.
 *
 * This deliberately lives OUTSIDE the tilt-rotating face layer: when
 * the haze blur sat inside the rotating layer, the backdrop sampling
 * shifted with every rotation step (seen as flickering dark bands),
 * and the fake-thickness silhouette showed through the translucent
 * frost. The frost therefore never rides the tilt; only the icon and
 * label (inside TileView) do. The one exception is the launch effect:
 * the plate applies the same [launchEffectLayer] transform as the
 * face, so when an effect runs, plate and face move together instead
 * of the face animating over a frozen plate. At flipProgress = 0 that
 * transform is the identity, so the tilt-time behaviour (backdrop
 * sampling and shadow pinned in place) is unchanged.
 */
@Composable
fun FrostLayer(
    tile: TileItem,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    flipProgress: () -> Float,
    effect: Int = EFFECT_TURNSTILE,
    isFlipTarget: Boolean = false,
    index: Int = 0
) {
    val bg = Color(TilePalette[tile.colorIndex % TilePalette.size])
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val frostStyle = remember(tile.colorIndex, blurSupported) {
        HazeBlurStyle {
            blurRadius(if (blurSupported) 24.dp else 0.dp)
            blurEnabled(blurSupported)
            colorEffects(
                listOf(
                    HazeColorEffect.tint(
                        bg.copy(alpha = if (blurSupported) 0.45f else 0.8f)
                    )
                )
            )
            noiseFactor(0.08f)
        }
    }
    Box(
        modifier
            // Launch effect, applied to the whole plate (shadow, blur
            // and frame included) so it moves with the TileView face.
            // Identity while flipProgress = 0, which keeps the tilt
            // behaviour below untouched.
            .launchEffectLayer(effect, flipProgress, index, isFlipTarget)
            // Static drop shadow: glass tiles have no fake-thickness
            // silhouette behind them (see StartScreen), so without a
            // shadow the frost plate floats and only the icon seems
            // to drift with the tilt. This layer never rotates with
            // the tilt, so the shadow stays put and grounds the tile.
            .shadow(
                elevation = 6.dp,
                shape = RoundedCornerShape(6.dp)
            )
            .clip(RoundedCornerShape(6.dp))
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = frostStyle
            )
    ) {
        // Same dressing TileView used to draw over its own blur: a
        // light frame and a soft highlight along the top edge.
        Box(
            Modifier
                .fillMaxSize()
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.32f),
                    RoundedCornerShape(6.dp)
                )
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/**
 * Launch-effect transform shared by the tile face (TileView) and, in
 * glass mode, the frost plate behind it (FrostLayer), so both layers
 * animate as one. The per-tile staggered progress is derived from
 * [index] inside the layer; EFFECT_SINGLE ignores it and flips only
 * the tapped tile with the raw progress. At progress = 0 every
 * branch is
 * the identity transform.
 */
fun Modifier.launchEffectLayer(
    effect: Int,
    flipProgress: () -> Float,
    index: Int,
    isFlipTarget: Boolean
): Modifier = graphicsLayer {
    // Read in the draw phase: the launch animation then moves tiles
    // without recomposing them every frame. The per-tile stagger is
    // derived here from the index, as callers used to compute it.
    val progress = flipProgress()
    val delayFrac = ((index % 6) * 0.05f + (index / 6) * 0.02f)
        .coerceAtMost(0.5f)
    val cascadeP = ((progress - delayFrac) / 0.5f).coerceIn(0f, 1f)
    when (effect) {
        EFFECT_SINGLE -> if (isFlipTarget) {
            rotationY = progress * 90f
            cameraDistance = 14f * density
        }
        EFFECT_FADE -> {
            // Gentler stagger and a wider per-tile window than
            // the shared cascade (which gave each tile only
            // half the total time), plus a deeper shrink, so
            // the zoom actually reads. The last tile still
            // finishes exactly at progress = 1.
            val fadeP = ((progress - delayFrac * 0.5f) / 0.75f)
                .coerceIn(0f, 1f)
            scaleX = 1f - fadeP * 0.3f
            scaleY = 1f - fadeP * 0.3f
            alpha = (1f - fadeP * 1.1f).coerceAtLeast(0f)
        }
        EFFECT_SLIDE -> {
            translationX = -cascadeP * (size.width + 32f)
            alpha = 1f - cascadeP * 0.4f
        }
        EFFECT_WP -> {
            // Identity here: the whole tile (including this face)
            // is translated off the left edge by the outer tile
            // box in StartScreen, which knows the tile's column
            // and the cell size. Translating the face as well
            // would double the movement and clip inside the cell.
        }
        else -> {
            // EFFECT_TURNSTILE: the original cascade flip.
            rotationY = cascadeP * 90f
            cameraDistance = 14f * density
            alpha = 1f - cascadeP * 0.35f
        }
    }
}

@Composable
fun TileView(
    tile: TileItem,
    app: AppInfo,
    index: Int,
    flipProgress: () -> Float,
    effect: Int = EFFECT_TURNSTILE,
    isFlipTarget: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltXState: State<Float>? = null,
    tiltYState: State<Float>? = null,
    showLabels: Boolean = true,
    glassMode: Boolean = false,
    clearMode: Boolean = false,
    clearFrameColor: Color = Color.White.copy(alpha = 0.55f),
    labelColor: Color = Color.White,
    hazeState: HazeState? = null,
    externalFrost: Boolean = false
) {
    val iconBitmap = remember(app.pkg) { app.icon.toBitmap().asImageBitmap() }
    val bg = Color(TilePalette[tile.colorIndex % TilePalette.size])
    // Frosted glass: blur the in-app backdrop and tint it with the
    // tile's own color. Backdrop blur needs API 31 (RenderEffect); on
    // API 30 the blur is disabled and the tint gets stronger instead,
    // which still reads as a translucent tile.
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val frostStyle = remember(tile.colorIndex, blurSupported) {
        HazeBlurStyle {
            blurRadius(if (blurSupported) 24.dp else 0.dp)
            blurEnabled(blurSupported)
            colorEffects(
                listOf(
                    HazeColorEffect.tint(
                        bg.copy(alpha = if (blurSupported) 0.45f else 0.8f)
                    )
                )
            )
            noiseFactor(0.08f)
        }
    }
    Box(
        modifier
            .launchEffectLayer(effect, flipProgress, index, isFlipTarget)
            .then(
                when {
                    // External frost: the caller draws FrostLayer behind
                    // us, so we stay transparent and only carry the icon
                    // and label.
                    externalFrost -> Modifier
                    // Clear mode: no fill at all; the frame below
                    // is the whole surface (Windows Phone style).
                    clearMode -> Modifier
                    glassMode && hazeState != null -> Modifier.hazeBlur(
                        input = HazeInput.Sources(hazeState),
                        style = frostStyle
                    )
                    else -> Modifier.background(bg)
                }
            )
            .clickable(onClick = onClick)
    ) {
        if (glassMode && !externalFrost) {
            // Frosted-glass dressing: a light frame and a soft
            // highlight along the top edge, drawn over the blurred
            // backdrop but under the icon and label. With an external
            // frost layer, FrostLayer draws this instead.
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.32f),
                        RoundedCornerShape(6.dp)
                    )
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        if (clearMode) {
            // Frame only: a translucent border (white or black,
            // per settings) over the untouched background.
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        1.5.dp,
                        clearFrameColor,
                        RoundedCornerShape(6.dp)
                    )
            )
        }
        // Parallax: the icon and label slide a few dp with the tilt, so
        // the content visibly rides on the tilting panel instead of
        // looking pasted on top of it. Read in the layout phase via the
        // offset lambda, so sensor updates stay recomposition-free.
        Box(
            Modifier
                .fillMaxSize()
                .offset {
                    if (tiltXState == null || tiltYState == null) {
                        IntOffset.Zero
                    } else {
                        IntOffset(
                            (-tiltYState.value * 0.25f).dp.roundToPx(),
                            (tiltXState.value * 0.25f).dp.roundToPx()
                        )
                    }
                }
        ) {
            if (tile.size == TileSize.SMALL) {
                Image(
                    iconBitmap,
                    contentDescription = app.label,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Image(
                    iconBitmap,
                    contentDescription = app.label,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(
                            if (tile.size == TileSize.WIDE) 44.dp else 54.dp
                        ),
                    contentScale = ContentScale.Fit
                )
                if (showLabels) Text(
                    app.label,
                    color = labelColor,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(
    apps: List<AppInfo>,
    backgroundColor: Color = Color(0xFF101418),
    pinned: Set<String>,
    onAppClick: (AppInfo) -> Unit,
    onPin: (AppInfo) -> Unit,
    bottomPadding: Dp = 0.dp,
    customDefs: List<CustomTileDef> = emptyList(),
    pinnedCustom: Set<String> = emptySet(),
    onPinCustom: (CustomTileDef) -> Unit = {},
    locked: Boolean = false
) {
    LazyColumn(
        Modifier
            .fillMaxSize()
            // Opaque fill: the list overlays the tile grid, so its
            // rows need a solid backdrop to stay readable. The
            // caller resolves this to the chosen background color,
            // or a near-black neutral over the system wallpaper.
            .background(backgroundColor),
        // The dock overlays the bottom of the list; keep the last
        // rows scrollable clear of it.
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        item {
            Text(
                "すべてのアプリ",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
            )
            Text(
                if (locked) "パネル固定中はピン留めできません"
                else "長押しでスタートにピン留め",
                color = Color.Gray,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
        }
        if (customDefs.isNotEmpty()) {
            item {
                Text(
                    "自作タイル",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier.padding(
                        start = 16.dp, top = 12.dp, bottom = 4.dp
                    )
                )
                Text(
                    if (locked) "パネル固定中は配置できません"
                    else "タップでスタートに配置（.tileファイルで定義）",
                    color = Color.Gray,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
                )
            }
            items(customDefs) { def ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        // Locked: custom tiles cannot be added;
                        // grey the row out and disable the tap.
                        .graphicsLayer { alpha = if (locked) 0.35f else 1f }
                        .clickable(enabled = !locked) { onPinCustom(def) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Color(
                                    TilePalette[
                                        def.colorIndex % TilePalette.size
                                    ]
                                )
                            )
                    ) {
                        Text(
                            when (def.type) {
                                "clock" -> "時"
                                "battery" -> "電"
                                "date" -> "日"
                                "weather" -> "天"
                                else -> "文"
                            },
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    Spacer(Modifier.size(14.dp))
                    Column {
                        Text(
                            def.title.ifEmpty { def.fileName },
                            color = Color.White,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (def.fileName in pinnedCustom) {
                                def.fileName + "（配置済み）"
                            } else {
                                def.fileName
                            },
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            item {
                Text(
                    "すべてのアプリ",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier.padding(
                        start = 16.dp, top = 16.dp, bottom = 8.dp
                    )
                )
            }
        }
        items(apps) { app ->
            val iconBitmap = remember(app.pkg) { app.icon.toBitmap(128).asImageBitmap() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onAppClick(app) },
                        onLongClick = {
                            if (!locked && app.pkg !in pinned) onPin(app)
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(iconBitmap, contentDescription = null, modifier = Modifier.size(40.dp))
                Spacer(Modifier.size(14.dp))
                Column {
                    Text(
                        app.label,
                        color = Color.White,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (app.pkg in pinned) {
                        Text("スタートにピン留め済み", color = Color.Gray, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/**
 * Initial tile size for a freshly added widget, from what its provider
 * declares. Prefers the API 31+ target cell size; falls back to the
 * declared minimum dp size converted at roughly 64dp per grid cell.
 * Unknown declarations keep the historical default of WIDE.
 */
fun initialWidgetSize(info: AppWidgetProviderInfo?): TileSize {
    if (info == null) return TileSize.WIDE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val cellsWide = info.targetCellWidth
        val cellsTall = info.targetCellHeight
        if (cellsWide > 0) {
            return when {
                cellsWide >= 6 -> TileSize.FULL
                cellsWide == 2 && cellsTall >= 3 -> TileSize.TALL_M
                cellsWide == 1 && cellsTall >= 2 -> TileSize.TALL_S
                cellsTall >= 3 || cellsWide >= 4 -> TileSize.WIDE
                cellsWide >= 2 -> TileSize.MEDIUM
                else -> TileSize.SMALL
            }
        }
    }
    if (info.minWidth > 0) {
        val cellsWide = (info.minWidth + 32) / 64
        val cellsTall = if (info.minHeight > 0) (info.minHeight + 32) / 64 else 0
        return when {
            cellsWide >= 6 -> TileSize.FULL
            cellsWide == 2 && cellsTall >= 3 -> TileSize.TALL_M
            cellsWide == 1 && cellsTall >= 2 -> TileSize.TALL_S
            cellsTall >= 3 || cellsWide >= 4 -> TileSize.WIDE
            cellsWide >= 2 -> TileSize.MEDIUM
            cellsWide == 1 -> TileSize.SMALL
            else -> TileSize.WIDE
        }
    }
    return TileSize.WIDE
}

fun tileSizeLabel(size: TileSize): String = when (size) {
    TileSize.SMALL -> "小"
    TileSize.MEDIUM -> "中"
    TileSize.WIDE -> "ワイド"
    TileSize.FULL -> "特大"
    TileSize.TALL_S -> "縦小"
    TileSize.TALL_M -> "縦長"
}

@Composable
fun TileMenuDialog(
    tile: TileItem,
    isWidget: Boolean,
    locked: Boolean = false,
    onDismiss: () -> Unit,
    onResize: (TileSize) -> Unit,
    onRecolor: (Int) -> Unit,
    onUnpin: () -> Unit,
    tapTarget: String? = null,
    onSetTap: (String) -> Unit = {},
    bodyTarget: String? = null,
    onSetBody: (String) -> Unit = {}
) {
    val sizeLabel = tileSizeLabel(tile.size)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("タイル設定（現在：$sizeLabel）") },
        text = {
            // Scrollable: with memo body + tap target fields the
            // dialog is taller than some screens.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (locked) {
                    // Panel lock freezes layout: size, color and
                    // unpin are disabled below (memo body and tap
                    // target stay editable: they are content).
                    Text(
                        "パネル固定中はサイズ・色・ピン留め解除はできません",
                        fontSize = 13.sp, color = Color.Gray
                    )
                }
                // Resizing applies to widget tiles too: the tile's cell
                // span changes and the widget view is re-measured with
                // the new dimensions (updateAppWidgetSize). Only the
                // color palette stays app-tile-only.
                // Sizes are picked directly (no cycling): the current
                // size is marked with a bullet.
                Text("サイズ", fontSize = 13.sp, color = Color.Gray)
                TileSize.entries.chunked(3).forEach { rowSizes ->
                    Row {
                        for (s in rowSizes) {
                            TextButton(
                                onClick = { onResize(s) },
                                enabled = !locked
                            ) {
                                Text(
                                    if (s == tile.size) {
                                        "● " + tileSizeLabel(s)
                                    } else {
                                        tileSizeLabel(s)
                                    }
                                )
                            }
                        }
                    }
                }
                if (!isWidget) {
                    Text("色", fontSize = 13.sp, color = Color.Gray)
                    TilePalette.chunked(4).forEach { rowColors ->
                        Row {
                            for (argb in rowColors) {
                                val idx = TilePalette.indexOf(argb)
                                Box(
                                    Modifier
                                        .size(46.dp)
                                        .padding(4.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            if (idx == tile.colorIndex) 3.dp
                                            else 1.dp,
                                            if (idx == tile.colorIndex)
                                                Color.Black
                                            else Color.Gray,
                                            CircleShape
                                        )
                                        .graphicsLayer {
                                            alpha = if (locked) 0.35f else 1f
                                        }
                                        .clickable(enabled = !locked) {
                                            onRecolor(idx)
                                        }
                                )
                            }
                        }
                    }
                }
                if (bodyTarget != null) {
                    var bodyText by remember { mutableStateOf(bodyTarget) }
                    Text("メモ本文", fontSize = 13.sp, color = Color.Gray)
                    OutlinedTextField(value = bodyText, onValueChange = { bodyText = it })
                    TextButton(onClick = { onSetBody(bodyText) }) { Text("メモを保存") }
                }
                if (tapTarget != null) {
                    var tapText by remember { mutableStateOf(tapTarget) }
                    Text("タップ先（URLまたはパッケージ名）", fontSize = 13.sp, color = Color.Gray)
                    OutlinedTextField(value = tapText, onValueChange = { tapText = it }, singleLine = true)
                    TextButton(onClick = { onSetTap(tapText.trim()) }) { Text("タップ先を保存") }
                }
                TextButton(onClick = onUnpin, enabled = !locked) {
                    Text(if (isWidget) "ウィジェットを削除する" else "ピン留めを外す")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    )
}

/**
 * Content of a custom (.tile) tile inside the existing tile surface:
 * same launch effect, frost/background and parallax as [TileView],
 * with text content instead of an app icon. A missing definition
 * file shows "定義なし" and the tile is kept (never auto-deleted).
 */
@Composable
fun CustomTileView(
    tile: TileItem,
    def: CustomTileDef?,
    index: Int,
    flipProgress: () -> Float,
    effect: Int = EFFECT_TURNSTILE,
    isFlipTarget: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tiltXState: State<Float>? = null,
    tiltYState: State<Float>? = null,
    clearMode: Boolean = false,
    clearFrameColor: Color = Color.White.copy(alpha = 0.55f),
    contentColor: Color = Color.White,
    externalFrost: Boolean = false
) {
    val bg = Color(TilePalette[tile.colorIndex % TilePalette.size])
    BoxWithConstraints(
        modifier
            .launchEffectLayer(effect, flipProgress, index, isFlipTarget)
            .then(
                // Clear mode: no fill, frame only (drawn below).
                if (externalFrost || clearMode) {
                    Modifier
                } else {
                    Modifier.background(bg)
                }
            )
            .clickable(onClick = onClick)
    ) {
        val fontScale = (minOf(maxWidth, maxHeight) / 110.dp)
            .coerceIn(0.5f, 1f)
        if (clearMode) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(
                        1.5.dp,
                        clearFrameColor,
                        RoundedCornerShape(6.dp)
                    )
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .offset {
                    if (tiltXState == null || tiltYState == null) {
                        IntOffset.Zero
                    } else {
                        IntOffset(
                            (-tiltYState.value * 0.25f).dp.roundToPx(),
                            (tiltXState.value * 0.25f).dp.roundToPx()
                        )
                    }
                }
                .padding((8f * fontScale).dp)
        ) {
            when {
                def == null -> {
                    Text(
                        "定義なし",
                        color = contentColor,
                        fontSize = (13f * fontScale.coerceAtLeast(0.75f)).sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    Text(
                        tile.pkg,
                        color = contentColor.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart)
                    )
                }
                def.type == "clock" ->
                    CustomClockContent(def, fontScale, contentColor)
                def.type == "battery" ->
                    CustomBatteryContent(def, fontScale, contentColor)
                def.type == "date" ->
                    CustomDateContent(def, fontScale, contentColor)
                def.type == "weather" ->
                    CustomWeatherContent(def, fontScale, contentColor)
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        if (def.title.isNotEmpty()) {
                            Text(
                                def.title,
                                color = contentColor.copy(alpha = 0.85f),
                                fontSize = (12f *
                                    fontScale.coerceAtLeast(0.75f)).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.size(4.dp))
                        }
                        Text(
                            def.body,
                            color = contentColor,
                            fontSize = (15f *
                                fontScale.coerceAtLeast(0.8f)).sp,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomClockContent(
    def: CustomTileDef,
    fontScale: Float = 1f,
    contentColor: Color = Color.White
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            // Sleep to just past the next minute boundary.
            delay((60 - now.second) * 1000L + 50L)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (def.title.isNotEmpty()) {
            Text(
                def.title,
                color = contentColor.copy(alpha = 0.85f),
                fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = contentColor,
            fontSize = (34f * fontScale).sp,
            fontWeight = FontWeight.Light,
            maxLines = 1
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("M月d日（E）")),
            color = contentColor.copy(alpha = 0.85f),
            fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
            maxLines = 1
        )
    }
}

@Composable
private fun CustomBatteryContent(
    def: CustomTileDef,
    fontScale: Float = 1f,
    contentColor: Color = Color.White
) {
    val context = LocalContext.current
    var percent by remember { mutableStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        fun applyIntent(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                percent = level * 100 / scale
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) = applyIntent(i)
        }
        // Sticky broadcast: registering returns the current state.
        applyIntent(
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            def.title.ifEmpty { "電池" },
            color = contentColor.copy(alpha = 0.85f),
            fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        Text(
            if (percent >= 0) "$percent%" else "--%",
            color = contentColor,
            fontSize = (30f * fontScale).sp,
            fontWeight = FontWeight.Light,
            maxLines = 1
        )
        if (charging) {
            Text(
                "充電中",
                color = contentColor.copy(alpha = 0.85f),
                fontSize = (11f * fontScale.coerceAtLeast(0.75f)).sp
            )
        }
    }
}

@Composable
private fun CustomDateContent(
    def: CustomTileDef,
    fontScale: Float = 1f,
    contentColor: Color = Color.White
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            // Minute-boundary check is enough to catch the date change.
            delay((60 - now.second) * 1000L + 50L)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            def.title.ifEmpty { "日付" },
            color = contentColor.copy(alpha = 0.85f),
            fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        Text(
            now.format(DateTimeFormatter.ofPattern("M月d日（E）")),
            color = contentColor,
            fontSize = (26f * fontScale).sp,
            fontWeight = FontWeight.Light,
            maxLines = 1
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("yyyy年")),
            color = contentColor.copy(alpha = 0.85f),
            fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
            maxLines = 1
        )
    }
}

private data class WeatherInfo(
    val temp: Double,
    val code: Int,
    val maxTemp: Double?,
    val minTemp: Double?,
    val precipProb: Int?
)

/** Process-wide weather cache: one fetch per location per hour. */
private object WeatherCache {
    private val entries = mutableMapOf<String, Pair<Long, WeatherInfo>>()

    @Synchronized
    fun get(key: String): Pair<Long, WeatherInfo>? = entries[key]

    @Synchronized
    fun put(key: String, info: WeatherInfo) {
        entries[key] = System.currentTimeMillis() to info
    }
}

private fun weatherCodeLabel(code: Int): String = when (code) {
    0 -> "快晴"
    1 -> "晴れ"
    2 -> "晴れ時々曇り"
    3 -> "曇り"
    45, 48 -> "霧"
    51, 53, 55 -> "霧雨"
    56, 57 -> "着氷性の霧雨"
    61 -> "小雨"
    63 -> "雨"
    65 -> "大雨"
    66, 67 -> "着氷性の雨"
    71 -> "小雪"
    73 -> "雪"
    75 -> "大雪"
    77 -> "霧雪"
    80 -> "にわか雨"
    81 -> "にわか雨"
    82 -> "激しいにわか雨"
    85, 86 -> "にわか雪"
    95 -> "雷雨"
    96, 99 -> "雹を伴う雷雨"
    else -> "不明"
}

/** Open-Meteo forecast fetch (no API key). Null on any failure. */
private fun fetchWeather(lat: Double, lon: Double): WeatherInfo? =
    runCatching {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=" + lat + "&longitude=" + lon +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min," +
                "precipitation_probability_max" +
                "&timezone=Asia%2FTokyo"
        )
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return@runCatching null
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val current = root.getJSONObject("current")
            val daily = root.optJSONObject("daily")
            fun dailyFirst(name: String): Double? {
                val arr = daily?.optJSONArray(name) ?: return null
                return if (arr.length() > 0 && !arr.isNull(0)) {
                    arr.optDouble(0)
                } else {
                    null
                }
            }
            WeatherInfo(
                temp = current.getDouble("temperature_2m"),
                code = current.getInt("weather_code"),
                maxTemp = dailyFirst("temperature_2m_max"),
                minTemp = dailyFirst("temperature_2m_min"),
                precipProb = dailyFirst("precipitation_probability_max")
                    ?.roundToInt()
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

@Composable
private fun CustomWeatherContent(
    def: CustomTileDef,
    fontScale: Float = 1f,
    contentColor: Color = Color.White
) {
    val key = def.lat.toString() + "," + def.lon.toString()
    var info by remember(key) {
        mutableStateOf(WeatherCache.get(key)?.second)
    }
    var failed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        while (true) {
            val cached = WeatherCache.get(key)
            val fresh = cached != null &&
                System.currentTimeMillis() - cached.first < 60 * 60 * 1000L
            if (fresh) {
                info = cached.second
            } else {
                val fetched = withContext(Dispatchers.IO) {
                    fetchWeather(def.lat, def.lon)
                }
                if (fetched != null) {
                    WeatherCache.put(key, fetched)
                    info = fetched
                    failed = false
                } else if (info == null) {
                    failed = true
                }
            }
            // Re-check every minute; the cache gate keeps fetches
            // to at most once an hour per location.
            delay(60 * 1000L)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            def.title.ifEmpty { "天気" },
            color = contentColor.copy(alpha = 0.85f),
            fontSize = (12f * fontScale.coerceAtLeast(0.75f)).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        val w = info
        if (w == null) {
            Text(
                if (failed) "取得できません" else "取得中…",
                color = contentColor,
                fontSize = (14f * fontScale.coerceAtLeast(0.75f)).sp,
                maxLines = 1
            )
        } else {
            Text(
                w.temp.roundToInt().toString() + "° " +
                    weatherCodeLabel(w.code),
                color = contentColor,
                fontSize = (24f * fontScale).sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Detail line only when the tile is big enough for it;
            // small tiles keep just temperature + condition.
            if (fontScale > 0.6f) {
                val parts = mutableListOf<String>()
                if (w.maxTemp != null && w.minTemp != null) {
                    parts += w.maxTemp.roundToInt().toString() + "°/" +
                        w.minTemp.roundToInt().toString() + "°"
                }
                if (w.precipProb != null) {
                    parts += "降水 " + w.precipProb + "%"
                }
                if (parts.isNotEmpty()) {
                    Text(
                        parts.joinToString("  "),
                        color = contentColor.copy(alpha = 0.85f),
                        fontSize = (12f *
                            fontScale.coerceAtLeast(0.75f)).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
