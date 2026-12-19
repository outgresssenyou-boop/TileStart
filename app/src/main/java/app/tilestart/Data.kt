package app.tilestart

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

enum class TileSize(val colSpan: Int, val rowSpan: Int) {
    SMALL(1, 1),
    MEDIUM(2, 2),
    WIDE(4, 2),
    FULL(6, 2),
    TALL_S(1, 2),
    TALL_M(2, 3);

    fun next(): TileSize = when (this) {
        SMALL -> MEDIUM
        MEDIUM -> WIDE
        WIDE -> FULL
        FULL -> TALL_S
        TALL_S -> TALL_M
        TALL_M -> SMALL
    }
}

enum class TileKind { APP, WIDGET, CUSTOM }

data class TileItem(
    val pkg: String,
    val size: TileSize = TileSize.MEDIUM,
    val colorIndex: Int = 0,
    /** >= 0 when this tile hosts a widget; [pkg] then holds the provider package. */
    val widgetId: Int = -1,
    /** Free-placement cell coordinates on the 6-column grid. */
    val col: Int = 0,
    val row: Int = 0,
    /**
     * CUSTOM tiles are defined by a .tile text file; [pkg] then holds
     * the definition file name (e.g. "memo.tile"), not a package.
     */
    val kind: TileKind = if (widgetId >= 0) TileKind.WIDGET else TileKind.APP
)

/** Stable identity of a tile across copies (relocation replaces instances). */
val TileItem.key: String
    get() = if (kind == TileKind.CUSTOM) "custom:" + pkg else pkg + "#" + widgetId

/** Pure rectangle intersection test on the 6-column grid. */
fun rectsOverlap(
    c1: Int,
    r1: Int,
    s1: TileSize,
    c2: Int,
    r2: Int,
    s2: TileSize
): Boolean =
    c1 < c2 + s2.colSpan && c2 < c1 + s1.colSpan &&
        r1 < r2 + s2.rowSpan && r2 < r1 + s1.rowSpan

/** True when the rect (col,row,size) intersects this tile's cells. */
fun TileItem.overlaps(col: Int, row: Int, size: TileSize): Boolean =
    rectsOverlap(this.col, this.row, this.size, col, row, size)

fun List<TileItem>.isAreaFree(
    col: Int,
    row: Int,
    size: TileSize,
    excludeKeys: Set<String>
): Boolean = none { it.key !in excludeKeys && it.overlaps(col, row, size) }

/** First free position for [size], scanning rows top-down, columns left-right. */
fun List<TileItem>.firstFit(size: TileSize): Pair<Int, Int> {
    var row = 0
    while (true) {
        for (col in 0..(6 - size.colSpan)) {
            if (isAreaFree(col, row, size, emptySet())) return col to row
        }
        row++
    }
}

data class AppInfo(
    val pkg: String,
    val label: String,
    val icon: Drawable
)

/** Windows Phone style accent colors (ARGB). */
/** Home-screen background choices; index BG_WALLPAPER means "system wallpaper". */
val BgColors: List<Int> = listOf(
    0xFF0B0B0B.toInt(), // black
    0xFF4A4A52.toInt(), // gray
    0xFF1B3A6B.toInt(), // navy
    0xFF5B2A86.toInt(), // purple
    0xFF1F6B3A.toInt(), // green
    0xFF2E7CD6.toInt(), // blue
    0xFF0E6B6B.toInt(), // teal
    0xFF7A2440.toInt(), // wine
    0xFF8A8A92.toInt()  // light gray
)
// Must equal BgColors.size: stored bg values are indices into
// BgColors, and BG_WALLPAPER is the sentinel one past the last color.
const val BG_WALLPAPER = 9

/** Launch-effect choices (SettingsScreen); index into [LaunchEffectLabels]. */
const val EFFECT_TURNSTILE = 0
const val EFFECT_SINGLE = 1
const val EFFECT_FADE = 2
const val EFFECT_SLIDE = 3
const val EFFECT_NONE = 4
// Appended after EFFECT_NONE so stored values keep their meaning.
const val EFFECT_WP = 5

