package dev.liquiddroid.launcher

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun Library(home: Home) {
    val host = home.host
    val requester = remember { FocusRequester() }
    val state = rememberLazyListState()
    val query = home.query.trim()
    val items = remember(host.apps, query) {
        host.apps.orEmpty().filter {
            it.name.contains(query, true) || it.info.componentName.packageName.contains(query, true)
        }.sortedBy { !it.name.startsWith(query, true) }
    }
    LaunchedEffect(query) { state.scrollToItem(0) }
    val covered = home.settings || home.controls > 0f || home.menu != null
    LaunchedEffect(home.focusSearch, home.pager.settledPage, covered) {
        if (!covered && home.focusSearch && home.pager.settledPage == home.library) {
            requester.requestFocus()
            home.focusSearch = false
        }
    }

    fun choose(app: App, bounds: Rect? = null) {
        val slot = home.pickSlot
        when {
            slot != null -> {
                home.place(app.id, slot)
                home.closeLibrary()
            }
            home.editing -> home.menu = app
            else -> host.launchApp(app, bounds)
        }
    }

    Column(Modifier.fillMaxSize().background(Slate.copy(if (home.style.solid || !home.style.glassFor(HomeSurface.Library)) 1f else .73f))
        .padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 610.dp).fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (home.pickSlot == null) "App Library" else "Choose an app", fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-.9).sp, color = Color.White,
                modifier = Modifier.weight(1f))
            GlassButton("Home settings", Glyph.Settings) { home.settings = true }
            GlassButton("Control Center", Glyph.Controls) { home.showControls(true) }
            GlassButton("Return home", Glyph.Close) { home.closeLibrary() }
        }
        Row(Modifier.widthIn(max = 610.dp).fillMaxWidth().glass(CircleShape, true)
            .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Symbol(Glyph.Search, 21.dp, Mist)
            BasicTextField(
                value = home.query, onValueChange = { home.query = it }, enabled = !covered,
                modifier = Modifier.weight(1f).heightIn(min = 54.dp).padding(horizontal = 10.dp)
                    .focusRequester(requester).semantics { contentDescription = "Search apps" },
                textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                cursorBrush = SolidColor(Accent), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { items.firstOrNull()?.let { choose(it) } }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (home.query.isEmpty()) Text("Search apps", color = Mist, fontSize = 17.sp)
                        field()
                    }
                }
            )
            if (home.query.isNotEmpty()) {
                Box(Modifier.size(48.dp).semantics { contentDescription = "Clear search" }
                    .press { home.query = "" }, Alignment.Center) { Symbol(Glyph.Close, 18.dp) }
            }
        }
        if (items.isEmpty()) Text("No matching apps", color = Mist, modifier = Modifier.padding(32.dp))
        Row(Modifier.widthIn(max = 610.dp).fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), state,
                contentPadding = PaddingValues(vertical = 12.dp)) {
                items(items, key = { it.id }) { app ->
                    val slot = home.layout.slotOf(app.id)
                    val bounds = remember { mutableStateOf<Rect?>(null) }
                    Row(Modifier.fillMaxWidth().combinedClickable(role = Role.Button, onClick = { choose(app, bounds.value) },
                        onLongClickLabel = "App options", onLongClick = { home.menu = app })
                        .padding(vertical = 7.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.onGloballyPositioned { bounds.value = it.boundsInRoot() }) {
                            AppIcon(app, 49.dp, host.icons)
                        }
                        Text(app.name, modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                            color = Color.White, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (home.pickSlot == null) {
                            Box(Modifier.size(48.dp).semantics { contentDescription = "Options for ${app.name}" }
                                .press { home.menu = app }, Alignment.Center) {
                                Symbol(if (slot == null) Glyph.Plus else Glyph.Edit, 18.dp, Mist)
                            }
                        }
                    }
                }
            }
            if (query.isEmpty() && items.size > 22) Alphabet(items, state)
        }
    }
}

