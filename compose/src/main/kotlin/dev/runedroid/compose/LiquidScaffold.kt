package dev.runedroid.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.scaffold.GlasmioListPage
import io.github.neoruaa.glasmio.scaffold.GlasmioScaffold

/**
 * A page whose floating bars can sample the scrolling body. Pass the supplied
 * insets to [LiquidListPage] so rows scroll under the bars and stop clear of
 * them. Disable [edgeBlur] for opaque bars to avoid capturing the body.
 */
@Composable
public fun LiquidScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    containerColor: Color = LocalGlassColors.current.groupedBackground,
    edgeBlur: Boolean = true,
    content: @Composable (PaddingValues) -> Unit,
) {
    GlasmioScaffold(
        modifier = modifier,
        topBar = topBar,
        bottomBar = bottomBar,
        containerColor = containerColor,
        edgeBlur = edgeBlur,
        content = content,
    )
}

/** A bouncing lazy list with an interactive scroll indicator. */
@Composable
public fun LiquidListPage(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    GlasmioListPage(
        modifier = modifier,
        contentPadding = contentPadding,
        state = state,
        content = content,
    )
}
