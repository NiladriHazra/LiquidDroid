package dev.liquiddroid.launcher

import android.content.Intent
import android.content.res.Configuration
import android.os.BatteryManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.*

// Render with the real bundled files, not a separate Paint approximation.
// Force a 320 dp viewport at 200% text scale without changing Android settings.
internal class ClockWidths {
    private val results = ConcurrentHashMap<String, TextLayoutResult>()
    private val samples = listOf("00:00", "20:08", "11:11", "9:41 AM", "٠٠:٠٠")
    private val dates = listOf("Wednesday, September 30", "miércoles, 30 de septiembre")

    fun install(host: HomeActivity) = host.setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
            Column(Modifier.requiredSize(320.dp, 900.dp)) {
                dates.forEach { date ->
                    FittedLabel(date, Color.White, Modifier.widthIn(max = 272.dp), 19, FontWeight.SemiBold) {
                        results[date] = it
                    }
                }
                samples.forEach { time ->
                    TimeNumerals(time, ClockFont.Serif, ClockWeight.Bold, Color.White, 109.5.dp,
                        Modifier.widthIn(max = 288.dp).heightIn(max = 130.dp)) { results[time] = it }
                }
            }
        }
    }

    fun ready() = results.size == samples.size + dates.size

    fun check() {
        for (sample in samples + dates) {
            val text = requireNotNull(results[sample])
            assertEquals(sample, text.layoutInput.text.text)
            assertEquals(sample, 1, text.lineCount)
            assertFalse("Truncated $sample", text.hasVisualOverflow || text.isLineEllipsized(0))
            assertTrue("Unmeasured $sample", text.size.width > 0 && text.size.height > 0)
        }
        report("Fraunces 700 optical 104, four widths, local digits and long dates fit at 320 dp and 200%")
    }
}

// Android supplies the orientation, foreground, keyguard, battery readout
// and renderer. Only the wake sequence, cable and default-role signals are
// fixtures. Do not take the HOME role, change charging or dismiss keyguard.
internal class ChargeCheck {
    var wake by mutableIntStateOf(0)
    var charging by mutableStateOf(true)
    var defaultHome by mutableStateOf(true)
    var shortWindow by mutableStateOf(false)
    private lateinit var home: Home
    private var pass by mutableIntStateOf(0)
    @Volatile private var rendered = -1

    fun install(host: HomeActivity) = host.setContent {
        val scope = rememberCoroutineScope()
        val pager = rememberPagerState { 2 }
        val scene = remember { Home(host, pager, scope, mutableStateOf(false)) }
        val design = host.store.lockStyle
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val active = showsChargingClock(design.bedside, landscape, charging, host.interactive && defaultHome)
        ObserveGlance(scene, wake, defaultHome, active)
        val frame = pass
        SideEffect {
            home = scene
            rendered = frame
        }
        val density = LocalDensity.current
        val bounds = if (shortWindow) Modifier.requiredSize(520.dp, 296.dp) else Modifier.fillMaxSize()
        Box(bounds) {
            CompositionLocalProvider(LocalDensity provides
                if (shortWindow) Density(density.density, 2f) else density) {
                if (scene.glance) FullGlance(scene, design, preview = false, bedside = active) {
                    scene.glance = false
                } else Text("Test Home")
            }
        }
    }

    fun redraw() { pass++ }
    fun settled() = rendered == pass

    fun pressHome(host: HomeActivity) {
        assertTrue(charging && home.glance)
        val launch = host.intent
        assertEquals(Intent.ACTION_MAIN, launch.action)
        assertTrue(launch.hasCategory(Intent.CATEGORY_HOME))
        val presses = host.homePress
        InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(host, Intent(launch))
        assertEquals(presses + 1, host.homePress)
        assertTrue(launch.filterEquals(host.intent))
    }

    fun verifyHome(host: HomeActivity) {
        assertTrue("Home did not stay visible", charging && !home.glance)
        assertTrue(host.interactive && host.unlocked() && host.hasWindowFocus())
    }

    fun summary(host: HomeActivity) {
        val decor = host.window.decorView
        val powered = host.getSystemService(BatteryManager::class.java)?.isCharging
        report("Landscape ${decor.width}x${decor.height}, Android charging=$powered. " +
            "Simulated wake, role and cable. Dismiss, Home while powered, unplug and role loss passed")
    }
}