@Composable
private fun Alphabet(apps: List<App>, list: LazyListState) {
    val entries = remember(apps) {
        apps.mapIndexed { index, app ->
            (app.name.firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#") to index
        }.distinctBy { it.first }
    }
    val haptic = LocalHapticFeedback.current
    val lineHeight = with(LocalDensity.current) { 16.sp.toDp() }
    var highlight by remember(entries) { mutableIntStateOf(-1) }
    if (entries.size < 2) return
    BoxWithConstraints(Modifier.width(48.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
        val capacity = (maxHeight / lineHeight).toInt()
        if (capacity < 4) return@BoxWithConstraints
        val count = minOf(capacity, entries.size)
        val height = minOf(maxHeight, lineHeight * count * 1.25f)
        Column(Modifier.width(48.dp).height(height)
            .semantics {
                contentDescription = "Jump to app initial"
                customActions = entries.map { (initial, index) ->
                    CustomAccessibilityAction(initial) { list.requestScrollToItem(index); true }
                }
            }
            .pointerInput(entries) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    var point = first
                    try {
                        while (point.pressed && !point.isConsumed) {
                            point.consume()
                            val index = (point.position.y / size.height * entries.size)
                                .toInt().coerceIn(entries.indices)
                            if (highlight != index) {
                                highlight = index
                                list.requestScrollToItem(entries[index].second)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            point = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        }
                    } finally { highlight = -1 }
                }
            }, verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally) {
            repeat(count) { row ->
                val index = row * (entries.size - 1) / (count - 1)
                Text(entries[index].first, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                    color = if (index == highlight) Accent else Mist, modifier = Modifier.clearAndSetSemantics {})
            }
        }
        if (highlight in entries.indices) {
            Box(Modifier.offset(x = (-55).dp).size(56.dp).background(Slate, CircleShape)
                .border(1.dp, Frost, CircleShape), Alignment.Center) {
                Text(entries[highlight].first, color = Color.White, fontSize = 24.sp)
            }
        }
    }
}

@Composable
internal fun AppMenu(home: Home, app: App) {
    val slot = home.layout.slotOf(app.id)
    val dock = home.layout.vacantDock()
    val fromLibrary = home.pager.currentPage == home.library
    fun pin(at: Int) {
        home.place(app.id, at)
        if (at >= 0 || fromLibrary) home.go(pageOf(at))
    }
    Dialog(onDismissRequest = { home.menu = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(22.dp).widthIn(max = 370.dp).fillMaxWidth()
            .background(Slate, RoundedCornerShape(32.dp)).border(1.dp, Frost, RoundedCornerShape(32.dp))
            .verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, 52.dp, home.host.icons, preview = true)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(app.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Text(when {
                        slot == null -> "Library only"
                        slot < 0 -> "Favorites"
                        else -> "Home · Page ${pageOf(slot) + 1}"
                    }, color = Mist, fontSize = 14.sp)
                }
                GlassButton("Close", Glyph.Close) { home.menu = null }
            }
            Spacer(Modifier.height(12.dp))
            if (app.followsHome) {
                val enabled = home.style.styling.full || app.installation in home.style.styling.selected
                Text(if (enabled) "Follows Home inside the app" else "Can follow Home inside the app",
                    color = Accent, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            MenuItem("Open", Glyph.Right) { home.menu = null; home.host.launchApp(app) }
            MenuItem("Move to a position", Glyph.Edit) { home.edit(app.id) }
            if (slot == null || slot < 0) {
                MenuItem(if (slot == null) "Add to Home" else "Move to Home", Glyph.Home) {
                    pin(home.layout.vacantHome())
                }
            }
            if (dock != null && (slot == null || slot >= 0)) {
                MenuItem("Move to Dock", Glyph.Plus) { pin(dock) }
            }
            if (slot != null) {
                MenuItem(if (slot < 0) "Remove from Dock" else "Remove from Home", Glyph.Minus) {
                    home.menu = null
                    home.moving = null
                    home.store.arrange(home.layout.unpin(app.id))
                }
            }
            val styling = home.style.styling
            if (!styling.full) {
                val glass = app.installation in styling.selected
                MenuItem(if (glass) "Use Android icon" else "Use glass icon", Glyph.Check) {
                    home.store.styleApps(styling.select(app.installation, !glass))
                    home.menu = null
                }
            }
            MenuItem("Notification settings", Glyph.Notifications) { home.menu = null; home.host.notifications(app) }
            MenuItem("App info", Glyph.Settings) { home.menu = null; home.host.details(app) }
        }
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
