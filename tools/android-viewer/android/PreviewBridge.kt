package dev.liquiddroid.preview

import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.lifecycle.Lifecycle
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** Compiled only into the opt-in debug preview. No screen capture or system input. */
internal object PreviewBridge {
    private var session: Session? = null
    private const val EXTRA = "dev.liquiddroid.preview.BRIDGE"
    private val keyPattern = Regex("[a-f0-9]{64}")

    fun attach(activity: PreviewActivity, intent: Intent) {
        if ((activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        if (Build.HARDWARE !in setOf("ranchu", "goldfish")) return
        if (intent.action != Intent.ACTION_VIEW || componentFromLink(intent.dataString) == null) return
        val key = intent.getStringExtra(EXTRA)?.takeIf(keyPattern::matches) ?: return
        intent.removeExtra(EXTRA)
        session?.close()
        session = Session(activity, key).also { it.start() }
    }

    fun detach(activity: PreviewActivity) {
        if (session?.activity === activity) {
            session?.close()
            session = null
        }
    }
}

private const val FRAME = 1
private const val DOWN = 2
private const val MOVE = 3
private const val UP = 4
private const val CANCEL = 5
private const val OPEN = 6
private const val END = 7
private const val PAUSED = -1
private const val MAX_WIDTH = 540
private const val MAX_HEIGHT = 1120

private class Session(val activity: PreviewActivity, private val key: String) {
    private val main = Handler(Looper.getMainLooper())
    private val socketName = "liquiddroid-preview-" + key.take(16)
    @Volatile private var stopped = false
    @Volatile private var listener: LocalServerSocket? = null
    @Volatile private var client: LocalSocket? = null
    private val bytes = ByteArrayOutputStream(128 * 1024)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var image: Bitmap? = null
    private var surfaceImage: Bitmap? = null
    private var downAt = 0L
    private var gestureRoot: View? = null
    private var lastX = 0f
    private var lastY = 0f
    private val timeout = Runnable { cancelGesture() }

    fun start() {
        thread(name = "Local preview", isDaemon = true) {
            try {
                val server = LocalServerSocket(socketName)
                listener = server
                while (!stopped) {
                    val peer = server.accept()
                    client = peer
                    try {
                        // Only the local ADB daemon may present the independent session secret.
                        if (!stopped && peer.peerCredentials.uid in setOf(0, 2000)) serve(peer)
                    } catch (_: Exception) {
                        // Closing or timing out a client must not crash the preview app.
                    } finally {
                        runCatching { peer.close() }
                        client = null
                        main.post { cancelGesture() }
                    }
                }
            } catch (_: Exception) {
                // An unavailable debug socket must never prevent the gallery from opening.
            } finally {
                runCatching { listener?.close() }
            }
        }
    }

    fun close() {
        stopped = true
        main.post { cancelGesture() }
        runCatching { client?.close() }
        runCatching { listener?.close() }
    }

    private fun serve(socket: LocalSocket) {
        socket.soTimeout = 3000
        val input = DataInputStream(socket.inputStream.buffered())
        val output = DataOutputStream(socket.outputStream.buffered())
        val secret = ByteArray(64)
        input.readFully(secret)
        if (!MessageDigest.isEqual(key.toByteArray(Charsets.US_ASCII), secret)) return
        output.writeInt(0)
        output.flush()
        // A background tab stops requesting frames and can remain idle until
        // the user returns. Closing the socket still unblocks the worker.
        socket.soTimeout = 0
        while (!stopped) {
            val result = when (val command = input.readUnsignedByte()) {
                FRAME -> capture()
                DOWN, MOVE, UP, CANCEL -> {
                    val x = input.readFloat()
                    val y = input.readFloat()
                    if (x !in 0f..1f || y !in 0f..1f) return
                    onMain { touch(command, x, y) }
                }
                OPEN -> {
                    val id = input.readUTF()
                    val uri = "liquiddroid-preview://component/" + id
                    if (componentFromLink(uri) != id) return
                    onMain {
                        if (focusedRoot() == null) return@onMain PAUSED
                        cancelGesture()
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), activity, PreviewActivity::class.java)
                        activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        0
                    }
                }
                END -> {
                    stopped = true
                    return
                }
                else -> return
            }
            output.writeInt(result)
            if (result > 0) bytes.writeTo(output)
            output.flush()
        }
    }

    private fun <T> onMain(block: () -> T): T {
        val task = FutureTask<T> { block() }
        main.post(task)
        try {
            return task.get(1500, TimeUnit.MILLISECONDS)
        } finally {
            task.cancel(false)
        }
    }

    // WindowInspector only returns roots owned by this process. Dialogs and
    // popup menus may hold focus instead of the activity's primary window.
    private fun roots(): List<View> = WindowInspector.getGlobalWindowViews().filter {
        it.context.packageName == activity.packageName && it.isAttachedToWindow &&
            it.isShown && it.display?.displayId == activity.display?.displayId
    }

    private fun focusedRoot(): View? {
        if (stopped || activity.isFinishing || activity.isDestroyed || activity.isInMultiWindowMode ||
            activity.isInPictureInPictureMode || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            activity.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false ||
            activity.getSystemService(PowerManager::class.java)?.isInteractive != true) return null
        return roots().lastOrNull { it.hasWindowFocus() }
    }

