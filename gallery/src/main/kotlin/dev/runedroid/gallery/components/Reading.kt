package dev.runedroid.gallery.components

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.LiquidSelect
import dev.runedroid.gallery.LocalPageVisible
import io.github.neoruaa.glasmio.core.IosDynamicTypeSize
import io.github.neoruaa.glasmio.core.IosTextStyle
import io.github.neoruaa.glasmio.core.IosTextVariant
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.rememberGlasmioTextStyles as rememberGlassTextStyles
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole as GlassAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec as GlassAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog as GlassAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup as GlassAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField as GlassAlertTextField
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem as GlassCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioEditableText as GlassEditableText
import io.github.neoruaa.glasmio.ui.GlasmioTextSelectionHost as GlassTextSelectionHost

@Composable
internal fun typographyRows(): LazyListScope.() -> Unit {
    var size by rememberSaveable { mutableStateOf(IosDynamicTypeSize.Large) }
    val styles = rememberGlassTextStyles(dynamicTypeSize = size)
    return {
        item("dynamic-type") {
            Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 4.dp)) {
                LiquidSelect(
                    selected = size, items = IosDynamicTypeSize.entries, label = { it.displayName },
                    onSelected = { size = it },
                    modifier = Modifier.semantics { contentDescription = "Dynamic Type size" },
                )
            }
        }
        for (role in IosTextStyle.entries) {
            item(key = role.name, contentType = "role") {
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (variant in role.variants) {
                        val style = styles[role, variant]
                        Text(role.displayName, style = style, modifier = Modifier.semantics {
                            if (variant == IosTextVariant.Regular) heading()
                            contentDescription = "${role.displayName}, ${variant.label()}, ${style.fontSize.value.toInt()} sp"
                        })
                    }
                }
            }
        }
    }
}

private fun IosTextVariant.label() = when (this) {
    IosTextVariant.Regular -> "Regular"
    IosTextVariant.Emphasized -> "Emphasized"
    IosTextVariant.Italic -> "Italic"
    IosTextVariant.EmphasizedItalic -> "Emphasized italic"
}

private fun TextFieldValue.replaceSelection(replacement: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val richText = buildAnnotatedString {
        append(annotatedString.subSequence(0, start))
        append(replacement)
        append(annotatedString.subSequence(end, text.length))
    }
    return TextFieldValue(richText, TextRange(start + replacement.length))
}

private fun TextFieldValue.withLink(address: String, accent: Color): TextFieldValue {
    val old = if (selection.collapsed) replaceSelection(address) else this
    val start = selection.min
    val end = if (selection.collapsed) start + address.length else selection.max
    val annotated = AnnotatedString.Builder(old.annotatedString).apply {
        addStringAnnotation("URL", address, start, end)
        addStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline), start, end)
    }.toAnnotatedString()
    return TextFieldValue(annotated, TextRange(end))
}