/** Tile surface styles (SettingsScreen); index into [TileStyleLabels]. */
const val TILE_STYLE_NORMAL = 0
const val TILE_STYLE_GLASS = 1
const val TILE_STYLE_CLEAR = 2

/** Frame color for the clear (frame-only) style; index into labels. */
const val CLEAR_FRAME_WHITE = 0
const val CLEAR_FRAME_BLACK = 1

val ClearFrameLabels = listOf(
    "白",
    "黒"
)

val TileStyleLabels = listOf(
    "通常",
    "ガラス（フロスト）",
    "透明（枠だけ）"
)

val LaunchEffectLabels = listOf(
    "ターンイル",
    "シングルフリップ",
    "フェード＆ズーム",
    "スライド",
    "なし",
    "左へ逃げる"
)

/** Names for [TilePalette] entries, used by .tile definition files. */
val TilePaletteNames: List<String> = listOf(
    "cobalt", "cyan", "teal", "green", "lime", "orange",
    "magenta", "purple", "red", "brown", "steel", "sky"
)

val TilePalette: List<Int> = listOf(
    0xFF0050EF.toInt(), // cobalt
    0xFF1BA1E2.toInt(), // cyan
    0xFF00ABA9.toInt(), // teal
    0xFF339933.toInt(), // green
    0xFF8CBF26.toInt(), // lime
    0xFFF09609.toInt(), // orange
    0xFFD80073.toInt(), // magenta
    0xFFA200FF.toInt(), // purple
    0xFFE51400.toInt(), // red
    0xFFA05000.toInt(), // brown
    0xFF647687.toInt(), // steel
    0xFF00AFF0.toInt()  // sky
)

object AppStore {

    private const val PREFS = "tilestart"
    private const val KEY_TILES = "tiles_json"

