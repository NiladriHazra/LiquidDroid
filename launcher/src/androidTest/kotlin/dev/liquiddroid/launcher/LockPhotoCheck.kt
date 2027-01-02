package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import org.junit.Assert.*
import java.io.File

/** Exercise the same bounded importer with a disposable ContentResolver URI,
 * without picking a system photo or changing the Android wallpaper. */
internal fun verifyPrivateWallpaper(host: HomeActivity) {
    val location = File(host.cacheDir, "lock-preview").apply { mkdirs() }
    val id = newPhotoId()
    val file = File(location, "$id.png")
    val orphan = newPhotoId()
    val committed = host.store.lockStyle
    val picture = drawLockArt(LockArt.Tide, 1200)
    try {
        file.outputStream().use { assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val uri = FileProvider.getUriForFile(host, host.packageName + ".wallpaper", file)
        assertFalse(importLockPhoto(host, Uri.fromFile(file), id))
        assertTrue(importLockPhoto(host, uri, id))
        assertTrue(importLockPhoto(host, uri, orphan))
        assertTrue(file.delete())
        val normalized = requireNotNull(loadLockPhoto(host, id))
        assertEquals(2304, normalized.height)
        assertTrue(normalized.width in 1062..1065)
        assertNotEquals(normalized.getPixel(100, 100), normalized.getPixel(200, 1730))
        normalized.recycle()
        val restored = LockStyle.restore(committed.copy(art = LockArt.Photo, photo = id).encode())
        assertEquals(id, restored.photo)
        // Simulate an interrupted picker without changing the system clock.
        val expired = System.currentTimeMillis() + 25 * 60 * 60 * 1000L
        cleanExpiredPhotos(host, setOf(id), expired)
        assertNull("An abandoned private import survived", loadLockPhoto(host, orphan))
        requireNotNull(loadLockPhoto(host, restored.photo)).recycle()
        assertEquals(committed, host.store.lockStyle)
        assertNull(loadLockPhoto(host, "../$id"))
        assertFalse(importLockPhoto(host, uri, newPhotoId()))
    } finally {
        picture.recycle()
        file.delete()
        removeLockPhoto(host, id)
        removeLockPhoto(host, orphan)
    }
    assertNull(loadLockPhoto(host, id))
    report("Private wallpaper import, bounded decode and removal passed")
}
