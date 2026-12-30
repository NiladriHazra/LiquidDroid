package dev.liquiddroid.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.neoruaa.glasmio.ui.GlasmioColorWell
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioPageControl
import io.github.neoruaa.glasmio.ui.GlasmioPageControlBackgroundStyle
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar

@Composable
internal fun HomeSearch(
    query: String, change: (String) -> Unit, title: String, modifier: Modifier,
    enabled: Boolean = true, requester: FocusRequester = remember { FocusRequester() }, submit: () -> Unit
) {
    if (LocalSurface.current != null && !usesGlass()) {
        PlainSearch(query, change, title, modifier, enabled, requester, submit)
        return
    }
    val focus = LocalFocusManager.current
    var editing by remember(enabled) { mutableStateOf(false) }
    // Retain the IME's selection and composing region while text changes. An
    // external reset, such as leaving the Library, also clears the old cursor.
    var value by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    LaunchedEffect(query) {
        if (value.text != query) value = TextFieldValue(query, TextRange(query.length))
    }
    GlasmioSearchBar(
        query = value,
        onQueryChange = { value = it; change(it.text) },
        active = editing, onActiveChange = { editing = it },
        onClose = {
            editing = false
            change("")
            focus.clearFocus()
        },
        placeholder = title, closeContentDescription = "Cancel search", clearLabel = "Clear search",
        modifier = modifier.semantics { contentDescription = title }, enabled = enabled,
        controlHeight = 50.dp, focusRequester = requester, onSearch = { submit() }
    )
}

@Composable
internal fun HomeGroup(content: @Composable ColumnScope.() -> Unit) {
    GlasmioGroupedList(content = content)
}

@Composable
internal fun MenuItem(title: String, icon: Glyph, action: () -> Unit) {
    GlasmioListRow(
        titleContent = { Text(title, color = Color.White, style = IosTypography.body) },
        modifier = Modifier.heightIn(min = 52.dp),
        leading = { Symbol(icon, 22.dp, Accent) }, onClick = action,
        showTopSeparator = false
    )
}

@Composable
internal fun AppOptions(visible: Boolean, title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    LiquidSheet(
        visible, close, title = title, fitContent = true,
        edgeAttachedInCompactHeight = true, sheetState = rememberLiquidSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().padding(LocalLiquidSheetContentPadding.current)
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
            content = content)
    }
}

@Composable
internal fun HomeConfirmation(
    visible: Boolean, title: String, message: String, confirm: String, cancel: String,
    destructive: Boolean, close: () -> Unit, action: () -> Unit
) {
    val accept = if (destructive) GlassAlertButton(confirm, action, GlassAlertRole.Destructive)
        else GlassAlertButton(confirm, action)
    LiquidAlert(visible, close, title,
        buttons = listOf(GlassAlertButton(cancel, close, GlassAlertRole.Cancel), accept), message = message)
}

@Composable
internal fun GalleryToolbar(
    title: String, navigation: (@Composable () -> Unit)?, actions: @Composable RowScope.() -> Unit
) {
    LiquidToolbar(title, Modifier.fillMaxWidth().semantics { heading() },
        navigation = navigation, actions = actions)
}

@Composable
internal fun PlanRow(
    title: String, detail: String, icon: Glyph, separator: Boolean = true, action: (() -> Unit)? = null
) {
    GlasmioListRow(title = title, subtitle = detail, leading = { Symbol(icon, 22.dp, Accent) },
        showTopSeparator = separator, onClick = action)
}

@Composable
internal fun PlanField(request: String, change: (String) -> Unit, preview: () -> Unit) {
    GlasmioGroupedList {
        GlasmioTextField(
            value = request, onValueChange = change, placeholder = "What should change?",
            modifier = Modifier.semantics { contentDescription = "What should change?" },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { preview() })
        )
    }
}