/** A bounded, full-height editor. Its own scroll state keeps the insertion point visible above the IME. */
@Suppress("DEPRECATION")
@Composable
internal fun EditingPage(top: Dp, bottom: Dp, scroll: ScrollState) {
    val title = rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue("Field notes"))
    }
    val note = rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue("The tide was low at sunrise. We followed the sand around the headland to a quiet cove."))
    }
    var editingTitle by remember { mutableStateOf(false) }
    var linkOpen by rememberSaveable { mutableStateOf(false) }
    var linkTitle by rememberSaveable { mutableStateOf(false) }
    var linkStart by rememberSaveable { mutableIntStateOf(0) }
    var linkEnd by rememberSaveable { mutableIntStateOf(0) }
    var address by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val active = if (editingTitle) title else note
    val clipboard = LocalClipboardManager.current
    val colors = LocalGlassColors.current
    val paper = if (colors.isDark) Color.Black else Color.White
    val layer = rememberLayerBackdrop()
    val feedback = LocalHapticFeedback.current
    val actions = remember(active, clipboard, feedback) {
        fun insert(text: String) {
            active.value = active.value.replaceSelection(if (active === title) text.lineSequence().first() else text)
            feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
        }
        fun selected(): String {
            val text = active.value
            return text.text.substring(text.selection.min, text.selection.max)
        }
        listOf(
            GlassCascadingMenuItem("Paste and Match Style", "document.on.clipboard", onClick = {
                clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let(::insert)
            }),
            GlassCascadingMenuItem("Add Link", "link", onClick = {
                linkTitle = active === title
                linkStart = active.value.selection.min
                linkEnd = active.value.selection.max
                address = TextFieldValue()
                linkOpen = true
                feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
            }),
            GlassCascadingMenuItem("Replace…", "character.cursor.ibeam", separatorBefore = true, children = listOf(
                GlassCascadingMenuItem("Sunrise", onClick = { insert("Sunrise") }),
                GlassCascadingMenuItem("Blue hour", onClick = { insert("Blue hour") }),
            )),
            GlassCascadingMenuItem("Writing Tools", "pencil.and.scribble", children = listOf(
                GlassCascadingMenuItem("UPPERCASE", onClick = { insert(selected().uppercase()) }),
                GlassCascadingMenuItem("lowercase", onClick = { insert(selected().lowercase()) }),
            )),
            GlassCascadingMenuItem("AutoFill", "keyboard", children = listOf(
                GlassCascadingMenuItem("Artist", onClick = { insert("Harbor Radio") }),
                GlassCascadingMenuItem("Album", onClick = { insert("Coast walk") }),
            )),
        )
    }

    val insets = PaddingValues(top = top, bottom = bottom)
    GlassTextSelectionHost(backdrop = layer, additionalItems = actions) {
        Column(
            Modifier.fillMaxSize().layerBackdrop(layer, reuseContent = true).background(paper)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(insets).consumeWindowInsets(insets).imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            val heading = IosTypography.title1.copy(color = colors.content, fontWeight = FontWeight.Bold)
            GlassEditableText(
                value = title.value, onValueChange = { title.value = it }, textStyle = heading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .onFocusChanged { if (it.hasFocus) editingTitle = true }
                    .semantics { contentDescription = "Title" },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (title.value.text.isEmpty()) Text("Title", style = heading, color = colors.secondaryContent)
                        inner()
                    }
                },
            )
            GlassEditableText(
                value = note.value, onValueChange = { note.value = it }, scrollState = scroll,
                singleLine = false, textStyle = IosTypography.body.copy(color = colors.content, lineHeight = 20.sp),
                modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp)
                    .onFocusChanged { if (it.hasFocus) editingTitle = false }.semantics { contentDescription = "Notes" },
            )
            val range = note.value.selection
            Text(
                if (range.collapsed) "${note.value.text.length} characters" else "${range.length} selected",
                style = IosTypography.footnote, color = colors.secondaryContent,
            )
        }
    }

    val dismiss = {
        linkOpen = false
        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    val url = address.text.trim()
    val valid = remember(url) {
        val uri = Uri.parse(url)
        uri.scheme?.lowercase() in listOf("http", "https") && !uri.host.isNullOrBlank() && url.none { it.isWhitespace() }
    }
    GlassAlertDialog(
        visible = linkOpen && LocalPageVisible.current, backdrop = layer,
        title = "Add Link", onDismissRequest = dismiss,
        buttons = listOf(
            GlassAlertButtonSpec("Cancel", dismiss, GlassAlertButtonRole.Cancel),
            GlassAlertButtonSpec("Done", {
                val target = if (linkTitle) title else note
                val value = target.value
                val bounds = 0..value.text.length
                val range = TextRange(linkStart.coerceIn(bounds), linkEnd.coerceIn(bounds))
                target.value = value.copy(selection = range).withLink(url, colors.accent)
                linkOpen = false
                feedback.performHapticFeedback(HapticFeedbackType.Confirm)
            }, enabled = valid),
        ),
    ) {
        GlassAlertFieldGroup {
            GlassAlertTextField(
                value = address, onValueChange = { address = it }, placeholder = "https://",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.semantics { contentDescription = "Web address" },
            )
        }
    }
}