    fun loadApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return resolved
            .mapNotNull { ri ->
                val pkg = ri.activityInfo.packageName
                if (pkg == context.packageName) return@mapNotNull null
                AppInfo(
                    pkg = pkg,
                    label = ri.loadLabel(pm).toString(),
                    icon = ri.loadIcon(pm)
                )
            }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    fun loadTiles(context: Context, apps: List<AppInfo>): MutableList<TileItem> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_TILES, null)
        if (json != null) {
            val parsed = mutableListOf<TileItem>()
            var hasCoords = true
            val installed = apps.map { it.pkg }.toSet()
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pkg = o.getString("p")
                val wid = o.optInt("w", -1)
                // "k":"c" marks a custom (.tile) tile; old JSON has no
                // "k" and reads back as APP/WIDGET. Custom tiles skip
                // the installed-package filter: pkg is a file name.
                val kind = when {
                    o.optString("k") == "c" -> TileKind.CUSTOM
                    wid >= 0 -> TileKind.WIDGET
                    else -> TileKind.APP
                }
                if (kind == TileKind.CUSTOM || pkg in installed || wid >= 0) {
                    if (!o.has("x") || !o.has("y")) hasCoords = false
                    parsed += TileItem(
                        pkg = pkg,
                        size = runCatching { TileSize.valueOf(o.getString("s")) }
                            .getOrDefault(TileSize.MEDIUM),
                        colorIndex = o.optInt("c", 0),
                        widgetId = wid,
                        col = o.optInt("x", 0),
                        row = o.optInt("y", 0),
                        kind = kind
                    )
                }
            }
            if (hasCoords) return parsed
            // Layouts saved before free placement carry no coordinates:
            // pack them in saved order, which reproduces the old look.
            // A saved layout may legitimately be empty (for example,
            // after its last app tile was uninstalled), so do not fall
            // through to the first-run defaults when JSON exists.
            val placed = mutableListOf<TileItem>()
            for (t in parsed) {
                val (c, r) = placed.firstFit(t.size)
                placed += t.copy(col = c, row = r)
            }
            return placed
        }
        return defaultTiles(apps).toMutableList()
    }

    fun saveTiles(context: Context, tiles: List<TileItem>) {
        val arr = JSONArray()
        tiles.forEach { t ->
            val o = JSONObject().put("p", t.pkg).put("s", t.size.name)
                .put("c", t.colorIndex).put("w", t.widgetId)
                .put("x", t.col).put("y", t.row)
            if (t.kind == TileKind.CUSTOM) o.put("k", "c")
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_TILES, arr.toString()).apply()
    }

    fun loadBg(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("bg", 0)

    fun saveBg(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("bg", value).apply()
    }

    fun loadLock(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("lock_tiles", false)

    fun saveLock(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("lock_tiles", value).apply()
    }

    fun loadTilt(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("tilt_on", true)

    fun saveTilt(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("tilt_on", value).apply()
    }

    fun loadShowLabels(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("show_labels", true)

    fun saveShowLabels(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("show_labels", value).apply()
    }

    fun loadGlass(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("glass_on", false)

    fun saveGlass(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("glass_on", value).apply()
    }

    /**
     * Tile surface style. Installs from before the style choice only
     * have the glass_on boolean; migrate it (on = glass, off =
     * normal) until a style is saved explicitly.
     */
    fun loadTileStyle(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains("tile_style")) {
            return prefs.getInt("tile_style", TILE_STYLE_NORMAL)
                .coerceIn(0, TileStyleLabels.lastIndex)
        }
        return if (prefs.getBoolean("glass_on", false)) {
            TILE_STYLE_GLASS
        } else {
            TILE_STYLE_NORMAL
        }
    }

    fun saveTileStyle(context: Context, value: Int) {
        // Keep glass_on in sync so a downgrade to a build that only
        // knows the boolean still lands on the closest surface.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt("tile_style", value)
            .putBoolean("glass_on", value == TILE_STYLE_GLASS)
            .apply()
    }

    fun loadClearFrame(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("clear_frame", CLEAR_FRAME_WHITE)
            .coerceIn(0, ClearFrameLabels.lastIndex)

    fun saveClearFrame(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("clear_frame", value).apply()
    }

    fun loadEffect(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("launch_effect", 0)

    fun saveEffect(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("launch_effect", value).apply()
    }

    private fun defaultTiles(apps: List<AppInfo>): List<TileItem> {
        val preferred = listOf(
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.android.chrome",
            "com.google.android.GoogleCamera",
            "com.google.android.apps.photos",
            "com.google.android.gm",
            "com.google.android.apps.maps",
            "com.google.android.youtube",
            "com.android.settings",
            "jp.naver.line.android"
        )
        val byPkg = apps.associateBy { it.pkg }
        val picked = preferred.mapNotNull { byPkg[it] }.toMutableList()
        if (picked.size < 8) {
            apps.filter { a -> picked.none { it.pkg == a.pkg } }
                .take(8 - picked.size)
                .forEach { picked += it }
        }
        val sizes = listOf(
            TileSize.MEDIUM, TileSize.MEDIUM, TileSize.WIDE,
            TileSize.SMALL, TileSize.SMALL, TileSize.SMALL, TileSize.SMALL,
            TileSize.MEDIUM, TileSize.MEDIUM, TileSize.WIDE
        )
        val placed = mutableListOf<TileItem>()
        picked.take(10).forEachIndexed { i, app ->
            val size = sizes.getOrElse(i) { TileSize.MEDIUM }
            val (c, r) = placed.firstFit(size)
            placed += TileItem(
                pkg = app.pkg,
                size = size,
                colorIndex = 0,
                col = c,
                row = r
            )
        }
        return placed
    }
}

/**
 * A custom tile definition parsed from one .tile text file
 * (key=value lines; "#" starts a comment). Types: text, clock,
 * battery, date, weather. No command execution by design.
 */
data class CustomTileDef(
    val fileName: String,
    val type: String = "text",
    val title: String = "",
    val body: String = "",
    val colorIndex: Int = 0,
    val size: TileSize = TileSize.MEDIUM,
    /** Package launched on tap; empty means the tile is display-only. */
    val tapPkg: String = "",
    /** Weather tile location (lat=/lon= in the .tile file). */
    val lat: Double = 34.57,
    val lon: Double = 135.59
)

object CustomTiles {

    /** Android/data/app.tilestart/files/tiles (no permission needed). */
    fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "tiles")

    /**
     * Create the tiles directory and drop sample definitions. A
     * marker file (.samples) records which samples were already
     * offered, so new sample types reach existing installs while
     * samples the user deleted do not come back.
     */
    fun ensureSamples(context: Context) {
        val d = dir(context)
        if (!d.exists() && !d.mkdirs()) return
        val marker = File(d, ".samples")
        val offered = if (marker.exists()) {
            marker.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                .toMutableSet()
        } else if (d.listFiles { f -> f.name.endsWith(".tile") }
                ?.isNotEmpty() == true
        ) {
            // Existing install from before the marker existed: the
            // original three samples were already offered.
            mutableSetOf("memo.tile", "clock.tile", "battery.tile")
        } else {
            mutableSetOf()
        }
        val samples = mapOf(
            "memo.tile" to """
                # 自作タイルのサンプル。書き換えて保存すると即反映されます。
                type=text
                title=メモ
                body=ここに好きな文章
                color=teal
                size=wide
                tap=
            """.trimIndent(),
            "clock.tile" to """
                type=clock
                title=
                color=cobalt
                size=medium
                tap=com.google.android.deskclock
            """.trimIndent(),
            "battery.tile" to """
                type=battery
                title=電池
                color=green
                size=small
                tap=
            """.trimIndent(),
            "date.tile" to """
                type=date
                title=
                color=purple
                size=medium
                tap=com.google.android.calendar
            """.trimIndent(),
            "weather.tile" to """
                # lat/lon で場所を指定（既定は藤井寺）。Open-Meteo使用、APIキー不要。
                type=weather
                title=天気
                color=sky
                size=wide
                lat=34.57
                lon=135.59
                tap=https://tenki.jp/forecast/6/30/6200/27226/
            """.trimIndent()
        )
        var changed = false
        samples.forEach { (name, text) ->
            if (name !in offered) {
                val f = File(d, name)
                if (!f.exists()) {
                    runCatching { f.writeText(text + "\n") }
                }
                offered += name
                changed = true
            }
        }
        if (changed || !marker.exists()) {
            runCatching {
                marker.writeText(offered.sorted().joinToString("\n") + "\n")
            }
        }
    }

    /** All current definitions, keyed by file name. */
    fun loadDefs(context: Context): Map<String, CustomTileDef> {
        val d = dir(context)
        val files = d.listFiles { f -> f.isFile && f.name.endsWith(".tile") }
            ?: return emptyMap()
        return files.sortedBy { it.name }
            .mapNotNull { f -> runCatching { parse(f) }.getOrNull() }
            .associateBy { it.fileName }
    }

    private fun parse(file: File): CustomTileDef {
        val kv = mutableMapOf<String, String>()
        file.readLines().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val eq = line.indexOf('=')
            if (eq > 0) {
                kv[line.substring(0, eq).trim().lowercase()] =
                    line.substring(eq + 1).trim()
            }
        }
        val colorIdx = TilePaletteNames.indexOf(
            kv["color"]?.lowercase() ?: ""
        ).let { if (it >= 0) it else 0 }
        val size = when (kv["size"]?.lowercase()) {
            "small" -> TileSize.SMALL
            "wide" -> TileSize.WIDE
            "full" -> TileSize.FULL
            "tall_s", "talls" -> TileSize.TALL_S
            "tall_m", "tallm" -> TileSize.TALL_M
            else -> TileSize.MEDIUM
        }
        val type = kv["type"]?.lowercase()
            ?.takeIf {
                it == "clock" || it == "battery" ||
                    it == "date" || it == "weather"
            } ?: "text"
        return CustomTileDef(
            fileName = file.name,
            type = type,
            title = kv["title"] ?: "",
            body = (kv["body"] ?: "").replace("\\n", "\n"),
            colorIndex = colorIdx,
            size = size,
            tapPkg = kv["tap"] ?: "",
            lat = kv["lat"]?.toDoubleOrNull() ?: 34.57,
            lon = kv["lon"]?.toDoubleOrNull() ?: 135.59
        )
    }
}
