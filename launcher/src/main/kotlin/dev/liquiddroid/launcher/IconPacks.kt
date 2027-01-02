package dev.liquiddroid.launcher

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.TypedValue
import org.xmlpull.v1.XmlPullParser

internal data class PackInfo(val name: String, val title: String, val installed: Long, val updated: Long) {
    val key = installationKey(name, installed)
}

private val actions = listOf("org.adw.launcher.THEMES", "ch.deletescape.lawnchair.ICONPACK", "com.novalauncher.THEME")

// PackageManager queries run in this profile. Never bind to or start a pack's activity.
internal fun installedPacks(pm: PackageManager): List<PackInfo> = actions
    .flatMap { action -> runCatching { pm.queryIntentActivities(Intent(action), 0) }.getOrDefault(emptyList()) }
    .mapNotNull { it.activityInfo }
    .filter { it.exported && it.enabled && it.applicationInfo.enabled &&
        it.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED == 0 }
    .distinctBy { it.packageName }
    .mapNotNull { activity ->
        runCatching {
            val pkg = pm.getPackageInfo(activity.packageName, 0)
            val title = pm.getApplicationLabel(activity.applicationInfo).toString().take(60)
                .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.trim()
            PackInfo(pkg.packageName, title.ifBlank { pkg.packageName }, pkg.firstInstallTime, pkg.lastUpdateTime)
        }.getOrNull()
    }.sortedBy { it.title.lowercase() }

// Only Android-compiled appfilter XML and literal drawable names. No scripts, raw XML,
// untrusted drawable inflation, paths, mask composition or package contexts with code.
internal class IconPack private constructor(
    val info: PackInfo,
    private val resources: Resources,
    private val entries: Map<String, String>
) {
    fun maps(component: String) = component in entries

    fun image(component: String, pixels: Int): Bitmap? {
        val name = entries[component] ?: return null
        return runCatching {
            val id = resources.localId(info.name, "drawable", name)
            val value = TypedValue()
            val bytes = resources.openRawResource(id, value).use { input ->
                val file = value.string?.toString().orEmpty()
                if (!file.endsWith(".png") && !file.endsWith(".webp")) return null
                input.boundedBytes(1024 * 1024) ?: return null
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (!supportedRaster(options.outMimeType, options.outWidth, options.outHeight)) return null
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > pixels * 2) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
    }

    companion object {
        fun open(pm: PackageManager, pack: PackInfo, components: Set<String>): IconPack? = runCatching {
            val res = pm.getResourcesForApplication(pack.name)
            val xml = res.localId(pack.name, "xml", "appfilter")
            // Bound decompression before asking the platform to parse binary XML.
            res.openRawResource(xml).use { if (it.boundedBytes(5 * 1024 * 1024) == null) return null }
            val map = mutableMapOf<String, String>()
            res.getXml(xml).use { parser ->
                var events = 0
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (++events > 100_000 || parser.depth > 12) return null
                    if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
                    val component = parser.getAttributeValue(null, "component") ?: continue
                    if (component.length !in 3..512) continue
                    val id = ComponentName.unflattenFromString(component.removeSurrounding("ComponentInfo{", "}"))
                        ?.flattenToString() ?: continue
                    if (id !in components) continue
                    val drawable = parser.getAttributeValue(null, "drawable") ?: continue
                    if (safeDrawable(drawable)) map.putIfAbsent(id, drawable)
                }
            }
            val live = pm.getPackageInfo(pack.name, 0)
            if (live.firstInstallTime != pack.installed || live.lastUpdateTime != pack.updated) return null
            IconPack(pack, res, map)
        }.getOrNull()
    }
}

// Only the chosen package knows its resource IDs. Android can resolve aliases to
// another package, so validate the resolved entry as well as its symbolic name.
@SuppressLint("DiscouragedApi")
private fun Resources.localId(owner: String, kind: String, name: String): Int {
    val id = getIdentifier(name, kind, owner)
    require(id != 0 && getResourcePackageName(id) == owner && getResourceTypeName(id) == kind)
    val value = TypedValue()
    getValue(id, value, true)
    require(getResourcePackageName(value.resourceId) == owner && getResourceTypeName(value.resourceId) == kind)
    return id
}
