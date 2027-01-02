package dev.liquiddroid.launcher

import android.app.WallpaperManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private fun sceneDirectory(context: Context) = File(context.noBackupFilesDir, "lock-design")

private fun photoFile(context: Context, id: String): File {
    require(validPhotoId(id))
    return File(sceneDirectory(context), "$id.jpg")
}

// Only one frame from the explicitly picked image is kept on this device.
// No persistable URI grants, broad storage permission, GPS or EXIF metadata.
internal fun importLockPhoto(context: Context, uri: Uri, id: String): Boolean {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || !validPhotoId(id)) return false
    val output = photoFile(context, id)
    val parent = output.parentFile ?: return false
    val stage = File(parent, "$id.part")
    return try {
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) return false
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(info.mimeType.startsWith("image/") && w in 1..32768 && h in 1..32768)
            require(w.toLong() * h <= 128_000_000L)
            val scale = minOf(1f, 2304f / maxOf(w, h))
            decoder.setTargetSize(maxOf(1, (w * scale).roundToInt()), maxOf(1, (h * scale).roundToInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
        }
        try {
            stage.outputStream().use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) throw IOException()
                it.fd.sync()
            }
            !output.exists() && stage.renameTo(output)
        } finally {
            bitmap.recycle()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    } finally {
        stage.delete()
    }
}

internal fun loadLockPhoto(context: Context, id: String?): Bitmap? =
    if (id == null || !validPhotoId(id)) null else {
        val file = photoFile(context, id)
        if (file.isFile) BitmapFactory.decodeFile(file.path) else null
    }

internal fun newPhotoId() = UUID.randomUUID().toString().replace("-", "")

internal fun removeLockPhoto(context: Context, id: String?) {
    if (id != null && validPhotoId(id)) photoFile(context, id).delete()
}

// An explicit handoff after the user has seen the wallpaper alone. The
// system picker decides which screens it supports and owns confirmation.
// Never grant access to noBackupFilesDir or send a clock, alert or widget.
internal fun lockWallpaperIntent(context: Context, bitmap: Bitmap): Intent? {
    val manager = WallpaperManager.getInstance(context)
    val folder = File(context.cacheDir, "lock-preview")
    if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return null
    if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) return null
    val output = File.createTempFile("wall-", ".jpg", folder)
    var issued = false
    try {
        output.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) return null }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".wallpaper", output)
        val request = manager.getCropAndSetWallpaperIntent(uri)
        val resolved = context.packageManager.resolveActivity(request, 0)?.activityInfo ?: return null
        if (resolved.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0) return null
        request.setClassName(resolved.packageName, resolved.name)
        request.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        issued = true
        return request
    } finally {
        if (!issued) output.delete()
    }
}

// A killed picker or editor may not get an onDispose or result. Collect
// only our own expired staging files. Always protect the committed photo
// and the currently restored draft, including its Undo state.
internal fun cleanExpiredPhotos(context: Context, inUse: Set<String>, now: Long = System.currentTimeMillis()) {
    val cutoff = now - 24 * 60 * 60 * 1000L
    val saved = LockStyle.restore(context.homePreferences().getString("lockDesign", null)).photo
    sceneDirectory(context).listFiles()?.forEach { file ->
        val id = file.nameWithoutExtension
        if (file.extension in setOf("jpg", "part") && validPhotoId(id) &&
            file.lastModified() < cutoff && id != saved && id !in inUse) file.delete()
    }
    cleanLockExports(context, cutoff)
}

internal fun cleanLockExports(context: Context, before: Long = Long.MAX_VALUE) {
    File(context.cacheDir, "lock-preview").listFiles()?.forEach {
        if (it.name.startsWith("wall-") && it.extension == "jpg" && it.lastModified() < before) it.delete()
    }
}