    private fun dispatch(root: View, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            root.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun cancelGesture() {
        val root = gestureRoot ?: return
        gestureRoot = null
        main.removeCallbacks(timeout)
        if (root.isAttachedToWindow) dispatch(root, MotionEvent.ACTION_CANCEL, lastX, lastY)
    }

    private fun touch(command: Int, x: Float, y: Float): Int {
        val target = focusedRoot()
        if (command == CANCEL || target == null || gestureRoot !== target) cancelGesture()
        if (target == null) return PAUSED
        if (command == CANCEL) return 0
        val decor = activity.window.decorView
        val origin = IntArray(2).also(decor::getLocationOnScreen)
        val offset = IntArray(2).also(target::getLocationOnScreen)
        if (command == DOWN) {
            cancelGesture()
            gestureRoot = target
            downAt = SystemClock.uptimeMillis()
        }
        if (gestureRoot == null) return 0
        lastX = origin[0] + x * (decor.width - 1) - offset[0]
        lastY = origin[1] + y * (decor.height - 1) - offset[1]
        val action = when (command) {
            DOWN -> MotionEvent.ACTION_DOWN
            MOVE -> MotionEvent.ACTION_MOVE
            else -> MotionEvent.ACTION_UP
        }
        main.removeCallbacks(timeout)
        if (command == UP) gestureRoot = null else main.postDelayed(timeout, 2800)
        dispatch(target, action, lastX, lastY)
        return 0
    }

    private data class Scene(
        val focus: View,
        val width: Int,
        val height: Int,
        val surfaces: List<Pair<SurfaceView, Rect>>,
    )

    private fun scene(): Scene? {
        val focus = focusedRoot() ?: return null
        val root = activity.window.decorView
        if (root.width < 2 || root.height < 2) return null
        val surfaces = mutableListOf<Pair<SurfaceView, Rect>>()
        fun visit(view: View) {
            if (!view.isShown || view.alpha == 0f) return
            when (view) {
                is SurfaceView -> {
                    val at = IntArray(2).also(view::getLocationInWindow)
                    if (view.width > 0 && view.height > 0) {
                        surfaces.add(view to Rect(at[0], at[1], at[0] + view.width, at[1] + view.height))
                    }
                }
                is ViewGroup -> for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        visit(root)
        return Scene(focus, root.width, root.height, surfaces)
    }

    private fun copy(target: Bitmap, surface: SurfaceView? = null): Boolean {
        val done = CountDownLatch(1)
        var success = false
        val result = PixelCopy.OnPixelCopyFinishedListener {
            success = it == PixelCopy.SUCCESS
            done.countDown()
        }
        try {
            if (surface == null) PixelCopy.request(activity.window, target, result, main)
            else PixelCopy.request(surface, target, result, main)
        } catch (_: IllegalArgumentException) {
            return false // Android is still attaching the surface.
        }
        if (!done.await(1200, TimeUnit.MILLISECONDS)) {
            // The pending copy may still own this bitmap.
            image = null
            surfaceImage = null
            return false
        }
        return success
    }

    private fun capture(): Int {
        val scene = onMain { scene() } ?: return PAUSED
        val scale = minOf(1f, MAX_WIDTH.toFloat() / scene.width, MAX_HEIGHT.toFloat() / scene.height)
        val width = (scene.width * scale).roundToInt().coerceAtLeast(1)
        val height = (scene.height * scale).roundToInt().coerceAtLeast(1)
        val target = image?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { image = it }
        if (!copy(target)) return PAUSED
        val canvas = Canvas(target)
        canvas.scale(width.toFloat() / scene.width, height.toFloat() / scene.height)
        // A Rune SurfaceView is composed separately from the activity window.
        for ((surface, bounds) in scene.surfaces) {
            val w = (bounds.width() * scale).roundToInt().coerceIn(1, MAX_WIDTH)
            val h = (bounds.height() * scale).roundToInt().coerceIn(1, MAX_HEIGHT)
            val frame = surfaceImage?.takeIf { it.width == w && it.height == h }
                ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { surfaceImage = it }
            if (!copy(frame, surface)) return PAUSED
            canvas.drawBitmap(frame, null, bounds, paint)
        }
        if (!onMain {
                if (focusedRoot() !== scene.focus) return@onMain false
                val root = activity.window.decorView
                val origin = IntArray(2).also(root::getLocationOnScreen)
                for (overlay in roots()) {
                    if (overlay === root) continue
                    val at = IntArray(2).also(overlay::getLocationOnScreen)
                    canvas.save()
                    try {
                        canvas.translate((at[0] - origin[0]).toFloat(), (at[1] - origin[1]).toFloat())
                        overlay.draw(canvas)
                    } finally {
                        canvas.restore()
                    }
                }
                true
            }) return PAUSED
        bytes.reset()
        if (!target.compress(Bitmap.CompressFormat.JPEG, 82, bytes)) return PAUSED
        return if (onMain { focusedRoot() === scene.focus }) bytes.size() else PAUSED
    }
}
