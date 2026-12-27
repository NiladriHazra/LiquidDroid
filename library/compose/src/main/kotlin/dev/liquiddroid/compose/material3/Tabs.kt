package dev.liquiddroid.compose.material3

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LeadingIconTab as MaterialLeadingIconTab
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SegmentedButton as MaterialSegmentedButton
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.Tab as MaterialTab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassControl

/**
 * Import-compatible with Material's TabRow for its standard indicator. A glass lens slides to the
 * selected tab. Solid bar colors have no meaning here and are accepted without effect.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun TabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tabs: @Composable () -> Unit,
): Unit = GlassTabs(modifier, tabs)

/** Import-compatible with Material's PrimaryTabRow. See [TabRow]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun PrimaryTabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tabs: @Composable () -> Unit,
): Unit = GlassTabs(modifier, tabs)

/** Import-compatible with Material's SecondaryTabRow. See [TabRow]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun SecondaryTabRow(
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tabs: @Composable () -> Unit,
): Unit = GlassTabs(modifier, tabs)

@Composable
private fun GlassTabs(modifier: Modifier, tabs: @Composable () -> Unit) = GlassControl {
    val choices = rememberChoices()
    val height = if (choices.inOrder.any { it.tall }) 56.dp else 40.dp
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(height)) {
        CompositionLocalProvider(LocalChoices provides choices) { EqualColumns(Modifier.choiceRow(choices), content = tabs) }
        ChoiceLens(choices, height)
    }
}

/** Import-compatible with Material's Tab. In a row that stayed on Material it stays there too. */
@Composable
public fun Tab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    text: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    selectedContentColor: Color = LocalContentColor.current,
    unselectedContentColor: Color = selectedContentColor,
    interactionSource: MutableInteractionSource? = null,
) {
    val choices = LocalChoices.current
    if (choices == null) {
        MaterialTab(selected, onClick, modifier, enabled, text, icon, selectedContentColor, unselectedContentColor, interactionSource)
        return
    }
    val content: @Composable () -> Unit = {
        Tinted(selected) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                icon?.invoke()
                if (text != null) ProvideTextStyle(MaterialTheme.typography.labelLarge, text)
            }
        }
    }
    val choice = rememberChoice(choices, selected, enabled, onClick, tall = icon != null && text != null, content = content)
    Box(Modifier.choicePlace(choice).then(modifier).choiceTarget(choices, choice), contentAlignment = Alignment.Center) { content() }
}

/** Import-compatible with Material's LeadingIconTab. See [Tab]. */
@Composable
public fun LeadingIconTab(
    selected: Boolean,
    onClick: () -> Unit,
    text: @Composable () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selectedContentColor: Color = LocalContentColor.current,
    unselectedContentColor: Color = selectedContentColor,
    interactionSource: MutableInteractionSource? = null,
) {
    val choices = LocalChoices.current
    if (choices == null) {
        MaterialLeadingIconTab(selected, onClick, text, icon, modifier, enabled, selectedContentColor, unselectedContentColor, interactionSource)
        return
    }
    val content: @Composable () -> Unit = {
        Tinted(selected) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                ProvideTextStyle(MaterialTheme.typography.labelLarge, text)
            }
        }
    }
    val choice = rememberChoice(choices, selected, enabled, onClick, content = content)
    Box(Modifier.choicePlace(choice).then(modifier).choiceTarget(choices, choice), contentAlignment = Alignment.Center) { content() }
}

/** Import-compatible with Material's SingleChoiceSegmentedButtonRow. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun SingleChoiceSegmentedButtonRow(
    modifier: Modifier = Modifier,
    space: Dp = 0.dp,
    content: @Composable SingleChoiceSegmentedButtonRowScope.() -> Unit,
): Unit = GlassControl {
    val choices = rememberChoices()
    Box(modifier.fillMaxWidth().height(40.dp)) {
        CompositionLocalProvider(LocalChoices provides choices) {
            Row(Modifier.fillMaxWidth().choiceRow(choices)) {
                val scope = remember(this) { SegmentScope(this) }
                scope.content()
            }
        }
        ChoiceLens(choices, 40.dp)
    }
}

private class SegmentScope(row: RowScope) : SingleChoiceSegmentedButtonRowScope, RowScope by row

/**
 * Import-compatible with Material's single-choice SegmentedButton. The lens marks the selection, so
 * a check mark appears only when the app passes its own [icon].
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun SingleChoiceSegmentedButtonRowScope.SegmentedButton(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SegmentedButtonColors? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    icon: @Composable () -> Unit = {},
    label: @Composable () -> Unit,
) {
    val choices = LocalChoices.current
    if (choices == null) {
        val palette = colors ?: SegmentedButtonDefaults.colors()
        val edge = when {
            enabled -> if (selected) palette.activeBorderColor else palette.inactiveBorderColor
            else -> if (selected) palette.disabledActiveBorderColor else palette.disabledInactiveBorderColor
        }
        MaterialSegmentedButton(
            selected, onClick, shape, modifier, enabled, palette, border ?: SegmentedButtonDefaults.borderStroke(edge),
            contentPadding ?: SegmentedButtonDefaults.ContentPadding, interactionSource, icon, label,
        )
        return
    }
    val content: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            ProvideTextStyle(MaterialTheme.typography.labelLarge, label)
        }
    }
    val choice = rememberChoice(choices, selected, enabled, onClick, content = content)
    Box(Modifier.choicePlace(choice).then(modifier).weight(1f).fillMaxHeight().choiceTarget(choices, choice, Role.RadioButton), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Tinted(selected: Boolean, content: @Composable () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current
    CompositionLocalProvider(LocalContentColor provides tint, content = content)
}
