package app.tilestart

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TileStartApp() }
    }
}

private fun Drawable.toBitmap(sizePx: Int = 192): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    return bmp
}

@Composable
fun TileStartApp() {
    val context = LocalContext.current
    val apps = remember { AppStore.loadApps(context) }
    val appsByPkg = remember(apps) { apps.associateBy { it.pkg } }
    val tiles = remember {
        mutableStateListOf<TileItem>().apply { addAll(AppStore.loadTiles(context, apps)) }
    }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var menuTile by remember { mutableStateOf<TileItem?>(null) }
    var tilesDragging by remember { mutableStateOf(false) }

    // ---- Widget hosting ----
    val widgets = remember { WidgetHostManager(context) }
    DisposableEffect(Unit) {
        widgets.start()
        onDispose { widgets.stop() }
    }
    var pendingWidgetId by remember { mutableStateOf(-1) }
    var pendingWidgetPkg by remember { mutableStateOf<String?>(null) }

    fun persist() = AppStore.saveTiles(context, tiles)

    fun finishAddWidget(id: Int) {
        // Prefer the live provider info; fall back to the package captured
        // at pick time so the tile is never dropped silently.
        val pkg = widgets.info(id)?.provider?.packageName ?: pendingWidgetPkg
        if (pkg != null) {
            tiles += TileItem(
                pkg = pkg,
                size = TileSize.WIDE,
                colorIndex = tiles.size % TilePalette.size,
                widgetId = id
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
            configLauncher.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            )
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

    fun launch(pkg: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !tilesDragging
        ) { page ->
            if (page == 0) {
                StartScreen(
                    tiles = tiles,
                    appsByPkg = appsByPkg,
                    widgets = widgets,
                    onTileClick = { launch(it.pkg) },
                    onTileLongClick = { menuTile = it },
                    onShowApps = { scope.launch { pagerState.animateScrollToPage(1) } },
                    onAddWidget = { startAddWidget() },
                    onMoveTile = { from, to ->
                        val t = tiles.removeAt(from)
                        tiles.add(to, t)
                    },
                    onDragFinished = { persist() },
                    onDraggingChanged = { tilesDragging = it }
                )
            } else {
                AppListScreen(
                    apps = apps,
                    pinned = tiles.map { it.pkg }.toSet(),
                    onAppClick = { launch(it.pkg) },
                    onPin = { app ->
                        tiles += TileItem(
                            pkg = app.pkg,
                            size = TileSize.MEDIUM,
                            colorIndex = tiles.size % TilePalette.size
                        )
                        persist()
                        scope.launch { pagerState.animateScrollToPage(0) }
                    }
                )
            }
        }
    }

    menuTile?.let { tile ->
        val index = tiles.indexOf(tile)
        TileMenuDialog(
            tile = tile,
            isWidget = tile.widgetId >= 0,
            isFirst = index <= 0,
            isLast = index < 0 || index >= tiles.size - 1,
            onDismiss = { menuTile = null },
            onResize = {
                if (index >= 0) {
                    tiles[index] = tile.copy(size = tile.size.next())
                    persist()
                }
                menuTile = null
            },
            onRecolor = {
                if (index >= 0) {
                    tiles[index] = tile.copy(colorIndex = (tile.colorIndex + 1) % TilePalette.size)
                    persist()
                }
                menuTile = null
            },
            onMove = { delta ->
                val target = index + delta
                if (index >= 0 && target in tiles.indices) {
                    tiles.removeAt(index)
                    tiles.add(target, tile)
                    persist()
                }
                menuTile = null
            },
            onUnpin = {
                if (index >= 0) {
                    if (tile.widgetId >= 0) widgets.delete(tile.widgetId)
                    tiles.removeAt(index)
                    persist()
                }
                menuTile = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartScreen(
    tiles: List<TileItem>,
    appsByPkg: Map<String, AppInfo>,
    widgets: WidgetHostManager,
    onTileClick: (TileItem) -> Unit,
    onTileLongClick: (TileItem) -> Unit,
    onShowApps: () -> Unit,
    onAddWidget: () -> Unit,
    onMoveTile: (Int, Int) -> Unit,
    onDragFinished: () -> Unit,
    onDraggingChanged: (Boolean) -> Unit
) {
    // Windows Phone "turnstile" exit animation: on tap, tiles flip away
    // in a left-to-right cascade, then the app launches.
    val flip = remember { Animatable(0f) }
    val flipScope = rememberCoroutineScope()
    var flipping by remember { mutableStateOf(false) }

    fun onTileTap(tile: TileItem) {
        if (flipping) return
        flipping = true
        flipScope.launch {
            flip.animateTo(
                1f,
                tween(durationMillis = 550, easing = FastOutSlowInEasing)
            )
            onTileClick(tile)
            delay(350)
            flip.snapTo(0f)
            flipping = false
        }
    }

    // Long-press drag to reorder app tiles. A long-press released without
    // moving opens the tile menu instead. The dragged tile's visual
    // position is tracked absolutely (dragVisual) so list reflows during
    // the drag cannot corrupt the drop target calculation.
    val gridState = rememberLazyGridState()
    var draggingPkg by remember { mutableStateOf<String?>(null) }
    var dragVisual by remember { mutableStateOf(Offset.Zero) }
    var lastDragLayoutOffset by remember { mutableStateOf(Offset.Zero) }
    var dragDistance by remember { mutableStateOf(0f) }
    var dragStartIndex by remember { mutableStateOf(-1) }
    var dragStartTime by remember { mutableStateOf(0L) }

    fun layoutOffsetOf(index: Int): Offset? =
        gridState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == index }
            ?.let { Offset(it.offset.x.toFloat(), it.offset.y.toFloat()) }

    // Index of the visible item that overlaps the dragged tile's visual
    // rect the most, or null when it overlaps nothing (yet).
    fun overlapTargetIndex(draggedIndex: Int): Int? {
        val infos = gridState.layoutInfo.visibleItemsInfo
        val dragInfo = infos.firstOrNull { it.index == draggedIndex }
            ?: return null
        val left = dragVisual.x
        val top = dragVisual.y
        val right = left + dragInfo.size.width
        val bottom = top + dragInfo.size.height
        var best: Int? = null
        var bestArea = 0
        for (item in infos) {
            if (item.index == draggedIndex) continue
            val overlapW = minOf(right, (item.offset.x + item.size.width).toFloat()) -
                maxOf(left, item.offset.x.toFloat())
            val overlapH = minOf(bottom, (item.offset.y + item.size.height).toFloat()) -
                maxOf(top, item.offset.y.toFloat())
            if (overlapW > 0 && overlapH > 0) {
                val area = (overlapW * overlapH).toInt()
                if (area > bestArea) {
                    bestArea = area
                    best = item.index
                }
            }
        }
        return best
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "スタート",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAddWidget) {
                Text("＋ウィジェット", color = Color.White)
            }
            TextButton(onClick = onShowApps) {
                Text("アプリ一覧 →", color = Color.White)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(
                tiles,
                key = { _, tile -> tile.pkg + "#" + tile.widgetId },
                span = { _, tile -> GridItemSpan(tile.size.colSpan) }
            ) { index, tile ->
                if (tile.widgetId >= 0) {
                    Box(
                        Modifier.aspectRatio(
                            tile.size.colSpan.toFloat() / tile.size.rowSpan.toFloat()
                        )
                    ) {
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
                                        onLongClick = { onTileLongClick(tile) }
                                    )
                            ) {
                                Text(
                                    "ウィジェット（読み込めません）",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                    }
                } else {
                    val app = appsByPkg[tile.pkg]
                    if (app != null) {
                        val isDragging = draggingPkg == tile.pkg
                        // During a reflow the dragged item's layout info can
                        // be missing for a frame; fall back to the last known
                        // offset instead of zero, which made the tile blink.
                        val curOffset = layoutOffsetOf(index)
                        if (isDragging && curOffset != null) {
                            SideEffect { lastDragLayoutOffset = curOffset }
                        }
                        val translation = if (isDragging) {
                            dragVisual - (curOffset ?: lastDragLayoutOffset)
                        } else {
                            Offset.Zero
                        }
                        Box(
                            Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    translationX = translation.x
                                    translationY = translation.y
                                }
                                .pointerInput(tile.pkg) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            onDraggingChanged(true)
                                            draggingPkg = tile.pkg
                                            dragStartIndex =
                                                tiles.indexOfFirst {
                                                    it.pkg == tile.pkg &&
                                                        it.widgetId < 0
                                                }
                                            dragVisual =
                                                layoutOffsetOf(dragStartIndex)
                                                    ?: Offset.Zero
                                            dragDistance = 0f
                                            dragStartTime =
                                                System.currentTimeMillis()
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragVisual += amount
                                            dragDistance += amount.getDistance()
                                            val di = tiles.indexOfFirst {
                                                it.pkg == tile.pkg &&
                                                    it.widgetId < 0
                                            }
                                            if (di >= 0) {
                                                val target =
                                                    overlapTargetIndex(di)
                                                if (target != null &&
                                                    target != di
                                                ) {
                                                    onMoveTile(di, target)
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            // Final commit: even if the live
                                            // swaps missed the drop point,
                                            // land the tile where it was
                                            // released.
                                            val di = tiles.indexOfFirst {
                                                it.pkg == tile.pkg &&
                                                    it.widgetId < 0
                                            }
                                            if (di >= 0) {
                                                val target =
                                                    overlapTargetIndex(di)
                                                if (target != null &&
                                                    target != di
                                                ) {
                                                    onMoveTile(di, target)
                                                }
                                            }
                                            val endIndex = tiles.indexOfFirst {
                                                it.pkg == tile.pkg &&
                                                    it.widgetId < 0
                                            }
                                            val moved = endIndex >= 0 &&
                                                dragStartIndex >= 0 &&
                                                endIndex != dragStartIndex
                                            val quick = System.currentTimeMillis() -
                                                dragStartTime < 700
                                            if (!moved && quick &&
                                                dragDistance < 30f
                                            ) {
                                                onTileLongClick(tile)
                                            } else if (moved) {
                                                onDragFinished()
                                            }
                                            draggingPkg = null
                                            onDraggingChanged(false)
                                        },
                                        onDragCancel = {
                                            draggingPkg = null
                                            onDraggingChanged(false)
                                        }
                                    )
                                }
                        ) {
                            TileView(
                                tile = tile,
                                app = app,
                                index = index,
                                flipProgress = flip.value,
                                onClick = { onTileTap(tile) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TileView(
    tile: TileItem,
    app: AppInfo,
    index: Int,
    flipProgress: Float,
    onClick: () -> Unit
) {
    val iconBitmap = remember(app.pkg) { app.icon.toBitmap().asImageBitmap() }
    val bg = Color(TilePalette[tile.colorIndex % TilePalette.size])
    // Per-tile stagger: columns sweep first, rows follow slightly.
    val delayFrac = ((index % 6) * 0.05f + (index / 6) * 0.02f).coerceAtMost(0.5f)
    val p = ((flipProgress - delayFrac) / 0.5f).coerceIn(0f, 1f)
    Box(
        Modifier
            .aspectRatio(tile.size.colSpan.toFloat() / tile.size.rowSpan.toFloat())
            .graphicsLayer {
                rotationY = p * 90f
                cameraDistance = 14f * density
                alpha = 1f - p * 0.35f
            }
            .background(bg)
            .clickable(onClick = onClick)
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
                    .size(if (tile.size == TileSize.WIDE) 44.dp else 54.dp),
                contentScale = ContentScale.Fit
            )
            Text(
                app.label,
                color = Color.White,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(
    apps: List<AppInfo>,
    pinned: Set<String>,
    onAppClick: (AppInfo) -> Unit,
    onPin: (AppInfo) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                "すべてのアプリ",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
            )
            Text(
                "長押しでスタートにピン留め",
                color = Color.Gray,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
        }
        items(apps) { app ->
            val iconBitmap = remember(app.pkg) { app.icon.toBitmap(128).asImageBitmap() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onAppClick(app) },
                        onLongClick = { if (app.pkg !in pinned) onPin(app) }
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

@Composable
fun TileMenuDialog(
    tile: TileItem,
    isWidget: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onDismiss: () -> Unit,
    onResize: () -> Unit,
    onRecolor: () -> Unit,
    onMove: (Int) -> Unit,
    onUnpin: () -> Unit
) {
    val sizeLabel = when (tile.size) {
        TileSize.SMALL -> "小"
        TileSize.MEDIUM -> "中"
        TileSize.WIDE -> "ワイド"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("タイル設定（現在：$sizeLabel）") },
        text = {
            Column {
                if (!isWidget) {
                    TextButton(onClick = onResize) { Text("サイズを変更する") }
                    TextButton(onClick = onRecolor) { Text("色を変更する") }
                }
                if (!isFirst) {
                    TextButton(onClick = { onMove(-1) }) { Text("前へ移動") }
                }
                if (!isLast) {
                    TextButton(onClick = { onMove(1) }) { Text("次へ移動") }
                }
                TextButton(onClick = onUnpin) {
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
