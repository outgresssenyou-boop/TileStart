package app.tilestart

import android.content.ComponentName
import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Layout export / import.
 *
 * Debug APKs from CI change signing key every build, so updating
 * means uninstall + reinstall and the layout resets. This backup
 * file (JSON, versioned) carries the tile layout, the settings and
 * the .tile definition files so a reinstall can restore everything.
 *
 * Widget tiles cannot carry their widgetId across installs (ids are
 * per-install), so the provider component is stored instead and the
 * import side tries to re-bind a fresh id to it.
 */
object LayoutBackup {

    const val FORMAT_VERSION = 1

    data class ImportTile(
        val tile: TileItem,
        /** Widget provider to re-bind on import; null for non-widgets. */
        val provider: ComponentName?
    )

    data class Parsed(
        val tiles: List<ImportTile>,
        val lockTiles: Boolean?,
        val tiltEnabled: Boolean?,
        val tileStyle: Int?,
        val clearFrame: Int?,
        val launchEffect: Int?,
        /** .tile file name -> file content. */
        val customFiles: Map<String, String>
    )

    /**
     * Serialize the current state. [providerOf] resolves a widget
     * tile's provider component (null when unknown).
     */
    fun exportJson(
        context: Context,
        tiles: List<TileItem>,
        providerOf: (TileItem) -> ComponentName?
    ): String {
        val tileArr = JSONArray()
        tiles.forEach { t ->
            val o = JSONObject()
                .put("p", t.pkg)
                .put("s", t.size.name)
                .put("c", t.colorIndex)
                .put("w", t.widgetId)
                .put("x", t.col)
                .put("y", t.row)
            if (t.kind == TileKind.CUSTOM) o.put("k", "c")
            if (t.kind == TileKind.WIDGET) {
                providerOf(t)?.let { provider ->
                    o.put("wpkg", provider.packageName)
                    o.put("wcls", provider.className)
                }
            }
            tileArr.put(o)
        }
        val settings = JSONObject()
            .put("lock", AppStore.loadLock(context))
            .put("tilt", AppStore.loadTilt(context))
            // "glass" stays for older builds; "tileStyle" is the
            // current three-way surface choice.
            .put(
                "glass",
                AppStore.loadTileStyle(context) == TILE_STYLE_GLASS
            )
            .put("tileStyle", AppStore.loadTileStyle(context))
            .put("clearFrame", AppStore.loadClearFrame(context))
            .put("effect", AppStore.loadEffect(context))
        val custom = JSONObject()
        val dir = CustomTiles.dir(context)
        dir.listFiles { f -> f.isFile && f.name.endsWith(".tile") }
            ?.sortedBy { it.name }
            ?.forEach { f ->
                runCatching { custom.put(f.name, f.readText()) }
            }
        return JSONObject()
            .put("app", "tilestart")
            .put("version", FORMAT_VERSION)
            .put("tiles", tileArr)
            .put("settings", settings)
            .put("customTiles", custom)
            .toString(2)
    }

    /**
     * Parse a backup file. Accepts the current format, a bare tile
     * array (the raw saved layout JSON) and objects without a
     * version field. Returns null for anything unusable instead of
     * throwing, so a broken file cannot crash the launcher.
     */
    fun parse(text: String): Parsed? = runCatching {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val root: JSONObject
        val tileArr: JSONArray
        if (trimmed.startsWith("[")) {
            root = JSONObject()
            tileArr = JSONArray(trimmed)
        } else {
            root = JSONObject(trimmed)
            tileArr = root.optJSONArray("tiles") ?: return null
        }
        val tiles = mutableListOf<ImportTile>()
        for (i in 0 until tileArr.length()) {
            val o = tileArr.optJSONObject(i) ?: continue
            val pkg = o.optString("p")
            if (pkg.isEmpty()) continue
            val wid = o.optInt("w", -1)
            val kind = when {
                o.optString("k") == "c" -> TileKind.CUSTOM
                wid >= 0 || o.has("wpkg") -> TileKind.WIDGET
                else -> TileKind.APP
            }
            val provider = if (kind == TileKind.WIDGET) {
                val wpkg = o.optString("wpkg").ifEmpty { pkg }
                val wcls = o.optString("wcls")
                if (wcls.isNotEmpty()) ComponentName(wpkg, wcls) else null
            } else {
                null
            }
            tiles += ImportTile(
                tile = TileItem(
                    pkg = pkg,
                    size = runCatching { TileSize.valueOf(o.optString("s")) }
                        .getOrDefault(TileSize.MEDIUM),
                    colorIndex = o.optInt("c", 0),
                    // Widget ids are re-allocated on import.
                    widgetId = -1,
                    col = o.optInt("x", 0).coerceIn(0, 5),
                    row = o.optInt("y", 0).coerceAtLeast(0),
                    kind = kind
                ),
                provider = provider
            )
        }
        if (tiles.isEmpty()) return null
        val settings = root.optJSONObject("settings")
        fun optBool(key: String): Boolean? =
            if (settings?.has(key) == true) settings.optBoolean(key) else null
        val custom = mutableMapOf<String, String>()
        root.optJSONObject("customTiles")?.let { obj ->
            val names = obj.keys()
            while (names.hasNext()) {
                val name = names.next()
                // Only plain .tile file names; never paths.
                if (name.endsWith(".tile") && !name.contains('/') &&
                    !name.contains('\\')
                ) {
                    custom[name] = obj.optString(name)
                }
            }
        }
        Parsed(
            tiles = tiles,
            lockTiles = optBool("lock"),
            tiltEnabled = optBool("tilt"),
            // New backups carry tileStyle; older ones only the
            // glass boolean, which maps to glass / normal.
            tileStyle = if (settings?.has("tileStyle") == true) {
                settings.optInt("tileStyle", TILE_STYLE_NORMAL)
                    .coerceIn(0, TileStyleLabels.lastIndex)
            } else {
                optBool("glass")?.let {
                    if (it) TILE_STYLE_GLASS else TILE_STYLE_NORMAL
                }
            },
            // Older backups have no clearFrame; null keeps the
            // current frame color on import.
            clearFrame = if (settings?.has("clearFrame") == true) {
                settings.optInt("clearFrame", CLEAR_FRAME_WHITE)
                    .coerceIn(0, ClearFrameLabels.lastIndex)
            } else {
                null
            },
            launchEffect = if (settings?.has("effect") == true) {
                settings.optInt("effect", 0)
                    .coerceIn(0, LaunchEffectLabels.lastIndex)
            } else {
                null
            },
            customFiles = custom
        )
    }.getOrNull()

    /** Write imported .tile definitions back into the tiles directory. */
    fun writeCustomFiles(context: Context, files: Map<String, String>) {
        if (files.isEmpty()) return
        val dir = CustomTiles.dir(context)
        if (!dir.exists()) dir.mkdirs()
        files.forEach { (name, content) ->
            runCatching { File(dir, name).writeText(content) }
        }
    }
}
