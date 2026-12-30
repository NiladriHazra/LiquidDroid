package dev.liquiddroid.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
internal fun HomeSearch(
    query: String, change: (String) -> Unit, title: String, modifier: Modifier,
    enabled: Boolean = true, requester: FocusRequester = remember { FocusRequester() }, submit: () -> Unit
) {
    PlainSearch(query, change, title, modifier, enabled, requester, submit)
}

@Composable
internal fun HomeGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = Frost, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(horizontal = 12.dp), content = content)
    }
}

@Composable
internal fun MenuItem(title: String, icon: Glyph, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).press(action).padding(horizontal = 5.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Symbol(icon, 22.dp, Accent)
        Text(title, color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(start = 14.dp))
    }
}

@Composable
internal fun AppOptions(visible: Boolean, title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (visible) Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(30.dp), color = Slate) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), content = content)
        }
    }
}

@Composable
internal fun HomeConfirmation(
    visible: Boolean, title: String, message: String, confirm: String, cancel: String,
    destructive: Boolean, close: () -> Unit, action: () -> Unit
) {
    if (visible) AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = action) { Text(confirm) } },
        dismissButton = { TextButton(onClick = close) { Text(cancel) } })
}

@Composable
internal fun GalleryToolbar(
    title: String, navigation: (@Composable () -> Unit)?, actions: @Composable RowScope.() -> Unit
) {
    PlainHeader(title, navigation, actions)
}

@Composable
internal fun PlanRow(
    title: String, detail: String, icon: Glyph, separator: Boolean = true, action: (() -> Unit)? = null
) {
    AppSelectionRow(Modifier.fillMaxWidth().heightIn(min = 54.dp)
        .then(if (action == null) Modifier else Modifier.press(action)),
        leading = { Symbol(icon, 22.dp, Accent) },
        title = { Text(title, color = Color.White) },
        detail = { Text(detail, color = Mist, style = MaterialTheme.typography.bodySmall) },
        trailing = { if (action != null) Symbol(Glyph.Right, 18.dp, Mist) })
}

@Composable
internal fun PlanField(request: String, change: (String) -> Unit, preview: () -> Unit) {
    OutlinedTextField(request, change, Modifier.fillMaxWidth(),
        label = { Text("What should change?") }, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { preview() }))
}

@Composable
internal fun PageScrubber(home: Home, modifier: Modifier) = PlainPageIndex(home, modifier)

@Composable
internal fun AppSelectionRow(
    modifier: Modifier, leading: @Composable () -> Unit,
    title: @Composable () -> Unit, detail: @Composable () -> Unit, trailing: @Composable () -> Unit
) {
    Row(modifier.padding(vertical = 8.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            title()
            detail()
        }
        trailing()
    }
}

@Composable
internal fun SymbolColor(style: Preferences, change: (Int?) -> Unit) {
    if (style.symbolTint != null) MenuItem("Use theme color", Glyph.Edit) { change(null) }
}

@Composable
internal fun HomeListPage(
    modifier: Modifier, state: LazyListState, padding: PaddingValues, content: LazyListScope.() -> Unit
) {
    LazyColumn(modifier, state = state, contentPadding = padding, content = content)
}