@Composable
internal fun PageScrubber(home: Home, modifier: Modifier) {
    if (!usesGlass()) {
        PlainPageIndex(home, modifier)
        return
    }
    val pager = home.pager
    val count = home.layout.pageCount
    GlasmioPageControl(
        numberOfPages = count,
        currentPage = pager.currentPage.coerceAtMost(count - 1),
        pageOffset = if (pager.currentPage < count) pager.currentPageOffsetFraction else 0f,
        onPageChange = { index -> home.go(index, instant = true) },
        backgroundStyle = GlasmioPageControlBackgroundStyle.Prominent,
        pageDescription = { number, total -> "Page $number of $total" },
        modifier = modifier
    )
}

@Composable
internal fun AppSelectionRow(
    modifier: Modifier, leading: @Composable () -> Unit,
    title: @Composable () -> Unit, detail: @Composable () -> Unit, trailing: @Composable () -> Unit
) {
    GlasmioListRow(
        titleContent = title, subtitleContent = detail,
        modifier = modifier, leading = leading, trailing = trailing
    )
}

// Same anchor, sheet and sample source contract as PickerExamples. The
// eyedropper only sees Home's in-memory wallpaper. Never sample the screen.
@Composable
internal fun SymbolColor(style: Preferences, change: (Int?) -> Unit) {
    val initial = style.symbolTint ?: style.theme.accent.toInt()
    var draft by rememberSaveable(initial) { mutableIntStateOf(initial) }
    var showing by rememberSaveable { mutableStateOf(false) }
    val label = "Symbol color"
    Spacer(Modifier.height(10.dp))
    GlasmioGroupedList {
        GlasmioListRow(title = label, showTopSeparator = false, trailing = {
            GlasmioColorWell(Color(draft), { showing = true }, "Choose symbol color", Modifier.size(48.dp))
        })
        if (style.symbolTint != null) {
            GlasmioListRow(title = "Use theme color", onClick = { change(null) }, showDisclosure = false)
        }
    }
    Text("Opacity blends the color with white.", color = Mist, style = IosTypography.footnote,
        modifier = Modifier.padding(top = 6.dp))
    LiquidColorPicker(
        visible = showing, color = Color(draft), title = label,
        onColorChange = { draft = it.toArgb() },
        onDismiss = {
            // The picker delivers its final sample before dismissal. Persist
            // once per edit, never on every frame of a spectrum drag.
            showing = false
            if (draft != initial) change(draft)
        },
        eyedropperSource = LocalWallpaperFrame.current?.image
    )
}

@Composable
internal fun <T> ChoiceMenu(
    title: String, items: List<Pair<T, String>>, current: T, select: (T) -> Unit
) {
    if (!usesGlass()) {
        PlainChoiceMenu(title, items, current, select)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val selected = items.first { it.first == current }.second
    LiquidMenu(
        expanded = expanded, onExpandedChange = { expanded = it }, itemCount = items.size,
        reserveCheckmarkSpace = true, modifier = Modifier.fillMaxWidth(),
        anchor = { open ->
            // Distinguish the action from the identically titled section.
            LiquidButton(onClick = open, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics {
                    contentDescription = "Choose " + title.replaceFirstChar { it.lowercase() }
                    stateDescription = selected
                }) {
                Text(selected, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                io.github.neoruaa.glasmio.icons.SfIcon("chevron.up.chevron.down", null, size = 15.dp)
            }
        }
    ) { layer, close ->
        items.forEach { (value, name) ->
            LiquidMenuItem(
                title = name, checked = value == current, backdrop = layer,
                onClick = { select(value); close() }
            )
        }
    }
}

@Composable
internal fun HomeListPage(
    modifier: Modifier, state: LazyListState, padding: PaddingValues, content: LazyListScope.() -> Unit
) {
    // Switching icon scope must not replace the lazy list, its action owners or
    // their scroll position. Only reduced motion opts out of gallery overscroll.
    if (!LocalStyle.current.quiet) {
        LiquidListPage(modifier, padding, state, content)
        return
    }
    LazyColumn(modifier, state = state, contentPadding = padding, content = content)
}
