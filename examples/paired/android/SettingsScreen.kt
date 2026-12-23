package dev.liquiddroid.consumer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onSave: () -> Unit, onPreview: () -> Unit) {
    var alerts by remember { mutableStateOf(true) }
    var level by remember { mutableFloatStateOf(0.5f) }
    val start = rememberDatePickerState()
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Notifications")
            Switch(alerts, { alerts = it }, Modifier.testTag("settings.alerts").semantics {
                contentDescription = "Notifications"
            })
        }
        Slider(value = level, onValueChange = { level = it }, steps = 3,
            modifier = Modifier.semantics { contentDescription = "Level" })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            Button(onClick = onPreview, modifier = Modifier.testTag("settings.preview")) {
                Text("Try it")
            }
            Button(onClick = onSave, modifier = Modifier.testTag("settings.save")) {
                Text("Save")
            }
        }
        DatePicker(state = start, modifier = Modifier.testTag("settings.start"))
    }
}
