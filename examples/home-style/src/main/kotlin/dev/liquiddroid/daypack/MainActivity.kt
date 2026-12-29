package dev.liquiddroid.daypack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidDroidApp
import dev.liquiddroid.compose.LiquidGlassHost
import dev.liquiddroid.liquid.GlassAppearance
import dev.liquiddroid.compose.material3.Switch as GlassSwitch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Daypack(followHomeStyle(defaultGlass = false)) }
    }
}

private val Pine = Color(0xFF185745)
private val Paper = Color(0xFFF7F7F0)
private val Daylight = GlassSettings(appearance = GlassAppearance.Light)

@Composable
internal fun Daypack(glass: Boolean) {
    // The app owns the draft, selection and destination even when a different host takes over.
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("Lake walk")) }
    var rain by rememberSaveable { mutableStateOf(false) }
    var late by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var water by rememberSaveable { mutableStateOf(false) }
    var jacket by rememberSaveable { mutableStateOf(false) }
    var lamp by rememberSaveable { mutableStateOf(false) }
    val editorScroll = rememberScrollState()
    val listScroll = rememberScrollState()
    BackHandler(reviewing) { reviewing = false }

    MaterialTheme(colorScheme = lightColorScheme(primary = Pine, onPrimary = Color.White, surface = Paper)) {
        Column(
            Modifier.fillMaxSize().background(Paper).safeDrawingPadding().imePadding()
                .verticalScroll(if (reviewing) listScroll else editorScroll)
                .padding(22.dp).testTag(if (glass) "glass" else "material"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("DAYPACK", color = Pine, fontWeight = FontWeight.Bold, letterSpacing = 3.sp,
                    style = MaterialTheme.typography.labelLarge)
                val action = if (reviewing) "Edit trip" else "View list"
                val navigate = { reviewing = !reviewing }
                val frame = Modifier.fillMaxWidth().height(186.dp).clip(RoundedCornerShape(28.dp))
                if (glass) {
                    LiquidGlassHost(frame, settings = Daylight, backdrop = { Landscape(late) }) {
                        LiquidButton(action, navigate, Modifier.align(Alignment.BottomEnd).padding(14.dp))
                    }
                } else {
                    Box(frame) {
                        Landscape(late)
                        Button(navigate, Modifier.align(Alignment.BottomEnd).padding(14.dp)) { Text(action) }
                    }
                }
                Text(
                    if (reviewing) name.text.trim().ifEmpty { "Day trip" } else "Plan a day out",
                    Modifier.semantics { heading() }, color = Color(0xFF132E28),
                    style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold,
                )
                // A departing editor clears its selection on focus loss. Keep one native editor
                // mounted across style changes and switch only the surrounding controls.
                if (!reviewing) {
                    TextField(
                        name, { name = it }, Modifier.fillMaxWidth().testTag("trip"),
                        label = { Text("Trip name") }, singleLine = true,
                        shape = if (glass) RoundedCornerShape(20.dp) else TextFieldDefaults.shape,
                    )
                }
                val choices: @Composable () -> Unit = {
                    if (reviewing) {
                        val items = listOfNotNull(water, jacket.takeIf { rain }, lamp.takeIf { late })
                        Text("${items.count { it }} of ${items.size} packed", color = Pine)
                        Choice("Water bottle", water, glass) { water = it }
                        if (rain) Choice("Rain jacket", jacket, glass) { jacket = it }
                        if (late) Choice("Headlamp", lamp, glass) { lamp = it }
                    } else {
                        Choice("Expect rain", rain, glass) { rain = it }
                        Choice("Return after sunset", late, glass) { late = it }
                    }
                }
                if (glass) LiquidDroidApp(settings = Daylight, content = choices) else choices()
            }
        }
    }
}

@Composable
private fun Choice(title: String, checked: Boolean, glass: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), color = Color(0xFF132E28),
            style = MaterialTheme.typography.titleMedium)
        if (glass) GlassSwitch(checked, null) else Switch(checked, null)
    }
}
