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
import android.util.Log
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
internal class Illumination {
    var tilt by mutableStateOf(Offset.Zero)
    var touch by mutableStateOf(Offset.Unspecified)
    val energy = RuneMotion()
}

internal val LocalLight = staticCompositionLocalOf { Illumination() }
internal val LocalOptics = staticCompositionLocalOf<Optics?> { null }

@Composable
internal fun rememberLight(context: Context, quiet: Boolean): Illumination {
    val light = remember(quiet) { Illumination() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(light, lifecycle) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = if (!quiet) manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) else null
        val listener = object : SensorEventListener {
            private var reference: Offset? = null
            private var filtered = Offset.Zero
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val reading = Offset(event.values[0], event.values[1])
                if (reference == null) reference = reading
                val delta = (reading - (reference ?: reading)) / 4f
                filtered = filtered * .72f + delta * .28f
                val next = Offset(filtered.x.coerceIn(-1f, 1f), filtered.y.coerceIn(-1f, 1f))
                if ((light.tilt - next).getDistance() > .027f) light.tilt = next
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (sensor != null) manager.registerListener(listener, sensor, 33_333)
                Lifecycle.Event.ON_PAUSE -> {
                    manager?.unregisterListener(listener)
                    light.energy.snap(0f)
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            light.energy.snap(0f)
            lifecycle.removeObserver(observer)
            manager?.unregisterListener(listener)
        }
    }
    return light
}

@Composable
internal fun Modifier.illuminate(light: Illumination): Modifier {
    val scope = rememberCoroutineScope()
    if (LocalStyle.current.quiet || LocalStyle.current.solid || !LocalStyle.current.styling.hasGlass) return this
    return pointerInput(light) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            light.touch = down.position
            // LiquidDroid Free lens lift and release responses from dynamics.rs.
            light.energy.aim(scope, 1f, .155f)
            try {
                while (true) {
                    val p = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    light.touch = p.position
                    if (!p.pressed) break
                }
            } finally {
                light.energy.aim(scope, 0f, .225f)
            }
        }
    }
}

internal interface Optics {
    fun render(
        canvas: android.graphics.Canvas, position: Offset, width: Float, height: Float,
        radius: Float, power: Float, light: Illumination, density: Float, depth: Float
    )
}

@Composable
internal fun rememberOptics(wall: Bitmap?, window: IntSize): Optics? =
    remember(wall, window) {
        if (Build.VERSION.SDK_INT >= 33 && wall != null && window.width > 0 && window.height > 0) {
            try {
                Lenses(wall, window)
            } catch (error: IllegalArgumentException) {
                Log.w("LiquidHome", "Lens shader unavailable, using translucent surfaces", error)
                null
            }
        } else null
    }

// One compiled shader on the UI thread. Android snapshots each set of uniforms when recording
// its draw. Coordinates refer to the actual wallpaper at this cell, even during horizontal paging.
@RequiresApi(33)
private class Lenses(wall: Bitmap, window: IntSize) : Optics {
    private val shader = RuntimeShader(LENS_SOURCE).apply {
        setInputShader("wall", BitmapShader(wall, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        })
        setFloatUniform("pixel", wall.width.toFloat() / window.width, wall.height.toFloat() / window.height)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun render(
        canvas: android.graphics.Canvas, position: Offset, width: Float, height: Float,
        radius: Float, power: Float, light: Illumination, density: Float, depth: Float
    ) {
        val energy = light.energy.value
        val relative = if (energy > .005f && light.touch.isSpecified) light.touch - position else Offset.Zero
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
uniform float4 lens;
uniform float3 pointer;
half4 main(float2 uv) {
    float r = lens.x;
    float power = lens.y;
    float dp = lens.z;
    float depth = lens.w;
    float2 p = uv - extent;
    float2 q = abs(p) - extent + r;
    float2 e = max(q, float2(0.0));
    float d = r - (length(e) + min(max(q.x,q.y),0.0));
    float2 n = sign(p) * e / max(length(e),0.001);
    // Circular sag profile, with maximum curvature around the outer edge.
    float u = 1.0 - clamp(d / min(14.0 * dp, r * 0.84), 0.0, 1.0);
    float lip = u * u / (1.0 + sqrt(max(0.0, 1.0 - u * u)));
    float2 rel = (pointer.xy - uv) / dp;
    float touch = pointer.z * (1.0 - smoothstep(0.0,135.0,length(rel)));
    float2 ray = float2(-0.49, -0.87) + tilt * 0.75 + rel * (touch * 0.022);
    float2 light = ray / max(length(ray), 0.001);
    float reflected = dot(n,light);
    float spec = pow(abs(reflected), 4.0);
    float focus = max(0.0, 1.0 - abs(d / dp - 0.67) * 1.34);
    float rim = exp(-max(d,0.0) / (dp * 1.48));
    float2 bend = n * (lip * (4.5 + 7.6 * power) * dp + touch * dp);
    float2 sampleAt = (origin + uv - bend - p * 0.045) * pixel;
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
    float mist = (0.033 + 0.084 * power + 0.16 * (1.0 - v) * (1.0 - v)) * (1.0 - 0.40 * depth);
    c = mix(c, float3(1.0), mist) * (1.0 - depth * 0.19 - (0.29 + depth * 0.70) * max(0.0, y - 0.44));
    float shade = (0.06 + 0.046 * power) * lip * (1.0 - spec);
    float glow = (0.15 * lip + 0.32 * rim + 0.60 * focus) *
        (0.11 + spec * 0.74 + 0.19 * abs(n.y)) * (0.48 + power * 0.86);
    float inner = (0.05 + 0.11 * power) * lip * max(-reflected, 0.0);
    float shine = glow + inner + 0.13 * touch + rim * touch * 0.37;
    c = mix(c * (1.0 - shade), float3(1.0), clamp(shine, 0.0, 0.96));
    float alpha = smoothstep(-0.5,0.5,d);
    return half4(c * alpha, alpha);
}
"""

@Composable
internal fun Modifier.crystal(
    corner: Float, depth: Float = 0f, preview: Boolean = false, icon: Boolean = false
): Modifier {
    val style = LocalStyle.current
    if (!icon && !style.styling.full) return drawWithCache {
        val radius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * corner)
        onDrawBehind { drawRoundRect(Color(0xFF2C3D52), cornerRadius = radius) }
    }
    val lens = LocalOptics.current
    val light = LocalLight.current
    val origin = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin.value = it.positionInRoot() }.drawWithCache {
        val radius = size.minDimension * corner
        val round = androidx.compose.ui.geometry.CornerRadius(radius)
        val rim = Brush.linearGradient(listOf(Color.White.copy(.72f), Color.Transparent, Color.White.copy(.41f)))
        val frost = Brush.verticalGradient(listOf(Color.White.copy(.32f), Color.White.copy(.13f)))
        val stroke = Stroke(1.dp.toPx())
        onDrawWithContent {
            val native = drawContext.canvas.nativeCanvas
            if (style.solid) {
                drawRoundRect(Slate, cornerRadius = round)
            } else if (!preview && lens != null && native.isHardwareAccelerated) {
                lens.render(native, origin.value, size.width, size.height, radius, style.strength, light, density, depth)
            } else {
                drawRoundRect(frost, cornerRadius = round)
                drawRoundRect(rim, cornerRadius = round, style = stroke)
            }
            drawContent()
        }
    }
}
