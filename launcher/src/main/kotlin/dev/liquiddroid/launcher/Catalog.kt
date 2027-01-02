package dev.liquiddroid.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.graphics.createBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class App(
    val id: String, val name: String, val info: LauncherActivityInfo, val installation: String,
    val followsHome: Boolean
) {
    val packageName get() = info.componentName.packageName
    private val index = searchLetters(name)
    fun rank(search: AppSearch) = search.rank(name, index, packageName)
}

internal fun readApps(context: Context, launcher: LauncherApps): List<App> {
    // LauncherApps may synthesize entries that lead to App info. Only include real MAIN activities.
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val actual = context.packageManager.queryIntentActivities(intent, PackageManager.GET_META_DATA)
        .mapNotNull { it.activityInfo }
        .filter { it.exported && it.enabled && it.packageName != context.packageName }
        .associate { android.content.ComponentName(it.packageName, it.name) to
            (it.applicationInfo.metaData?.getBoolean(FOLLOW_STYLE) == true) }
    val collator = Collator.getInstance()
    val owner = Process.myUserHandle()
    val installations = mutableMapOf<String, String>()
    return launcher.getActivityList(null, owner)
        .filter { it.user == owner && it.componentName in actual }
        .map { info ->
            val label = runCatching { info.label.toString().trim() }.getOrNull().orEmpty()
            val name = info.componentName.packageName
            val installation = installations.getOrPut(name) {
                installationKey(name, runCatching { info.firstInstallTime }.getOrDefault(0L))
            }
            App(info.componentName.flattenToString(), label.ifBlank { name }, info, installation,
                actual[info.componentName] == true)
        }
        .distinctBy(App::id)
        .sortedWith { a, b -> collator.compare(a.name, b.name) }
}

internal fun initialLayout(apps: List<App>, pm: PackageManager): Layout {
    // Main selectors alone regularly resolve to Android's chooser. Ask the same
    // profile for the real default handlers, then match only known launcher entries.
    // None of these intents is launched, and there is no address or phone lookup.
    val installed = apps.groupBy(App::packageName)
    fun shortcut(vararg requests: Intent): String? {
        for (request in requests) {
            val owner = runCatching {
                pm.resolveActivity(request, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            }.getOrNull()
            if (owner != null) installed[owner]?.firstOrNull()?.let { return it.id }
        }
        return null
    }
    fun category(name: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, name)
    val favorites = listOfNotNull(
        shortcut(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), Intent(Intent.ACTION_DIAL)),
        shortcut(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE),
            category(Intent.CATEGORY_APP_BROWSER)),
        shortcut(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), category(Intent.CATEGORY_APP_MESSAGING)),
        shortcut(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        shortcut(category(Intent.CATEGORY_APP_GALLERY)), shortcut(category(Intent.CATEGORY_APP_EMAIL)),
        shortcut(category(Intent.CATEGORY_APP_MUSIC)), shortcut(category(Intent.CATEGORY_APP_CALENDAR))
    )
    return Layout.initial(apps.map { it.id }, favorites)
}

internal data class Artwork(
    val full: ImageBitmap, val symbol: ImageBitmap?, val monochrome: Boolean,
    val levels: IconLevels = IconLevels()
) {
    val foreground get() = levels.tone
}

internal data class IconBox(val left: Int, val top: Int, val width: Int, val height: Int)

/** Fit legacy bitmaps within the plate without turning a wide logo into a square. */
internal fun fitIcon(width: Int, height: Int, pixels: Int, inset: Int): IconBox {
    val side = (pixels - inset * 2).coerceAtLeast(1)
    if (width <= 0 || height <= 0 || width == height) return IconBox(inset, inset, side, side)
    fun fit(span: Int) = ((span.toLong() * side + maxOf(width, height) / 2) /
        maxOf(width, height)).toInt().coerceAtLeast(1)
    val w = fit(width)
    val h = fit(height)
    return IconBox((pixels - w) / 2, (pixels - h) / 2, w, h)
}

internal class IconCache(private val pixels: Int) {
    // Android launchers conventionally request a 48dp resource at a density
    // high enough for the actual destination. Bound both decode and cache.
    private val density = ((pixels * 160 + 47) / 48).coerceIn(160, 640)
    // Budget the decoded pixels rather than assuming all devices and layers
    // have the same dimensions. Coalesce racing visible and speculative reads.
    private val cache = object : LruCache<String, Artwork>(
        (Runtime.getRuntime().maxMemory() / 10 / 1024).coerceIn(6 * 1024L, 24 * 1024L).toInt()
    ) {
        override fun sizeOf(key: String, value: Artwork): Int {
            val layers = if (value.symbol == null) 1 else 2
            return (value.full.width * value.full.height * 4 * layers + 1023) / 1024
        }
    }
    private val stripes = Array(16) { Mutex() }
    private val workers = Dispatchers.IO.limitedParallelism(2)
    @Volatile private var generation = 0L
    fun clear() = synchronized(cache) {
        generation++
        cache.evictAll()
    }
    private fun key(app: App, native: Boolean, color: Boolean, pack: IconPack?) =
        "${app.installation}:${app.id}:$native:$color:${pack?.info?.key}:${pack?.info?.updated}"

