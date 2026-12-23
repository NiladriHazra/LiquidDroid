package dev.liquiddroid.consumer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.Switch
import androidx.compose.material3.FilledTonalButton as QuietButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(0, 0))
        val paired = intent.getBooleanExtra("paired", false)
        setContent {
            AppTheme {
                if (paired) PairedPanel() else SettingsPanel()
            }
        }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}

@Composable
private fun PairedPanel() {
    var previews by remember { mutableIntStateOf(0) }
    var saves by remember { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Text("Settings", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.headlineLarge)
            Text("Previews $previews · Saved $saves", Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsScreen(onSave = { saves += 1 }, onPreview = { previews += 1 })
        }
    }
}

@Composable
private fun SettingsPanel() {
    var saved by remember { mutableIntStateOf(0) }
    var enabled by remember { mutableStateOf(true) }
    var level by remember { mutableFloatStateOf(0f) }
    val save = { saved += 1 }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text("Saved $saved")
            Button(onClick = save, enabled = enabled) { Text("Save") }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = enabled, onCheckedChange = { enabled = it })
                Text(if (enabled) "Enabled" else "Disabled", Modifier.padding(top = 12.dp))
            }
            Slider(value = level, onValueChange = { level = it }, steps = 3, valueRange = -10f..10f)
            Text("Level " + level.toInt())
            QuietButton(onClick = save) { Text("Save quietly") }
            OutlinedButton(onClick = save) { Text("Save a copy") }
            ElevatedButton(onClick = save) { Text("Save to device") }
            TextButton(onClick = save) { Text("Keep draft") }
            Row {
                IconButton(onClick = save) { Text("A") }
                OutlinedIconButton(onClick = save) { Text("B") }
                FilledIconButton(onClick = save) { Text("C") }
                FilledTonalIconButton(onClick = save) { Text("D") }
            }
            Button(onClick = save, colors = ButtonDefaults.buttonColors()) { Text("Custom") }
        }
    }
}
