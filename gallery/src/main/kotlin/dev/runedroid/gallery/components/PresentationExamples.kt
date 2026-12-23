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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassAlertButton
import dev.liquiddroid.compose.GlassAlertRole
import dev.liquiddroid.compose.LiquidAlert
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.compose.LiquidMenu
import dev.liquiddroid.compose.LiquidMenuItem
import dev.liquiddroid.compose.LiquidMenuSeparator
import dev.liquiddroid.compose.LiquidSheet
import dev.liquiddroid.compose.LocalLiquidSheetContentPadding
import dev.liquiddroid.compose.rememberLiquidSheetState
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor as glassMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState as rememberGlassMenuAnchorState
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioActionSheetContent as GlassActionSheetContent
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup as GlassAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField as GlassAlertTextField
import dev.liquiddroid.compose.LiquidButton
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenu as GlassCascadingMenu
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem as GlassCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import io.github.neoruaa.glasmio.ui.GlasmioListRowText as GlassListRowText
import io.github.neoruaa.glasmio.ui.GlasmioMenuSwitchItem as GlassMenuSwitchItem
import io.github.neoruaa.glasmio.ui.GlasmioPopover as GlassPopover
import io.github.neoruaa.glasmio.ui.GlasmioSheetButton as GlassSheetButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar as GlassSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioTooltip as GlassTooltip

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
    val feedback = LocalHapticFeedback.current
    val dismiss: () -> Unit = { window = null }
    fun present(next: PresetWindow) {
        if (window == next) return
        window = next
        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
    }
    fun setNormalize(next: Boolean) {
        if (normalize == next) return
        normalize = next
        feedback.performHapticFeedback(if (next) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    }
    val rename: () -> Unit = {
        nameDraft = TextFieldValue(name, TextRange(0, name.length))
        present(PresetWindow.Rename)
    }
    val backdrop = LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val menuAnchor = rememberGlassMenuAnchorState()
    var more by remember { mutableStateOf(false) }
    var formats by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f).semantics { heading() }, style = IosTypography.title2,
                color = colors.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val favoriteAction = if (favorite) "Remove from favorites" else "Add to favorites"
            GlassTooltip(favoriteAction) {
                LiquidIconButton(onClick = { favorite = !favorite }) {
                    SfIcon(if (favorite) "heart.fill" else "heart", favoriteAction)
                }
            }
            LiquidIconButton(
                onClick = { more = true },
                modifier = Modifier.glassMenuAnchor(menuAnchor) { more = true },
            ) { SfIcon("ellipsis", "Preset actions") }
        }
        GlassGroupedList {
            GlassListRow("Room", detail = room, showTopSeparator = false, onClick = {
                roomDraft = room
                present(PresetWindow.Room)
            })
            GlassListRow("Input", detail = input, onClick = { present(PresetWindow.Input) })
            GlassListRow("Output", detail = output, onClick = {
                more = true
                feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
            })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidMenu(
                expanded = formats,
                onExpandedChange = { formats = it },
                itemCount = channelNames.size + 2,
                separatorCount = 2,
                reserveCheckmarkSpace = true,
                modifier = Modifier.weight(1f),
                anchor = { open ->
                    LiquidButton(onClick = open, modifier = Modifier.fillMaxWidth()) {
                        Text(channels)
                        SfIcon("chevron.up.chevron.down", "Format", size = 15.dp)
                    }
                },
            ) { layer, close ->
                channelNames.forEach { format ->
                    LiquidMenuItem(
                        title = format, checked = channels == format, backdrop = layer,
                        onClick = {
                            channels = format
                            close()
                        },
                    )
                }
                LiquidMenuSeparator()
                GlassMenuSwitchItem("Normalize", normalize, ::setNormalize)
                LiquidMenuSeparator()
                LiquidMenuItem(
                    title = "Reset format", systemName = "arrow.counterclockwise",
                    enabled = normalize || channels != defaultFormat, destructive = true, backdrop = layer,
                    onClick = {
                        channels = defaultFormat
                        normalize = false
                        close()
                    },
                )
            }
            GlassPopover(
                visible = window == PresetWindow.Info, onDismissRequest = dismiss,
                title = "Preset details", adaptToSheet = false, backdrop = backdrop,
                modifier = Modifier.weight(1f),
                anchor = {
                    LiquidButton(onClick = { window = PresetWindow.Info }, modifier = Modifier.fillMaxWidth()) {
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
                    GlassMenuSwitchItem("Normalize", normalize, ::setNormalize)
                }
            }
        }
        GlassGroupedList {
            GlassListRow("Rename preset", showTopSeparator = false, showDisclosure = false, onClick = rename)
            GlassListRow("Reset preset", titleColor = colors.destructive, onClick = { present(PresetWindow.Reset) }, showDisclosure = false)
        }
        GlassGroupedList {
            GlassListRow(
                "Recording quality", subtitle = quality.summary, showTopSeparator = false,
                onClick = { present(PresetWindow.Quality) },
            )
            GlassListRow(
                titleContent = { GlassListRowText("Session note", Modifier.fillMaxWidth()) },
                subtitleContent = {
                    GlassListRowText(
                        note.ifBlank { "Add a note to this preset" }, Modifier.padding(end = 8.dp),
                        secondary = true, maxLines = 2,
                    )
                },
                onClick = { present(PresetWindow.Note) },
            )
        }
    }

    if (more) {
        GlassCascadingMenu(
            anchorBounds = menuAnchor.bounds, menuAnchorState = menuAnchor,
            title = "Preset actions", expandedDescription = "Expanded", collapsedDescription = "Collapsed",
            backdrop = backdrop, onDismiss = { more = false },
            items = listOf(
                outputMenu(output) {
                    if (it != output) {
                        output = it
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
                GlassCascadingMenuItem("Favorite", checked = favorite, onClick = {
                    favorite = !favorite
                    feedback.performHapticFeedback(if (favorite) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                }),
                GlassCascadingMenuItem("Rename", systemName = "pencil", onClick = rename),
                GlassCascadingMenuItem("Reset", destructive = true, separatorBefore = true, onClick = {
                    present(PresetWindow.Reset)
                }),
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
    LiquidSheet(
        visible = window == PresetWindow.Input, fitContent = true, title = "Audio input",
        onDismissRequest = dismiss,
    ) {
        GlassActionSheetContent(title = "Audio input") {
            AudioChoices(inputNames, input) {
                input = it
                dismiss()
            }
            GlassSheetButton(onClick = {
                dismiss()
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }

    val cancel = GlassAlertButton("Cancel", dismiss, GlassAlertRole.Cancel)
    val valid = nameDraft.text.isNotBlank()
    val save: () -> Unit = {
        if (valid) {
            name = nameDraft.text.trim()
            dismiss()
        }
    }
    LiquidAlert(
        visible = window == PresetWindow.Rename, title = "Rename preset",
        onDismissRequest = dismiss,
        buttons = listOf(cancel, GlassAlertButton("Save", save, enabled = valid)),
    ) {
        GlassAlertFieldGroup {
            GlassAlertTextField(
                value = nameDraft, onValueChange = { nameDraft = it }, placeholder = "Preset name",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (valid) {
                        save()
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                }),
            )
        }
    }
    LiquidAlert(
        visible = window == PresetWindow.Reset, title = "Reset preset?",
        message = "The original name and audio settings will replace your changes.",
        onDismissRequest = dismiss,
        buttons = listOf(cancel, GlassAlertButton("Reset", {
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
        }, GlassAlertRole.Destructive)),
    )
}

private fun outputMenu(current: String, select: (String) -> Unit): GlassCascadingMenuItem {
    fun route(label: String) = GlassCascadingMenuItem(
        title = label, checked = current == label, onClick = { select(label) },
    )
    val monitors = GlassCascadingMenuItem(
        title = "Monitors", children = listOf(route("Monitor A"), route("Monitor B")),
    )
    return GlassCascadingMenuItem(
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
    val feedback = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    val blurDistance = with(LocalDensity.current) { 28.dp.toPx() }
    // Once the header is fully covered, scrolling the column no longer
    // needs to recompose the sheet or its action bar.
    val blur by remember(scroll, blurDistance) {
        derivedStateOf { (scroll.value / blurDistance).coerceIn(0f, 1f) }
    }
    LiquidSheet(
        visible = visible, title = "Room",
        sheetState = rememberLiquidSheetState(skipPartiallyExpanded = false, mediumHeight = 360.dp),
        onDismissRequest = dismiss,
        topBarBlurProgress = blur,
        topBar = {
            GlassSheetTopToolbar(
                title = "Room",
                navigation = {
                    GlassSheetButton(onClick = {
                        dismiss()
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }) { Text("Cancel") }
                },
                actions = {
                    GlassSheetButton(onClick = {
                        apply()
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    }) { Text("Done") }
                },
            )
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll)
                .padding(LocalLiquidSheetContentPadding.current).padding(horizontal = 16.dp, vertical = 12.dp),
        ) { AudioChoices(roomNames, draft, select) }
    }
}

@Composable
internal fun AudioChoices(options: List<String>, current: String, select: (String) -> Unit) {
    val feedback = LocalHapticFeedback.current
    GlassGroupedList {
        options.forEachIndexed { index, choice ->
            GlassListRow(
                choice, showTopSeparator = index > 0, showDisclosure = false,
                modifier = Modifier.semantics { selected = choice == current },
                onClick = {
                    select(choice)
                    if (choice != current) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                },
                trailing = {
                    if (choice == current) {
                        SfIcon("checkmark", null, tint = LocalGlassColors.current.accent, size = 18.dp)
                    }
                },
            )
        }
    }
}
