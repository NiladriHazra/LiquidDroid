package dev.liquiddroid.launcher

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

// Only the shipped Pearl pair can cross this boundary. The private cache
// directory contains neither screenshots nor images from the user's phone.
internal fun pearlUri(context: Context, sky: Sky): Uri {
    require(sky == Sky.Pearl || sky == Sky.Midnight)
    val folder = File(context.cacheDir, "pearl")
    check(folder.isDirectory || folder.mkdirs() || folder.isDirectory)
    val output = File(folder, sky.file)
    if (!output.exists()) {
        val part = File.createTempFile("art", ".part", folder)
        try {
            context.assets.open(sky.file).use { input -> part.outputStream().use { input.copyTo(it) } }
            check(part.renameTo(output) || output.isFile)
        } finally {
            part.delete()
        }
    }
    return FileProvider.getUriForFile(context, "${context.packageName}.wallpaper", output)
}

internal fun wallpaperChoice(context: Context, sky: Sky): Intent? = runCatching {
    val manager = WallpaperManager.getInstance(context)
    if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) return null
    manager.getCropAndSetWallpaperIntent(pearlUri(context, sky))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}.getOrNull()
