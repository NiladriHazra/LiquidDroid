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
private val roomNames = listOf("录音棚", "阁楼", "画廊", "大教堂", "俱乐部", "剧院", "音乐厅", "体育馆")
private val inputNames = listOf("麦克风", "线路输入", "USB")
private const val defaultOutput = "耳机"
private const val defaultFormat = "立体声"
private val channelNames = listOf("单声道", "立体声", "环绕声")
private const val defaultName = "蓝调时刻"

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
            val favoriteAction = if (favorite) "取消收藏" else "加入收藏"
            GlassTooltip(favoriteAction) {
                LiquidIconButton(onClick = { favorite = !favorite }) {
                    SfIcon(if (favorite) "heart.fill" else "heart", favoriteAction)
                }
            }
            LiquidIconButton(
                onClick = { more = true },
                modifier = Modifier.glassMenuAnchor(menuAnchor) { more = true },
            ) { SfIcon("ellipsis", "预设操作") }
        }
        GlassGroupedList {
            GlassListRow("房间", detail = room, showTopSeparator = false, onClick = {
                roomDraft = room
                present(PresetWindow.Room)
            })
            GlassListRow("输入", detail = input, onClick = { present(PresetWindow.Input) })
            GlassListRow("输出", detail = output, onClick = {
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
                        SfIcon("chevron.up.chevron.down", "格式", size = 15.dp)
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
                GlassMenuSwitchItem("响度标准化", normalize, ::setNormalize)
                LiquidMenuSeparator()
                LiquidMenuItem(
                    title = "重置格式", systemName = "arrow.counterclockwise",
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
                title = "预设详情", adaptToSheet = false, backdrop = backdrop,
                modifier = Modifier.weight(1f),
                anchor = {
                    LiquidButton(onClick = { window = PresetWindow.Info }, modifier = Modifier.fillMaxWidth()) {
                        Text("详情")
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
                    GlassMenuSwitchItem("响度标准化", normalize, ::setNormalize)
                }
            }
        }
        GlassGroupedList {
            GlassListRow("重命名预设", showTopSeparator = false, showDisclosure = false, onClick = rename)
            GlassListRow("重置预设", titleColor = colors.destructive, onClick = { present(PresetWindow.Reset) }, showDisclosure = false)
        }
        GlassGroupedList {
            GlassListRow(
                "录音质量", subtitle = quality.summary, showTopSeparator = false,
                onClick = { present(PresetWindow.Quality) },
            )
            GlassListRow(
                titleContent = { GlassListRowText("录音备注", Modifier.fillMaxWidth()) },
                subtitleContent = {
                    GlassListRowText(
                        note.ifBlank { "给这个预设加备注" }, Modifier.padding(end = 8.dp),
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
            title = "预设操作", expandedDescription = "已展开", collapsedDescription = "已折叠",
            backdrop = backdrop, onDismiss = { more = false },
            items = listOf(
                outputMenu(output) {
                    if (it != output) {
                        output = it
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                },
                GlassCascadingMenuItem("收藏", checked = favorite, onClick = {
                    favorite = !favorite
                    feedback.performHapticFeedback(if (favorite) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                }),
                GlassCascadingMenuItem("重命名", systemName = "pencil", onClick = rename),
                GlassCascadingMenuItem("重置", destructive = true, separatorBefore = true, onClick = {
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
        visible = window == PresetWindow.Input, fitContent = true, title = "音频输入",
        onDismissRequest = dismiss,
    ) {
        GlassActionSheetContent(title = "音频输入") {
            AudioChoices(inputNames, input) {
                input = it
                dismiss()
            }
            GlassSheetButton(onClick = {
                dismiss()
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
        }
    }

    val cancel = GlassAlertButton("取消", dismiss, GlassAlertRole.Cancel)
    val valid = nameDraft.text.isNotBlank()
    val save: () -> Unit = {
        if (valid) {
            name = nameDraft.text.trim()
            dismiss()
        }
    }
    LiquidAlert(
        visible = window == PresetWindow.Rename, title = "重命名预设",
        onDismissRequest = dismiss,
        buttons = listOf(cancel, GlassAlertButton("保存", save, enabled = valid)),
    ) {
        GlassAlertFieldGroup {
            GlassAlertTextField(
                value = nameDraft, onValueChange = { nameDraft = it }, placeholder = "预设名称",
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
        visible = window == PresetWindow.Reset, title = "重置这个预设？",
        message = "原来的名称和音频设置会覆盖你的修改。",
        onDismissRequest = dismiss,
        buttons = listOf(cancel, GlassAlertButton("重置", {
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
        title = "监听音箱", children = listOf(route("监听音箱 A"), route("监听音箱 B")),
    )
    return GlassCascadingMenuItem(
        title = "输出", subtitle = current,
        children = listOf(route(defaultOutput), route("扬声器"), monitors),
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
        visible = visible, title = "房间",
        sheetState = rememberLiquidSheetState(skipPartiallyExpanded = false, mediumHeight = 360.dp),
        onDismissRequest = dismiss,
        topBarBlurProgress = blur,
        topBar = {
            GlassSheetTopToolbar(
                title = "房间",
                navigation = {
                    GlassSheetButton(onClick = {
                        dismiss()
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }) { Text("取消") }
                },
                actions = {
                    GlassSheetButton(onClick = {
                        apply()
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    }) { Text("完成") }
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
