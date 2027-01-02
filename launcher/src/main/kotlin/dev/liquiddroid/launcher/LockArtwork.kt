package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Original Liquid Home compositions in a 480 × 1040 artboard. The preview and
// the large wallpaper share the same curves. No screenshot or display capture.
internal fun drawLockArt(art: LockArt, width: Int): Bitmap {
    val picture = createBitmap(width, (width * 1040f / 480f).roundToInt())
    val c = Canvas(picture)
    c.scale(width / 480f, picture.height / 1040f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    fun color(value: Long) = value.toInt()
    fun fade(x: Int, y: Int, u: Int, v: Int, vararg stops: Long) = LinearGradient(
        x.toFloat(), y.toFloat(), u.toFloat(), v.toFloat(),
        stops.map(::color).toIntArray(), null, Shader.TileMode.CLAMP
    )
    fun wash(shader: Shader) {
        paint.shader = shader
        paint.style = Paint.Style.FILL
        c.drawRect(-1f, -1f, 481f, 1041f, paint)
    }
    fun glow(x: Float, y: Float, radius: Float, ink: Long) = wash(RadialGradient(
        x, y, radius, color(ink), color(ink and 0xffffff), Shader.TileMode.CLAMP))
    fun ribbon(fill: Shader, rim: Shader, line: Float = 1.4f, build: Path.() -> Unit) {
        val path = Path().apply(build)
        paint.shader = fill
        paint.style = Paint.Style.FILL
        c.drawPath(path, paint)
        paint.shader = rim
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        c.drawPath(path, paint)
    }
    when (art) {
        LockArt.Tide -> {
            wash(fade(155, 0, 415, 880, 0xff021521, 0xff064456, 0xff00b6b9, 0xff93fff0))
            glow(512f, 265f, 438f, 0xaa0aa19c)
            ribbon(fade(49, 384, 322, 828, 0xff00d6b2, 0xff5ff4d9, 0xff149ba8, 0xff022e4f),
                fade(0, 306, 434, 600, 0x60e2fcff, 0xffd9fff2, 0x0a00d9cb)) {
                moveTo(-10f, 362f)
                cubicTo(52f, 576f, 330f, 615f, 500f, 419f)
                lineTo(500f, 1050f); lineTo(-10f, 1050f)
            }
            ribbon(fade(130, 511, 302, 837, 0xff72f7d7, 0xff0cddc2, 0xff04758c, 0xff063662),
                fade(50, 588, 449, 520, 0x30b7ffeb, 0xf7ecfff8, 0xff42ffc3), 2f) {
                moveTo(-10f, 574f)
                cubicTo(57f, 678f, 366f, 677f, 500f, 233f)
                lineTo(500f, 1050f); lineTo(-10f, 1050f)
            }
            ribbon(fade(30, 520, 440, 912, 0xff002940, 0xff004e6b, 0xff07a8bc, 0xff04e6c8),
                fade(72, 477, 410, 819, 0x00ffffff, 0xff8dfde7, 0x44e7feec)) {
                moveTo(-10f, 471f)
                cubicTo(106f, 834f, 348f, 549f, 495f, 871f)
                lineTo(495f, 1050f); lineTo(-10f, 1050f)
            }
            glow(0f, 1050f, 490f, 0xcc001630)
        }
        LockArt.Silk -> {
            wash(fade(112, 0, 378, 1010, 0xfff1a381, 0xffffead5, 0xffffdbda, 0xff860c49))
            glow(80f, 28f, 477f, 0xd0fff4bd)
            ribbon(fade(0, 264, 428, 420, 0xffb52b62, 0xffec517b, 0xffff9981, 0xffffedc6),
                fade(50, 219, 316, 380, 0x20ff60c0, 0xf4ffefc4, 0x40fff2d4)) {
                moveTo(-12f, 168f)
                cubicTo(42f, 416f, 417f, 302f, 338f, 570f)
                cubicTo(234f, 842f, 41f, 771f, -12f, 934f)
            }
            ribbon(fade(114, 290, 410, 776, 0xfffb8087, 0xffffecd4, 0xffffcdaf, 0xffdf1d61),
                fade(5, 706, 458, 261, 0xf4ffffda, 0x19ff9a81, 0xffffefd6), 2.3f) {
                moveTo(505f, 93f)
                cubicTo(428f, 385f, 54f, 322f, 132f, 567f)
                cubicTo(155f, 681f, 392f, 787f, 505f, 687f)
            }
            ribbon(fade(180, 662, 395, 956, 0xffffdcae, 0xffff7881, 0xffc21b68, 0xff530e43),
                fade(5, 735, 462, 592, 0xffffffff, 0x77ffe2d1, 0xffffffff)) {
                moveTo(-15f, 726f)
                cubicTo(154f, 660f, 286f, 813f, 505f, 482f)
                lineTo(505f, 1050f); lineTo(-15f, 1050f)
            }
        }
        LockArt.Orbit -> {
            wash(fade(0, 0, 226, 774, 0xff35103d, 0xff2d1345, 0xff130f2e, 0xff0e0c1c))
            glow(421f, 252f, 407f, 0xeddf5226)
            glow(197f, 249f, 342f, 0xcabc2b65)
            for (i in 0..2) {
                val top = 77 + 105 * i
                val x = 272f - i * 106f
                ribbon(fade(269, top - 22, 184, top + 327,
                    if (i == 0) 0xffffa240 else 0xffde5050, 0xff842550, 0xff451750, 0xff181028),
                    fade(82, top + 18, 343, top + 113, 0x33ff9281, 0xffffea90, 0xffff6928), 2.6f) {
                    addCircle(x, top + 342f, 340f, Path.Direction.CW)
                }
            }
            glow(84f, 839f, 490f, 0xff0e0c1c)
        }
        else -> error("No generated layer for $art")
    }
    return picture
}

@Composable
internal fun ArtSwatch(design: LockStyle, modifier: Modifier) {
    if (design.art == LockArt.Gallery || design.art == LockArt.Photo) {
        Image(painterResource(lockThumbnail(design.sky)), null, modifier, contentScale = ContentScale.Crop)
    } else {
        val thumb = remember(design.art) { drawLockArt(design.art, 112).asImageBitmap() }
        Image(thumb, null, modifier, contentScale = ContentScale.Crop)
    }
}

internal data class LockImage(
    val bitmap: Bitmap?,
    val ready: Boolean,
    val unavailable: Boolean = false
)

@Composable
internal fun lockArtwork(home: Home, design: LockStyle): LockImage {
    if (design.art == LockArt.Gallery) {
        val bitmap = lockPhoto(home, design.sky)
        return LockImage(bitmap, bitmap != null)
    }
    val context = home.host.applicationContext
    return key(design.art, design.photo) {
        val sample = remember {
            if (design.art != LockArt.Photo) drawLockArt(design.art, 160) else null
        }
        produceState(LockImage(sample, ready = false)) {
            val picture = withContext(Dispatchers.IO) {
                if (design.art == LockArt.Photo) loadLockPhoto(context, design.photo)
                else drawLockArt(design.art, 960)
            }
            value = LockImage(picture, ready = picture != null, unavailable = picture == null)
        }.value
    }
}