    operator fun get(app: App, native: Boolean, color: Boolean, pack: IconPack?): Artwork? =
        cache[key(app, native, color, pack)]

    suspend fun load(app: App, native: Boolean, color: Boolean = false, pack: IconPack? = null): Artwork? =
        withContext(workers) {
            val source = pack.takeUnless { native }
            val key = key(app, native, color, source)
            stripes[key.hashCode() and stripes.lastIndex].withLock {
                val request = generation
                cache[key] ?: (source?.image(app.id, pixels)?.let { packed ->
                    // Center without stretching a rectangular resource or altering the original APK.
                    val bitmap = createBitmap(pixels, pixels)
                    val scale = pixels.toFloat() / maxOf(packed.width, packed.height)
                    val x = (pixels - packed.width * scale) * .5f
                    val y = (pixels - packed.height * scale) * .5f
                    Canvas(bitmap).drawBitmap(packed, null, android.graphics.RectF(x, y, pixels - x, pixels - y),
                        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    Artwork(bitmap.asImageBitmap(), null, false)
                } ?: original(app, native, color))?.also { art ->
                    synchronized(cache) {
                        if (request == generation) cache.put(key, art)
                    }
                }
            }
        }

    private fun original(app: App, native: Boolean, color: Boolean) = runCatching {
        val icon = if (native) app.info.getBadgedIcon(0) else app.info.getIcon(density)
        val full = createBitmap(pixels, pixels)
        val canvas = Canvas(full)
        var symbol: Bitmap? = null
        var background = 0
        var monochrome = false
        if (native) {
            // Draw the complete Android drawable, including its mask and profile badge.
            icon.paint(canvas, 0, preserveAspect = icon !is AdaptiveIconDrawable)
        } else if (icon is AdaptiveIconDrawable) {
            // Preserve the safe zone when removing Android's device-specific outer mask.
            val inset = -(pixels * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
            icon.background?.paint(canvas, inset)
            if (color) background = full.getPixel(pixels / 2, pixels / 2)
            icon.foreground?.paint(canvas, inset)
            val themeLayer = if (!color && Build.VERSION.SDK_INT >= 33) icon.monochrome else null
            monochrome = themeLayer != null
            val glyph = themeLayer ?: icon.foreground
            if (glyph != null) {
                symbol = createBitmap(pixels, pixels)
                glyph.paint(Canvas(symbol), inset)
                // Some legacy adaptive icons put a complete opaque tile in the foreground.
                // Alpha-tinting that layer would turn it into a blank square.
                if ((symbol.getPixel(0, 0) ushr 24) > 245 &&
                    (symbol.getPixel(pixels - 1, pixels - 1) ushr 24) > 245) {
                    symbol = null
                    monochrome = false
                } else if (!monochrome && !color) {
                    // Adaptive foregrounds can include a long translucent drop shadow
                    // intended to end at the manufacturer's mask. Keep the solid emblem.
                    val rgba = IntArray(pixels * pixels)
                    symbol.getPixels(rgba, 0, pixels, 0, 0, pixels, pixels)
                    if (rgba.count { (it ushr 24) > 200 } > rgba.size / 30) {
                        for (i in rgba.indices) {
                            val opacity = (((rgba[i] ushr 24) - 60) * 255 / 195).coerceIn(0, 255)
                            rgba[i] = (rgba[i] and 0xffffff) or (opacity shl 24)
                        }
                        symbol.setPixels(rgba, 0, pixels, 0, 0, pixels, pixels)
                    }
                }
            }
        } else {
            icon.paint(canvas, (pixels * .045f).toInt(), preserveAspect = true)
        }
        val levels = symbol?.let(::iconLevels) ?: IconLevels()
        // An application can draw the complete logo in the background
        // and supply an empty or shadow-only foreground. Keep its full art.
        if (levels.tone == Foreground.Unknown) {
            symbol = null
            monochrome = false
        }
        Artwork(full.asImageBitmap(), symbol?.asImageBitmap(), monochrome,
            if (background != 0) levels.copy(background = background) else levels)
    }.getOrNull()

    private fun Drawable.paint(canvas: Canvas, inset: Int, preserveAspect: Boolean = false) {
        if (preserveAspect) {
            val box = fitIcon(intrinsicWidth, intrinsicHeight, pixels, inset)
            setBounds(box.left, box.top, box.left + box.width, box.top + box.height)
        } else setBounds(inset, inset, pixels - inset, pixels - inset)
        draw(canvas)
    }
}
