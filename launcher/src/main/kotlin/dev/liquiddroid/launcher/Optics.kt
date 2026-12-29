package dev.liquiddroid.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.geometry.isSpecified

/** The direction is shared. No timer or redraw when the phone is resting. */
@Stable
internal class Illumination(val interactive: Boolean = true) {
    var tilt by mutableStateOf(Offset.Zero)
    var touch by mutableStateOf(Offset.Unspecified)
    val energy = RuneMotion()
}

internal val LocalLight = staticCompositionLocalOf { Illumination() }
internal val LocalOptics = staticCompositionLocalOf<Optics?> { null }

@Composable
internal fun rememberLight(context: Context, quiet: Boolean, visible: Boolean): Illumination {
    val light = remember(quiet) { Illumination(interactive = !quiet) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(light, lifecycle, visible) {
        if (quiet || !visible) return@DisposableEffect onDispose {}
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var active: Gravity? = null
        fun stop() {
            active?.close()
            active = null
            light.energy.snap(0f)
            light.touch = Offset.Unspecified
            light.tilt = Offset.Zero
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (manager != null && sensor != null && active == null) {
                    active = Gravity(manager, sensor, light)
                }
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    return light
}

// Only visible, motion-enabled glass needs gravity. Filter on the sensor thread, then
// deliver changed directions to Compose. Pointer light is immediate and independent.
private class Gravity(
    private val manager: SensorManager,
    private val sensor: Sensor,
    private val light: Illumination
) : SensorEventListener {
    private val thread = HandlerThread("Home gravity").apply { start() }
    private val worker = Handler(thread.looper)
    private val ui = Handler(Looper.getMainLooper())
    private val filter = TiltFilter()
    @Volatile private var closed = false

    init {
        worker.post { listen() }
    }

    private fun listen() {
        if (!closed) manager.registerListener(this, sensor, filter.periodUs, worker)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (closed) return
        val rate = filter.periodUs
        if (filter.accept(event.values[0], event.values[1], event.timestamp)) {
            val direction = Offset(filter.x, filter.y)
            ui.post { if (!closed) light.tilt = direction }
        }
        if (filter.periodUs != rate) {
            manager.unregisterListener(this)
            listen()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    fun close() {
        closed = true
        worker.post {
            manager.unregisterListener(this)
            thread.quitSafely()
        }
    }
}

@Composable
internal fun Modifier.illuminate(light: Illumination, visible: Boolean): Modifier {
    val scope = rememberCoroutineScope()
    // Keep the ancestor in the pointer hit path when the first movement
    // brings up Control Center. Removing it cancels the drag underneath.
    val active by rememberUpdatedState(visible && light.interactive)
    return pointerInput(light) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!active) return@awaitEachGesture
            light.touch = down.position
            // LiquidDroid Free lens lift and release responses from dynamics.rs.
            light.energy.aim(scope, 1f, .155f)
            try {
                while (true) {
                    val p = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!active) break
                    light.touch = p.position
                    if (!p.pressed) break
                }
            } finally {
                // The visibility effect already cleared a hidden lens.
                if (active) light.energy.aim(scope, 0f, .225f)
            }
        }
    }
}

internal interface Optics {
    fun render(
        canvas: android.graphics.Canvas, position: Offset, width: Float, height: Float,
        radius: Float, power: Float, light: Illumination, density: Float, depth: Float, theme: GlassTheme
    )
}

@Composable
internal fun rememberOptics(wall: Bitmap?, window: IntSize): Optics? {
    if (!PortableLenses || Build.VERSION.SDK_INT < 33 || wall == null || window.width <= 0 || window.height <= 0) return null
    // Parsing and compiling AGSL can be expensive on a cold start. The
    // fallback remains usable while a new shared lens is being prepared.
    return key(wall, window) {
        produceState<Optics?>(null) {
            value = withContext(Dispatchers.Default) {
                try {
                    Lenses(wall, window)
                } catch (error: IllegalArgumentException) {
                    Log.w("LiquidHome", "Lens unavailable, using translucent surfaces", error)
                    null
                }
            }
        }.value
    }
}

// After preparation the UI thread owns the shader. Android snapshots each
// set of uniforms when recording the draw, including during horizontal paging.
@RequiresApi(33)
internal class Lenses(wall: Bitmap, window: IntSize) : Optics {
    private val shader = RuntimeShader(LENS_SOURCE).apply {
        setInputShader("wall", BitmapShader(wall, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        })
        setFloatUniform("pixel", wall.width.toFloat() / window.width, wall.height.toFloat() / window.height)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun render(
        canvas: android.graphics.Canvas, position: Offset, width: Float, height: Float,
        radius: Float, power: Float, light: Illumination, density: Float, depth: Float, theme: GlassTheme
    ) {
        val energy = light.energy.value
        val relative = if (energy > .005f && light.touch.isSpecified) light.touch - position else Offset.Zero
        val tint = Color(theme.accent)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, theme.transmission)
        shader.setFloatUniform("origin", position.x, position.y)
        shader.setFloatUniform("extent", width / 2f, height / 2f)
        shader.setFloatUniform("lens", radius, power, density, depth)
        shader.setFloatUniform("pointer", relative.x, relative.y, energy)
        shader.setFloatUniform("tilt", light.tilt.x, light.tilt.y)
        paint.shader = shader
        canvas.drawRect(0f, 0f, width, height, paint)
    }
}

// A rounded box distance and its normal drive transmission, a narrow specular return and a
// softer inner caustic. As in LiquidDroid's lens.wgsl, brighten the transmitted color rather
// than painting a white perimeter. No time uniform or artificial repeating shimmer.
private const val LENS_SOURCE = """
uniform shader wall;
uniform float2 pixel, origin, extent, tilt;
uniform float4 lens, tint;
uniform float3 pointer;
half4 main(float2 uv) {
    float r = lens.x;
    float power = lens.y;
    float dp = lens.z;
    float depth = lens.w;
    float2 p = uv - extent;
    float2 q = abs(p) - extent + r;
    float2 e = max(q, float2(0.0));
    // Blend circular shoulders into the flatter face over a wider arc.
    // Keep capsules circular at the ends.
    float curve = 0.31 * (1.0 - smoothstep(0.68, 0.98, r / min(extent.x, extent.y)));
    float euclid = max(length(e), 0.001);
    float quartic = max(sqrt(length(e * e)), 0.001);
    float d = r - (mix(euclid, quartic, curve) + min(max(q.x,q.y),0.0));
    float2 a = e / quartic;
    float2 slope = mix(e / euclid, a * a * a, curve);
    float2 n = sign(p) * slope / max(length(slope), 0.001);
    // Circular sag profile, with maximum curvature around the outer edge.
    float u = 1.0 - clamp(d / max(0.5, min((9.0 + power * 9.0) * dp, r * 0.92)), 0.0, 1.0);
    float lip = u * u / (1.0 + sqrt(max(0.0, 1.0 - u * u)));
    float2 rel = (pointer.xy - uv) / dp;
    // Match the finite contact disk in LiquidDroid's lens.wgsl. An icon
    // shouldn't illuminate an entire row when a neighboring app is pressed.
    float touch = 0.0;
    float front = 0.0;
    if (pointer.z > 0.001) {
        float reach = max(0.5, min(1.5 * min(extent.x, extent.y) / dp, 80.0));
        float d2 = dot(rel, rel) / (reach * reach);
        touch = pointer.z * exp2(-0.564 * d2) * (1.0 - smoothstep(3.5, 5.0, d2));
        front = touch * clamp(0.5 - dot(n, rel) / reach, 0.0, 1.0);
    }
    float2 ray = float2(-0.49, -0.87) + tilt * 0.75 + rel * (touch * 0.022);
    float2 light = ray / max(length(ray), 0.001);
    float reflected = dot(n,light);
    float spec = pow(abs(reflected), 4.0);
    float focus = max(0.0, 1.0 - abs(d / dp - 0.67) * 1.34);
    float rim = exp(-max(d,0.0) / (dp * 1.48));
    float peak = min(min(extent.x, extent.y), (5.0 + 12.0 * power) * dp);
    float2 bend = n * (lip * peak * (1.0 + front * 0.17));
    float2 sampleAt = (origin + uv - bend - p * (0.026 + power * 0.058)) * pixel;
    float2 b = pixel * dp * (1.25 + 1.65 * depth);
    // One sample across the flat face. Reserve the four neighboring samples and spectral
    // pair for the curved lip. Most of the dock and player stay on the cheap path.
    float3 c = wall.eval(sampleAt).rgb;
    if (u > 0.0) {
        c = c * 0.36 + 0.16 * (wall.eval(sampleAt + b).rgb + wall.eval(sampleAt - b).rgb +
            wall.eval(sampleAt + float2(b.x,-b.y)).rgb + wall.eval(sampleAt + float2(-b.x,b.y)).rgb);
        float2 split = n * lip * dp * 0.72 * pixel;
        c.r = mix(c.r, wall.eval(sampleAt + split).r, lip);
        c.b = mix(c.b, wall.eval(sampleAt - split).b, lip);
    }
    float y = dot(c,float3(0.213,0.715,0.072));
    float v = clamp(uv.y / (2.0 * extent.y), 0.0, 1.0);
    // Keep the broad face clear. Concentrate the soft reflection at the shoulder.
    float sheen = (1.0 - v) * (1.0 - v);
    float mist = (0.006 + 0.020 * power + 0.108 * sheen * sheen) * (1.0 - 0.46 * depth);
    c = mix(float3(y), c, 1.035);
    c = mix(c, tint.rgb * (0.38 + 0.68 * y), tint.a);
    c = mix(c, float3(1.0), mist) * (1.0 - depth * 0.19 - (0.29 + depth * 0.70) * max(0.0, y - 0.44));
    float shade = (0.06 + 0.046 * power) * lip * (1.0 - spec);
    float glow = (0.15 * lip + 0.32 * rim + 0.60 * focus) *
        (0.11 + spec * 0.74 + 0.19 * abs(n.y)) * (0.48 + power * 0.86);
    float inner = (0.05 + 0.11 * power) * lip * max(-reflected, 0.0);
    // A concentrated return on the opposite wall gives thickness to the
    // lip. The bright and shadowed bands travel together as the light moves.
    float band = max(0.0, 1.0 - abs(d / dp - (1.6 + 1.8 * power)) * 0.52);
    float caustic = band * band * max(-reflected, 0.0) * (0.09 + 0.18 * power);
    float shine = glow + inner + caustic;
    float3 reflection = mix(float3(1.0), tint.rgb, tint.a * 0.76);
    c = mix(c * (1.0 - shade), reflection, clamp(shine, 0.0, 0.96));
    if (touch > 0.0) {
        // Preserve the local hue as the same touch both refracts and catches the rim.
        float lit = clamp(touch * 0.14 + front * (0.29 * u*u*u*u + 0.23 * glow), 0.0, 1.0);
        float3 sat = c - float3(dot(c,float3(0.2126,0.7152,0.0722)));
        float3 dodge = clamp((c + 0.5 * sat) / 0.30, float3(0.0), float3(1.2));
        c = clamp(mix(c, dodge, lit) + 0.035 * touch * (sat + float3(0.5)), float3(0.0), float3(1.0));
    }
    float alpha = smoothstep(-0.5,0.5,d);
    return half4(c * alpha, alpha);
}
"""

@Composable
internal fun Modifier.crystal(
    corner: Float, depth: Float = 0f, preview: Boolean = false, icon: Boolean = false
): Modifier {
    val style = LocalStyle.current
    if (!icon && !(LocalSurface.current?.let(style::glassFor) ?: style.styling.full)) return drawWithCache {
        val radius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * corner)
        onDrawBehind { drawRoundRect(Color(0xFF2C3D52), cornerRadius = radius) }
    }
    val lens = LocalOptics.current
    val light = LocalLight.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin.value = it.positionInRoot() }.drawWithCache {
        val radius = size.minDimension * corner
        val round = androidx.compose.ui.geometry.CornerRadius(radius)
        val hue = Color(style.theme.accent)
        val rim = Brush.linearGradient(0f to Color.White.copy(.92f), .34f to hue.copy(.20f),
            .65f to Color.White.copy(.07f), 1f to Color.White.copy(.8f))
        val frost = Brush.verticalGradient(0f to hue.copy(.28f + style.strength * .14f),
            .32f to hue.copy(.11f), .75f to Slate.copy(.19f + depth * .18f),
            1f to hue.copy(.21f))
        val stroke = Stroke(1.dp.toPx())
        onDrawWithContent {
            val native = drawContext.canvas.nativeCanvas
            if (style.solid) {
                drawRoundRect(Slate, cornerRadius = round)
            } else if (!preview && lens != null && native.isHardwareAccelerated) {
                lens.render(native, origin.value, size.width, size.height, radius, style.strength, light, density, depth, style.theme)
            } else {
                drawRoundRect(frost, cornerRadius = round)
                drawRoundRect(rim, cornerRadius = round, style = stroke)
            }
            drawContent()
        }
    }
}
