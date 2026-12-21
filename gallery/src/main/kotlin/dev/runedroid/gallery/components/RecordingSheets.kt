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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdge
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioSheetCardList
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioSheetValue
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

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
    val state = rememberGlasmioSheetState(
        initialValue = GlasmioSheetValue.Large, dragEnabled = true, showsGrabber = false,
    )
    GlasmioBottomSheet(
        visible = visible, sheetState = state, title = "Recording quality",
        backdrop = LocalBlurBackdrop.current, onDismissRequest = dismiss,
        topBar = { EditingToolbar("Recording quality", dismiss) },
        topBarBlurProgress = rememberGlasmioHeaderScrollEdge(list),
    ) {
        // Keep drafts inside the presented window. Closing without Done discards
        // edits, while saveable state retains them through a configuration change.
        var draft by rememberSaveable(stateSaver = RecordingQuality.Saver) { mutableStateOf(quality) }
        val insets = LocalGlasmioSheetContentPadding.current
        GlasmioSheetCardList(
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
    val state = rememberGlasmioSheetState(dragEnabled = false, expandFittedForKeyboard = true)
    GlasmioBottomSheet(
        visible = visible, sheetState = state, title = "Session note",
        fitContent = true, edgeAttachedInCompactHeight = true,
        backdrop = LocalBlurBackdrop.current, onDismissRequest = dismiss,
        topBar = { EditingToolbar("Session note", dismiss) },
    ) {
        var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(note, TextRange(note.length)))
        }
        val commit: () -> Unit = { save(draft.text.trim()) }
        Column(
            Modifier.fillMaxWidth().padding(LocalGlasmioSheetContentPadding.current)
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GlasmioGroupedList {
                GlasmioTextField(
                    value = draft, onValueChange = { draft = it }, placeholder = "Add a note",
                    modifier = Modifier.semantics { contentDescription = "Session note" },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                )
            }
            SaveButton(onClick = commit)
        }
    }
}

@Composable
private fun EditingToolbar(title: String, dismiss: () -> Unit) {
    GlasmioSheetTopToolbar(title = title, actions = {
        GlasmioSheetToolbarButton(onClick = dismiss) { SfIcon("xmark", "Cancel") }
    })
}

@Composable
private fun SaveButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlasmioButton(
        onClick = onClick, modifier = modifier.fillMaxWidth(),
        size = GlasmioButtonSize.Large, emphasis = GlassEmphasis.Prominent,
    ) { Text("Done") }
}
