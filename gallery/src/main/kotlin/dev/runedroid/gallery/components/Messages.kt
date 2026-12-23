package dev.runedroid.gallery.components

import android.icu.text.BreakIterator
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidAlert
import dev.liquiddroid.compose.LiquidIconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.runedroid.gallery.LocalPageVisible
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole as GlassAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec as GlassAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup as GlassAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField as GlassAlertTextField
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem as GlassCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioEditableText as GlassEditableText
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioMessageBubble as GlassMessageBubble
import io.github.neoruaa.glasmio.ui.GlasmioMessageContextMenu as GlassMessageContextMenu
import io.github.neoruaa.glasmio.ui.GlasmioMessageReaction as GlassMessageReaction
import io.github.neoruaa.glasmio.ui.GlasmioMessageReactionArtwork as GlassMessageReactionArtwork
import io.github.neoruaa.glasmio.ui.MessageBubbleDefaults

private val reactions = listOf(
    GlassMessageReaction("heart", "Love", "❤️", GlassMessageReactionArtwork.Heart),
    GlassMessageReaction("yes", "Like", "👍", GlassMessageReactionArtwork.ThumbsUp),
    GlassMessageReaction("no", "Dislike", "👎", GlassMessageReactionArtwork.ThumbsDown),
    GlassMessageReaction("funny", "Laugh", "😄", GlassMessageReactionArtwork.Laugh),
    GlassMessageReaction("wow", "Emphasize", "‼️", GlassMessageReactionArtwork.Exclamation),
    GlassMessageReaction("ask", "Question", "❓", GlassMessageReactionArtwork.Question),
)

@Immutable
private data class Message(
    val id: Int,
    val text: String,
    val outgoing: Boolean,
    val quote: String = "",
    val pinned: Boolean = false,
    val reaction: String = "",
    val custom: String = "",
    val edited: Boolean = false,
)

private val soundCheck = listOf(
    Message(1, "Are you free for a sound check?", false),
    Message(2, "Yes, just finishing the mix.", true),
    Message(3, "I saved a seat by the window.", false),
)

// Save values with their bubble, including a quote snapshot if the source is later edited or deleted.
private val threadSaver = listSaver<List<Message>, Any>(
    // listSaver treats an empty list as "no state". Preserve an emptied conversation too.
    save = { thread -> listOf(thread.size) + thread.flatMap { m ->
        listOf(m.id, m.text, m.outgoing, m.quote, m.pinned, m.reaction, m.custom, m.edited)
    } },
    restore = { items -> items.drop(1).chunked(8).map { v ->
        Message(v[0] as Int, v[1] as String, v[2] as Boolean, v[3] as String, v[4] as Boolean,
            v[5] as String, v[6] as String, v[7] as Boolean)
    } },
)

private enum class MessageAction(val label: String, val button: String) {
    Reply("Reply", "Add to preview"),
    Edit("Edit message", "Save"),
    React("Add a reaction", "Add"),
}

@Composable
internal fun conversationRows(list: LazyListState): LazyListScope.() -> Unit {
    var thread by rememberSaveable(stateSaver = threadSaver) { mutableStateOf(soundCheck) }
    var nextId by rememberSaveable { mutableIntStateOf(4) }
    var mode by rememberSaveable { mutableStateOf(MessageAction.Reply) }
    var targetId by rememberSaveable { mutableIntStateOf(0) }
    var preview by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var expanded by remember { mutableIntStateOf(0) }
    val visible = LocalPageVisible.current
    LaunchedEffect(visible) {
        if (!visible) {
            targetId = 0
            expanded = 0
        }
    }
    fun update(message: Message) {
        thread = thread.map { if (it.id == message.id) message else it }
    }
    var reveal by remember { mutableStateOf(false) }
    fun send(text: String, quote: String = "") {
        thread = thread + Message(nextId++, text.trim(), outgoing = true, quote = quote)
        reveal = true
    }
    if (reveal) {
        LaunchedEffect(thread.lastOrNull()?.id) {
            try {
                list.animateScrollToItem(thread.size)
            } finally {
                reveal = false
            }
        }
    }
    val target = thread.firstOrNull { it.id == targetId }
    val result = draft.text.trim()
    val enabled = remember(result, mode) {
        result.isNotEmpty() && (mode != MessageAction.React || BreakIterator.getCharacterInstance().run {
            setText(result)
            first()
            next() == result.length
        })
    }
    val dismiss = { targetId = 0 }
    LiquidAlert(
        visible = target != null && visible, title = mode.label, onDismissRequest = dismiss,
        message = preview.takeUnless { mode == MessageAction.Edit },
        buttons = listOf(
            GlassAlertButtonSpec("Cancel", dismiss, GlassAlertButtonRole.Cancel),
            GlassAlertButtonSpec(mode.button, {
                if (target != null) {
                    when (mode) {
                        MessageAction.Reply -> send(result, target.text)
                        MessageAction.Edit -> update(target.copy(text = result, edited = target.edited || result != target.text))
                        MessageAction.React -> update(target.copy(custom = result, reaction = "custom"))
                    }
                }
                dismiss()
            }, enabled = enabled),
        ),
    ) {
        GlassAlertFieldGroup {
            GlassAlertTextField(
                value = draft, onValueChange = { draft = it },
                placeholder = if (mode == MessageAction.React) "One emoji" else "Message",
                singleLine = mode == MessageAction.React, maxLines = if (mode == MessageAction.React) 1 else 4,
                modifier = Modifier.semantics { contentDescription = mode.label },
            )
        }
    }
    return {
        itemsIndexed(thread, key = { _, message -> message.id }, contentType = { _, _ -> "bubble" }) { index, item ->
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                ConversationBubble(
                    message = item,
                    tail = thread.getOrNull(index + 1)?.outgoing != item.outgoing,
                    open = visible && expanded == item.id,
                    onOpenChange = { open ->
                        if (open) expanded = item.id else if (expanded == item.id) expanded = 0
                    },
                    edit = { action ->
                        val text = when (action) {
                            MessageAction.Edit -> item.text
                            MessageAction.React -> item.custom
                            MessageAction.Reply -> ""
                        }
                        draft = TextFieldValue(text, TextRange(text.length))
                        preview = item.text
                        mode = action
                        targetId = item.id
                    },
                    update = ::update,
                    delete = { thread = thread.filterNot { it.id == item.id } },
                )
            }
        }
        item("composer") {
            MessageComposer { send(it) }
        }
        if (thread != soundCheck) {
            item("reset") {
                LiquidButton("Reset conversation", {
                    thread = soundCheck
                    expanded = 0
                    targetId = 0
                })
            }
        }
    }
}

