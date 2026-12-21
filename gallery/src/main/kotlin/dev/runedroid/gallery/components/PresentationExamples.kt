package dev.runedroid.gallery.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioActionSheetContent
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenu
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioListRowText
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuSeparator
import io.github.neoruaa.glasmio.ui.GlasmioMenuSwitchItem
import io.github.neoruaa.glasmio.ui.GlasmioPopover
import io.github.neoruaa.glasmio.ui.GlasmioSheetButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioTooltip
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

private enum class PresetWindow { Room, Input, Info, Rename, Reset, Quality, Note }
private val roomNames = listOf("Studio", "Loft", "Gallery", "Cathedral", "Club", "Theater", "Concert hall", "Arena")
private val inputNames = listOf("Microphone", "Line in", "USB")
private const val defaultOutput = "Headphones"
private const val defaultFormat = "Stereo"
private val channelNames = listOf("Mono", "Stereo", "Surround")
private const val defaultName = "Blue hour"

@Composable
fun PresentationExamples() {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var room by rememberSaveable { mutableStateOf(roomNames.first()) }
    var input by rememberSaveable { mutableStateOf(inputNames.first()) }
    var output by rememberSaveable { mutableStateOf(defaultOutput) }
    var channels by rememberSaveable { mutableStateOf(defaultFormat) }
    var normalize by rememberSaveable { mutableStateOf(false) }
    var quality by rememberSaveable(stateSaver = RecordingQuality.Saver) { mutableStateOf(RecordingQuality()) }
    var note by rememberSaveable { mutableStateOf("") }
    var favorite by rememberSaveable { mutableStateOf(false) }
    var window by rememberSaveable { mutableStateOf<PresetWindow?>(null) }
    var roomDraft by rememberSaveable { mutableStateOf(room) }
    var nameDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name)) }
    val dismiss: () -> Unit = { window = null }
    val rename: () -> Unit = {
        nameDraft = TextFieldValue(name, TextRange(0, name.length))
        window = PresetWindow.Rename
    }
    val reset: () -> Unit = { window = PresetWindow.Reset }
    val backdrop = LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val menuAnchor = rememberGlasmioMenuAnchorState()
    var more by remember { mutableStateOf(false) }
    var formats by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f).semantics { heading() }, style = IosTypography.title2,
                color = colors.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val favoriteAction = if (favorite) "Remove from favorites" else "Add to favorites"
            GlasmioTooltip(favoriteAction) {
                GlasmioIconButton(onClick = { favorite = !favorite }) {
                    SfIcon(if (favorite) "heart.fill" else "heart", favoriteAction)
                }
            }
            GlasmioIconButton(
                onClick = { more = true },
                modifier = Modifier.glasmioMenuAnchor(menuAnchor) { more = true },
            ) { SfIcon("ellipsis", "Preset actions") }
        }
        GlasmioGroupedList {
            GlasmioListRow("Room", detail = room, showTopSeparator = false, onClick = {
                roomDraft = room
                window = PresetWindow.Room
            })
            GlasmioListRow("Input", detail = input, onClick = { window = PresetWindow.Input })
            GlasmioListRow("Output", detail = output, onClick = { more = true })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlasmioMenu(
                expanded = formats,
                onExpandedChange = { formats = it },
                itemCount = channelNames.size + 2,
                separatorCount = 2,
                reserveCheckmarkSpace = true,
                modifier = Modifier.weight(1f),
                backdrop = backdrop,
                anchor = { open ->
                    GlasmioButton(onClick = open, modifier = Modifier.fillMaxWidth()) {
                        Text(channels)
                        SfIcon("chevron.up.chevron.down", "Format", size = 15.dp)
                    }
                },
            ) { layer, close ->
                channelNames.forEach { format ->
                    GlasmioMenuItem(
                        title = format, checked = channels == format, backdrop = layer,
                        onClick = {
                            channels = format
                            close()
                        },
                    )
                }
                GlasmioMenuSeparator()
                GlasmioMenuSwitchItem("Normalize", normalize, { normalize = it })
                GlasmioMenuSeparator()
                GlasmioMenuItem(
                    title = "Reset format", systemName = "arrow.counterclockwise",
                    enabled = normalize || channels != defaultFormat, destructive = true, backdrop = layer,
                    onClick = {
                        channels = defaultFormat
                        normalize = false
                        close()
                    },
                )
            }
            GlasmioPopover(
                visible = window == PresetWindow.Info, onDismissRequest = dismiss,
                title = "Preset details", adaptToSheet = false, backdrop = backdrop,
                modifier = Modifier.weight(1f),
                anchor = {
                    GlasmioButton(onClick = { window = PresetWindow.Info }, modifier = Modifier.fillMaxWidth()) {
                        Text("Details")
                    }
                },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(name, style = IosTypography.headline, color = LocalGlassColors.current.content,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("$input → $output", style = IosTypography.body, color = LocalGlassColors.current.content)
                    Text("$room · $channels", style = IosTypography.subheadline, color = LocalGlassColors.current.secondaryContent)
                    Text(quality.summary, style = IosTypography.subheadline)
                    if (note.isNotBlank()) Text(note, style = IosTypography.body,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    GlasmioMenuSwitchItem("Normalize", normalize, { normalize = it })
                }
            }
        }
        GlasmioGroupedList {
            GlasmioListRow("Rename preset", onClick = rename, showTopSeparator = false, showDisclosure = false)
            GlasmioListRow("Reset preset", titleColor = colors.destructive, onClick = reset, showDisclosure = false)
        }
        GlasmioGroupedList {
            GlasmioListRow(
                "Recording quality", subtitle = quality.summary, showTopSeparator = false,
                onClick = { window = PresetWindow.Quality },
            )
            GlasmioListRow(
                titleContent = { GlasmioListRowText("Session note", Modifier.fillMaxWidth()) },
                subtitleContent = {
                    GlasmioListRowText(
                        note.ifBlank { "Add a note to this preset" }, Modifier.padding(end = 8.dp),
                        secondary = true, maxLines = 2,
                    )
                },
                onClick = { window = PresetWindow.Note },
            )
        }
    }

    if (more) {
        GlasmioCascadingMenu(
            anchorBounds = menuAnchor.bounds, menuAnchorState = menuAnchor,
            title = "Preset actions", expandedDescription = "Expanded", collapsedDescription = "Collapsed",
            backdrop = backdrop, onDismiss = { more = false },
            items = listOf(
                outputMenu(output) { output = it },
                GlasmioCascadingMenuItem("Favorite", checked = favorite, onClick = { favorite = !favorite }),
                GlasmioCascadingMenuItem("Rename", systemName = "pencil", onClick = rename),
                GlasmioCascadingMenuItem("Reset", destructive = true, separatorBefore = true, onClick = reset),
            ),
        )
    }

    RoomSheet(window == PresetWindow.Room, roomDraft, { roomDraft = it }, dismiss) {
        room = roomDraft
        dismiss()
    }
    RecordingQualitySheet(window == PresetWindow.Quality, quality, dismiss) {
        quality = it
        dismiss()
    }
    SessionNoteSheet(window == PresetWindow.Note, note, dismiss) {
        note = it
        dismiss()
    }
    GlasmioBottomSheet(
        visible = window == PresetWindow.Input, fitContent = true, title = "Audio input",
        backdrop = backdrop, onDismissRequest = dismiss,
    ) {
        GlasmioActionSheetContent(title = "Audio input") {
            AudioChoices(inputNames, input) {
                input = it
                dismiss()
            }
            GlasmioSheetButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }

    val cancel = GlasmioAlertButtonSpec("Cancel", dismiss, GlasmioAlertButtonRole.Cancel)
    val valid = nameDraft.text.isNotBlank()
    val save: () -> Unit = {
        if (valid) {
            name = nameDraft.text.trim()
            dismiss()
        }
    }
    GlasmioAlertDialog(
        visible = window == PresetWindow.Rename, title = "Rename preset",
        onDismissRequest = dismiss, backdrop = backdrop,
        buttons = listOf(cancel, GlasmioAlertButtonSpec("Save", save, enabled = valid)),
    ) {
        GlasmioAlertFieldGroup {
            GlasmioAlertTextField(
                value = nameDraft, onValueChange = { nameDraft = it }, placeholder = "Preset name",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        }
    }
    GlasmioAlertDialog(
        visible = window == PresetWindow.Reset, title = "Reset preset?",
        message = "The original name and audio settings will replace your changes.",
        onDismissRequest = dismiss, backdrop = backdrop,
        buttons = listOf(cancel, GlasmioAlertButtonSpec("Reset", {
            name = defaultName
            room = roomNames.first()
            input = inputNames.first()
            output = defaultOutput
            channels = defaultFormat
            normalize = false
            quality = RecordingQuality()
            note = ""
            favorite = false
            dismiss()
        }, GlasmioAlertButtonRole.Destructive)),
    )
}

private fun outputMenu(current: String, select: (String) -> Unit): GlasmioCascadingMenuItem {
    fun route(label: String) = GlasmioCascadingMenuItem(
        title = label, checked = current == label, onClick = { select(label) },
    )
    val monitors = GlasmioCascadingMenuItem(
        title = "Monitors", children = listOf(route("Monitor A"), route("Monitor B")),
    )
    return GlasmioCascadingMenuItem(
        title = "Output", subtitle = current,
        children = listOf(route(defaultOutput), route("Speakers"), monitors),
    )
}

@Composable
private fun RoomSheet(
    visible: Boolean,
    draft: String,
    select: (String) -> Unit,
    dismiss: () -> Unit,
    apply: () -> Unit,
) {
    val scroll = rememberScrollState()
    val blurDistance = with(LocalDensity.current) { 28.dp.toPx() }
    GlasmioBottomSheet(
        visible = visible, title = "Room", skipPartiallyExpanded = false,
        sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false, mediumHeight = 360.dp),
        onDismissRequest = dismiss, backdrop = LocalBlurBackdrop.current,
        topBarBlurProgress = (scroll.value / blurDistance).coerceIn(0f, 1f),
        topBar = {
            GlasmioSheetTopToolbar(
                title = "Room",
                navigation = { GlasmioSheetButton(onClick = dismiss) { Text("Cancel") } },
                actions = { GlasmioSheetButton(onClick = apply) { Text("Done") } },
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll)
                .padding(LocalGlasmioSheetContentPadding.current).padding(horizontal = 16.dp, vertical = 12.dp),
        ) { AudioChoices(roomNames, draft, select) }
    }
}

@Composable
internal fun AudioChoices(options: List<String>, current: String, select: (String) -> Unit) {
    GlasmioGroupedList {
        options.forEachIndexed { index, choice ->
            GlasmioListRow(
                choice, showTopSeparator = index > 0, showDisclosure = false,
                modifier = Modifier.semantics { selected = choice == current },
                onClick = { select(choice) },
                trailing = {
                    if (choice == current) {
                        SfIcon("checkmark", null, tint = LocalGlassColors.current.accent, size = 18.dp)
                    }
                },
            )
        }
    }
}
