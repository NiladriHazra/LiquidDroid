package dev.liquiddroid.compose.material3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.liquiddroid.compose.GlassBehind
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassRecipe
import dev.liquiddroid.compose.OverPage

private val PickerShape = ContinuousRoundedRectangle(34.dp)

/** Import-compatible with Material's DatePickerDialog. Material's own DatePicker works inside unchanged. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun DatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit,
): Unit = PickerGlass(onDismissRequest, modifier, properties, null, null, dismissButton, confirmButton, content)

/** Import-compatible with Material's TimePickerDialog. Material's own TimePicker works inside unchanged. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun TimePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    modeToggleButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
): Unit = PickerGlass(onDismissRequest, modifier, properties, title, modeToggleButton, dismissButton, confirmButton, content)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerGlass(
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    properties: DialogProperties,
    title: (@Composable () -> Unit)?,
    toggle: (@Composable () -> Unit)?,
    dismissButton: (@Composable () -> Unit)?,
    confirmButton: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = GlassControl {
    OverPage {
        BasicAlertDialog(onDismissRequest, modifier, properties) {
            GlassBehind(PickerShape, GlassRecipe.RegularLarge, Modifier.padding(16.dp).widthIn(max = 380.dp)) {
                PickerOnGlass {
                    Column(Modifier.padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (title != null) Box(Modifier.align(Alignment.Start).padding(start = 24.dp, top = 24.dp, bottom = 16.dp)) {
                            ProvideTextStyle(MaterialTheme.typography.titleMedium, title)
                        }
                        content()
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            toggle?.invoke()
                            Spacer(Modifier.weight(1f))
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/** Material's pickers paint the dialog color behind themselves, which would hide the glass. */
@Composable
private fun PickerOnGlass(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = scheme.copy(
            surfaceContainerHigh = Color.Transparent,
            surfaceContainerHighest = scheme.onSurface.copy(alpha = .08f),
        ),
        shapes = MaterialTheme.shapes, typography = MaterialTheme.typography,
    ) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}
