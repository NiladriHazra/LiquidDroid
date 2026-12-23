package dev.liquiddroid.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationDefaults as DockDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioFloatingSearchButton as GlassFloatingSearchButton
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationBarStyle as glassNavigationBarStyle
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar as GlassNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBarStyle as GlassNavigationBarStyle
import io.github.neoruaa.glasmio.ui.GlasmioTabItem as GlassTabItem

/** Symbols supported by the dock's moving glass lens and the app's icon resolver. */
public typealias LiquidDockSymbol = SfSymbol

/** Keep [key] stable across localization, badge updates and selected icon changes. */
@Immutable
public data class LiquidDockItem<K : Any>(
    val key: K,
    val label: String,
    val symbol: LiquidDockSymbol,
    val contentDescription: String = label,
    val badge: GlassBadge? = null,
    val selectedSymbol: LiquidDockSymbol = symbol,
) {
    init {
        require(contentDescription.isNotBlank()) { "Each dock tab needs an accessible name." }
    }
}

/**
 * Place in [LiquidScaffold]'s bottomBar or align to the bottom of a [LiquidGlassHost].
 * Update [selectedKey] in [onSelected]. Selection feedback follows the accepted value.
 * [onReselect] can scroll an existing page to the top. Search is a separate action and
 * disappears when [onSearch] is null. Supply localized names for tabs and Search.
 *
 * For a collapsing dock, drive [compactProgress] from 0 (expanded) to 1 (compact)
 * and expand it again from [onExpand]. The default insets keep controls clear of
 * system navigation and cutouts. Pass WindowInsets(0) if the parent owns the insets.
 */
@Composable
public fun <K : Any> LiquidDock(
    items: List<LiquidDockItem<K>>,
    selectedKey: K,
    onSelected: (K) -> Unit,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    searchContentDescription: String = "Search",
    onReselect: ((K) -> Unit)? = null,
    compactProgress: State<Float> = remember { mutableFloatStateOf(0f) },
    onExpand: () -> Unit = {},
    windowInsets: WindowInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        .union(WindowInsets(bottom = DockDefaults.PortraitLayoutSideMargin)),
) {
    require(onSearch == null || searchContentDescription.isNotBlank()) { "Search needs an accessible name." }
    val snapshot = items.toList()
    val tabs = remember(snapshot, selectedKey) {
        require(snapshot.any { it.key == selectedKey }) { "The selected key must belong to the dock." }
        require(snapshot.distinctBy { it.key }.size == snapshot.size) { "Dock keys must be unique." }
        snapshot.map { tab ->
            GlassTabItem(
                key = tab.key, label = tab.label, contentDescription = tab.contentDescription,
                symbol = if (tab.key == selectedKey) tab.selectedSymbol else tab.symbol,
                badge = tab.badge,
            )
        }
    }

    GlassControl {
        val feedback by rememberUpdatedState(LocalHapticFeedback.current)
        val request by rememberUpdatedState(selectionFeedback(selectedKey, enabled = true))
        val select by rememberUpdatedState(onSelected)
        val reselect by rememberUpdatedState(onReselect)
        val search by rememberUpdatedState(onSearch)
        val expand by rememberUpdatedState(onExpand)
        // The lens retains gesture callbacks through rapid taps and theme changes.
        val changeTab = remember { { key: K -> request(key); select(key) } }
        val repeatTab = remember {
            { key: K ->
                reselect?.let {
                    feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    it(key)
                }
                Unit
            }
        }
        val expandTabs = remember {
            {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                expand()
            }
        }
        val openSearch = remember {
            {
                search?.let {
                    feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    it()
                }
                Unit
            }
        }

        val style = glassNavigationBarStyle()
        val margin = if (style == GlassNavigationBarStyle.Horizontal) DockDefaults.HorizontalLayoutSideMargin
            else DockDefaults.PortraitLayoutSideMargin
        Box(modifier.fillMaxWidth().windowInsetsPadding(windowInsets), contentAlignment = Alignment.BottomCenter) {
            BottomNavigationContact(
                backdrop = LocalGlassBackdrop.current,
                modifier = Modifier.widthIn(max = 620.dp).padding(horizontal = margin),
            ) {
                GlassNavigationBar(
                    items = tabs, selectedKey = selectedKey, onSelected = changeTab, onReselect = repeatTab,
                    onExpand = expandTabs, compactProgress = compactProgress, compactSize = CompactBottomControlSize,
                    modifier = Modifier.weight(1f).selectableGroup(), style = style,
                    equalHorizontalTabs = true,
                )
                if (onSearch != null) {
                    Spacer(Modifier.width(8.dp))
                    GlassFloatingSearchButton(
                        compactProgress = compactProgress,
                        onClick = openSearch,
                        contentDescription = searchContentDescription,
                        modifier = Modifier.size(style.surfaceHeight).clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = searchContentDescription
                            onClick { openSearch(); true }
                        },
                    )
                }
            }
        }
    }
}