// Typing should only invalidate this input panel, even for a long conversation.
@Composable
private fun MessageComposer(send: (String) -> Unit) {
    var composer by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val colors = LocalGlassColors.current
    GlassGroupedList(Modifier.widthIn(max = 560.dp).padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassEditableText(
                value = composer, onValueChange = { composer = it }, singleLine = false, maxLines = 4,
                textStyle = IosTypography.body.copy(color = colors.content),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "New message" },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (composer.text.isEmpty()) Text("New message", color = colors.secondaryContent, style = IosTypography.body)
                        inner()
                    }
                },
            )
            LiquidIconButton(
                onClick = {
                    send(composer.text)
                    composer = TextFieldValue()
                },
                enabled = composer.text.isNotBlank(), prominent = true, size = 48.dp,
            ) { SfIcon("arrow.up", "Add to preview", size = 21.dp) }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun ColumnScope.ConversationBubble(
    message: Message,
    tail: Boolean,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    edit: (MessageAction) -> Unit,
    update: (Message) -> Unit,
    delete: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val feedback = LocalHapticFeedback.current
    val side = if (message.outgoing) Alignment.End else Alignment.Start
    val options = if (message.custom.isEmpty()) reactions
        else reactions + GlassMessageReaction("custom", message.custom, message.custom)
    fun prompt(action: MessageAction) {
        edit(action)
        feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
    }
    val actions = buildList {
        add(GlassCascadingMenuItem("Reply", "arrowshape.turn.up.left", onClick = { prompt(MessageAction.Reply) }))
        if (message.outgoing) {
            add(GlassCascadingMenuItem("Edit", "pencil", onClick = { prompt(MessageAction.Edit) }))
        }
        add(GlassCascadingMenuItem("Copy", "document.on.clipboard", onClick = {
            clipboard.setText(AnnotatedString(message.text))
            feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }))
        add(GlassCascadingMenuItem(
            if (message.pinned) "Unpin" else "Pin", if (message.pinned) "pin.slash" else "pin",
            onClick = {
                update(message.copy(pinned = !message.pinned))
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            },
        ))
        add(GlassCascadingMenuItem("Delete", "trash", destructive = true, separatorBefore = true, onClick = {
            delete()
            feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }))
    }
    Column(
        Modifier.align(side).fillMaxWidth(.8f), horizontalAlignment = side,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        GlassMessageContextMenu(
            outgoing = message.outgoing, expanded = open, onExpandedChange = onOpenChange, actions = actions,
            shape = MessageBubbleDefaults.shape(message.outgoing, tail),
            reactions = options, selectedReaction = message.reaction.ifEmpty { null },
        onReaction = {
            update(message.copy(reaction = if (it.id == message.reaction) "" else it.id))
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        },
            onMoreReactions = { prompt(MessageAction.React) },
        ) {
            GlassMessageBubble(outgoing = message.outgoing, showTail = tail) {
                if (message.quote.isNotEmpty()) {
                    Text("“${message.quote}”", style = IosTypography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(message.text)
            }
        }
        val stamp = options.firstOrNull { it.id == message.reaction }
        val caption = listOfNotNull(
            "Pinned".takeIf { message.pinned }, "Edited".takeIf { message.edited }, stamp?.label,
        ).joinToString(" · ")
        if (caption.isNotEmpty()) {
            Text(
                caption, style = IosTypography.caption, color = LocalGlassColors.current.secondaryContent,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}
