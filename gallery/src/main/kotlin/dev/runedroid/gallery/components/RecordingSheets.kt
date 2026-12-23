package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassSheetValue
import dev.liquiddroid.compose.LiquidSheet
import dev.liquiddroid.compose.LocalLiquidSheetContentPadding
import dev.liquiddroid.compose.rememberLiquidSheetState
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import dev.liquiddroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdge as rememberGlassHeaderScrollEdge
import dev.liquiddroid.compose.LiquidButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize as SourceButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioSheetCardList as GlassSheetCardList
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton as GlassSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar as GlassSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioTextField as GlassTextField

private val formats = listOf("WAV", "AIFF", "FLAC")
private val depths = listOf("16-bit", "24-bit")
private val rates = listOf("44.1 kHz", "48 kHz", "88.2 kHz", "96 kHz", "176.4 kHz", "192 kHz")

internal data class RecordingQuality(
    val format: String = "WAV",
    val depth: String = "24-bit",
    val rate: String = "48 kHz",
) {
    val summary: String get() = "$format · $depth · $rate"

    companion object {
        val Saver = listSaver<RecordingQuality, String>(
            save = { listOf(it.format, it.depth, it.rate) },
            restore = { RecordingQuality(it[0], it[1], it[2]) },
        )
    }
}

@Composable
internal fun RecordingQualitySheet(
    visible: Boolean, quality: RecordingQuality, dismiss: () -> Unit, save: (RecordingQuality) -> Unit,
) {
    val list = rememberLazyListState()
    val state = rememberLiquidSheetState(
        initialValue = GlassSheetValue.Large, dragEnabled = true, showsGrabber = false,
    )
    LiquidSheet(
        visible = visible, sheetState = state, title = "Recording quality",
        onDismissRequest = dismiss,
        topBar = { EditingToolbar("Recording quality", dismiss) },
        topBarBlurProgress = rememberGlassHeaderScrollEdge(list),
    ) {
        // Keep drafts inside the presented window. Closing without Done discards
        // edits, while saveable state retains them through a configuration change.
        var draft by rememberSaveable(stateSaver = RecordingQuality.Saver) { mutableStateOf(quality) }
        val insets = LocalLiquidSheetContentPadding.current
        GlassSheetCardList(
            modifier = Modifier.fillMaxWidth().weight(1f), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = insets.calculateTopPadding() + 8.dp),
        ) {
            item("format") {
                QualityChoices("File format", formats, draft.format) { draft = draft.copy(format = it) }
            }
            item("depth") {
                QualityChoices("Bit depth", depths, draft.depth) { draft = draft.copy(depth = it) }
            }
            item("rate") {
                QualityChoices("Sample rate", rates, draft.rate) { draft = draft.copy(rate = it) }
            }
        }
        SaveButton(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp,
                bottom = insets.calculateBottomPadding() + 16.dp),
        ) { save(draft) }
    }
}

@Composable
private fun QualityChoices(title: String, options: List<String>, value: String, select: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title, modifier = Modifier.padding(start = 16.dp).semantics { heading() },
            style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent,
        )
        AudioChoices(options, value, select)
    }
}

@Composable
internal fun SessionNoteSheet(visible: Boolean, note: String, dismiss: () -> Unit, save: (String) -> Unit) {
    val state = rememberLiquidSheetState(dragEnabled = false, expandFittedForKeyboard = true)
    LiquidSheet(
        visible = visible, sheetState = state, title = "Session note",
        fitContent = true, edgeAttachedInCompactHeight = true,
        onDismissRequest = dismiss,
        topBar = { EditingToolbar("Session note", dismiss) },
    ) {
        var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(note, TextRange(note.length)))
        }
        val commit: () -> Unit = { save(draft.text.trim()) }
        val feedback = LocalHapticFeedback.current
        Column(
            Modifier.fillMaxWidth().padding(LocalLiquidSheetContentPadding.current)
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GlassGroupedList {
                GlassTextField(
                    value = draft, onValueChange = { draft = it }, placeholder = "Add a note",
                    modifier = Modifier.semantics { contentDescription = "Session note" },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        commit()
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    }),
                )
            }
            SaveButton(onClick = commit)
        }
    }
}

@Composable
private fun EditingToolbar(title: String, dismiss: () -> Unit) {
    val feedback = LocalHapticFeedback.current
    GlassSheetTopToolbar(title = title, actions = {
        GlassSheetToolbarButton(onClick = {
            dismiss()
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }) { SfIcon("xmark", "Cancel") }
    })
}

@Composable
private fun SaveButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    LiquidButton(
        onClick = onClick, modifier = modifier.fillMaxWidth(),
        size = SourceButtonSize.Large, style = ButtonStyle.Prominent,
    ) { Text("Done") }
}
