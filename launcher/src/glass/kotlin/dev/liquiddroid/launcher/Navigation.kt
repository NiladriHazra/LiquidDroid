package dev.liquiddroid.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.input.ImeAction
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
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
