package dev.runedroid.gallery.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.runedroid.compose.LiquidButton
import dev.runedroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioEditableText
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioMessageBubble
import io.github.neoruaa.glasmio.ui.GlasmioMessageContextMenu
import io.github.neoruaa.glasmio.ui.GlasmioMessageReaction
import io.github.neoruaa.glasmio.ui.GlasmioMessageReactionArtwork
import io.github.neoruaa.glasmio.ui.GlasmioTextField

@Composable
internal fun TypeExamples() {
    val roles = listOf(
        "Large title" to IosTypography.largeTitle, "Title 1" to IosTypography.title1,
        "Title 2" to IosTypography.title2, "Title 3" to IosTypography.title3,
        "Headline" to IosTypography.headline, "Body" to IosTypography.body,
        "Callout" to IosTypography.callout, "Subheadline" to IosTypography.subheadline,
        "Footnote" to IosTypography.footnote, "Caption 1" to IosTypography.caption1,
        "Caption 2" to IosTypography.caption2,
    )
    GlasmioGroupedList {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((name, style) in roles) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = style, modifier = Modifier.weight(1f))
                    Text(
                        "${style.fontSize.value.toInt()} sp",
                        style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
                    )
                }
            }
        }
    }
}

@Composable
internal fun EditingExamples() {
    var title by rememberSaveable { mutableStateOf("Field notes") }
    var note by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue("The tide was low at sunrise. We followed the sand around the headland to a quiet cove."))
    }
    GlasmioGroupedList {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            GlasmioTextField(
                value = title, onValueChange = { title = it }, placeholder = "Title",
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Title" },
            )
            GlasmioEditableText(
                value = note, onValueChange = { note = it },
                singleLine = false, maxLines = 12, textStyle = IosTypography.body,
                modifier = Modifier.fillMaxWidth().heightIn(min = 165.dp).semantics { contentDescription = "Notes" },
            )
        }
    }
    Text(
        if (note.selection.collapsed) "${note.text.length} characters" else "${note.selection.length} selected",
        style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

private val reactions = listOf(
    GlasmioMessageReaction("heart", "Love", "❤️", GlasmioMessageReactionArtwork.Heart),
    GlasmioMessageReaction("yes", "Like", "👍", GlasmioMessageReactionArtwork.ThumbsUp),
    GlasmioMessageReaction("no", "Dislike", "👎", GlasmioMessageReactionArtwork.ThumbsDown),
    GlasmioMessageReaction("funny", "Laugh", "😄", GlasmioMessageReactionArtwork.Laugh),
    GlasmioMessageReaction("wow", "Emphasize", "‼️", GlasmioMessageReactionArtwork.Exclamation),
    GlasmioMessageReaction("ask", "Question", "❓", GlasmioMessageReactionArtwork.Question),
)

@Composable
internal fun MessageExamples() {
    var drafts by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var reply by rememberSaveable { mutableStateOf("") }
    var quote by rememberSaveable { mutableStateOf<String?>(null) }
    val thread = listOf("Are you free for a sound check?", "Yes, just finishing the mix.", "I saved a seat by the window.") + drafts
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((index, text) in thread.withIndex()) {
            key(index) {
                val outgoing = index == 1 || index >= 3
                var open by remember { mutableStateOf(false) }
                var stamp by rememberSaveable { mutableStateOf<String?>(null) }
                var pinned by rememberSaveable { mutableStateOf(false) }
                Column(
                    modifier = Modifier.align(if (outgoing) Alignment.End else Alignment.Start).fillMaxWidth(.84f),
                    horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
                ) {
                    GlasmioMessageContextMenu(
                        outgoing = outgoing, expanded = open, onExpandedChange = { open = it },
                        actions = listOf(
                            GlasmioCascadingMenuItem("Reply", systemName = "arrowshape.turn.up.left", onClick = { quote = text }),
                            GlasmioCascadingMenuItem(if (pinned) "Unpin" else "Pin", systemName = "pin", onClick = { pinned = !pinned }),
                        ),
                        reactions = reactions, selectedReaction = stamp,
                        onReaction = { stamp = if (stamp == it.id) null else it.id; open = false },
                    ) { show ->
                        GlasmioMessageBubble(
                            outgoing,
                            modifier = Modifier.combinedClickable(onClick = show, onLongClick = show),
                        ) { Text(text) }
                    }
                    if (stamp != null || pinned) {
                        val icon = reactions.firstOrNull { it.id == stamp }?.emoji.orEmpty()
                        Text(
                            (if (pinned) "Pinned " else "") + icon,
                            modifier = Modifier.padding(4.dp).background(
                                LocalGlassColors.current.secondaryContent.copy(alpha = .12f), ContinuousRoundedRectangle(12.dp),
                            ).padding(horizontal = 8.dp, vertical = 3.dp),
                            style = IosTypography.caption1,
                        )
                    }
                }
            }
        }
    }
    GlasmioGroupedList {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            quote?.let {
                Text("Replying to “$it”", style = IosTypography.footnote, color = LocalGlassColors.current.secondaryContent)
                LiquidButton("Cancel reply", { quote = null })
            }
            GlasmioTextField(
                reply, { reply = it }, placeholder = "New message",
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "New message" },
            )
            LiquidButton(
                title = "Add to preview", enabled = reply.isNotBlank(), modifier = Modifier.fillMaxWidth(),
                style = ButtonStyle.Prominent,
                onClick = {
                    val line = quote?.let { "“$it”\n" }.orEmpty() + reply.trim()
                    drafts = ArrayList(drafts).apply { add(line) }
                    reply = ""
                    quote = null
                },
            )
        }
    }
}
