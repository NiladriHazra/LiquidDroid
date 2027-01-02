package dev.liquiddroid.launcher

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

@Composable
internal fun LockEditor(home: Home, close: () -> Unit) {
    val store = home.store
    val host = home.host
    val context = host.applicationContext
    val session = rememberSaveable(saver = LockDraft.Saver) { LockDraft(store.lockStyle) }
    val scope = rememberCoroutineScope()
    val design = session.design
    val image = lockArtwork(home, design)
    val source = image.bitmap
    LaunchedEffect(session) {
        val inUse = session.imports.toSet() + listOfNotNull(
            session.original.photo, session.previous?.photo, session.design.photo
        )
        withContext(Dispatchers.IO) { cleanExpiredPhotos(context, inUse) }
    }
    fun finish(save: Boolean) = session.finish(save, store::saveLock, close)

    // Only a committed private copy should survive leaving the editor. A
    // configuration change recreates the same editing transaction.
    DisposableEffect(session) {
        onDispose {
            if (!host.isChangingConfigurations) {
                val discard = (session.imports + listOfNotNull(session.original.photo))
                    .filterNot { it == store.lockStyle.photo }
                if (discard.isNotEmpty()) host.lifecycleScope.launch(Dispatchers.IO) {
                    discard.forEach { removeLockPhoto(context, it) }
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val requested = session.picking
        session.picking = false
        if (uri != null && requested && !session.finished) {
            session.busy = true
            val id = newPhotoId()
            scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) { importLockPhoto(context, uri, id) }
                    if (loaded && !session.finished) {
                        session.imports += id
                        session.change { copy(art = LockArt.Photo, photo = id) }
                        session.part = null
                    } else if (!session.finished) {
                        host.note("Couldn’t open the photo. Choose another image.")
                    }
                } finally {
                    session.busy = false
                    if (id !in session.imports) withContext(NonCancellable + Dispatchers.IO) {
                        removeLockPhoto(context, id)
                    }
                }
            }
        }
    }
    fun pick() {
        if (!host.interactive || !host.unlocked() || session.busy || session.picking) return
        session.picking = true
        runCatching {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure {
            session.picking = false
            host.note("Android’s photo picker is unavailable")
        }
    }

    val crop = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        host.lifecycleScope.launch(Dispatchers.IO) { cleanLockExports(context) }
    }
    fun export() {
        if (!image.ready || source == null || session.design != design || session.busy || !session.wallpaper || !host.interactive || !host.unlocked()) return
        session.busy = true
        scope.launch {
            var opened = false
            try {
                val intent = withContext(Dispatchers.IO) {
                    runCatching { lockWallpaperIntent(context, source) }.getOrNull()
                }
                if (session.wallpaper && design == session.design && host.interactive && host.unlocked()) {
                    if (intent != null) opened = runCatching { crop.launch(intent) }.isSuccess
                    if (!opened) host.note("Android wallpaper preview is unavailable on this device")
                }
            } finally {
                session.busy = false
                if (!opened) withContext(NonCancellable + Dispatchers.IO) { cleanLockExports(context) }
            }
        }
    }

    BackHandler { session.back { finish(false) } }
    if (!host.interactive) {
        Box(Modifier.fillMaxSize().background(Slate))
        return
    }
    // Keep the editing scene under a pull-to-return. It must be available
    // on the first moving frame and retain scroll, draft and Undo. The
    // covering scene owns all input and accessibility until it has settled.
    val behind = if (session.preview) Modifier.focusProperties { canFocus = false }
        .clearAndSetSemantics {} else Modifier
    Box(Modifier.fillMaxSize()) {
        SceneSurface(home, design, source, Modifier.fillMaxSize().then(behind).blockBackground()
            .semantics { paneTitle = "Lock preview" }, original = session.wallpaper) {
            val handoff = if (session.wallpaper) Modifier.graphicsLayer { alpha = 0f }
                .focusProperties { canFocus = false }.clearAndSetSemantics {} else Modifier
            BoxWithConstraints(Modifier.fillMaxSize().then(handoff).safeDrawingPadding()) {
                val side = maxWidth > maxHeight && maxWidth >= 496.dp
                val sheetWidth = (maxWidth * .43f).coerceIn(256.dp, 374.dp)
                // Leave enough of the scene to continue editing the clock.
                // Compact windows show three complete rows before the fade.
                val limit = when {
                    side -> maxHeight
                    session.part == LockPart.Time && maxHeight in 520.dp..652.dp ->
                        minOf(270.dp, maxOf(216.dp, maxHeight - 304.dp))
                    else -> minOf(328.dp, maxHeight * .395f)
                }
                @Composable fun dock(modifier: Modifier) {
                    LockInspector(session, modifier, limit, ::pick,
                        stack = side && sheetWidth < 312.dp && maxHeight >= 202.dp,
                        onAndroid = { host.open(Tool.Wallpaper) },
                        onSecurity = { host.send(Intent(Settings.ACTION_SECURITY_SETTINGS), Settings.ACTION_SETTINGS) })
                }
                @Composable fun canvas(modifier: Modifier) {
                    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                        LockActions(session) { finish(it) }
                        if (image.unavailable) {
                            HomePane(Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(22.dp), onClick = ::pick) {
                                Text("Photo unavailable. Choose another", color = LocalContentColor.current,
                                    fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            // Very short split windows and a missing-photo banner can
                            // leave less room than the minimum touch targets need.
                            val slot = if (maxHeight >= 236.dp) Modifier.fillMaxSize() else {
                                val pan = rememberScrollState()
                                Modifier.fillMaxWidth().edgeCue(pan, horizontal = false)
                                    .verticalScroll(pan).height(236.dp)
                            }
                            GlanceScene(home, design, slot, preview = true, editor = session)
                        }
                        if (!side) dock(Modifier.widthIn(max = 515.dp).fillMaxWidth())
                    }
                }
                if (side) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        canvas(Modifier.weight(1f).fillMaxHeight())
                        dock(Modifier.width(sheetWidth))
                    }
                } else canvas(Modifier.fillMaxSize())
            }
            if (session.wallpaper) {
                Box(Modifier.matchParentSize().blockBackground().semantics { paneTitle = "Android wallpaper" }) {
                    WallpaperHandoff(session, image, ::export)
                }
            }
        }
        if (session.preview) {
            FullGlance(home, design, preview = true, source = source, bedside = session.bedside) {
                session.preview = false
                session.bedside = false
            }
        }
    }
}

@Composable
private fun LockActions(session: LockDraft, finish: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 670.dp).fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 5.dp)) {
        val symbols = maxWidth < 316.dp || LocalDensity.current.fontScale > 1.15f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            if (symbols) GlassButton("Cancel", Glyph.Close) { finish(false) }
            else Pill("Cancel") { finish(false) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (session.previous != null) GlassButton("Undo", Glyph.Undo, session::undo)
                GlassButton("Preview", Glyph.Expand) { session.preview = true }
            }
            if (session.busy) Box(Modifier.size(48.dp).semantics { contentDescription = "Preparing photo" },
                contentAlignment = Alignment.Center) { CatalogProgress() }
            else if (symbols) GlassButton("Done", Glyph.Check) { finish(true) }
            else Pill("Done", true) { finish(true) }
        }
    }
}

@Composable
private fun BoxScope.WallpaperHandoff(session: LockDraft, image: LockImage, export: () -> Unit) {
    HomePane(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 480.dp)
        .fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(32.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Android wallpaper", fontSize = 19.sp, color = LocalContentColor.current)
            Text("Android handles cropping. Choose Lock screen there if offered. " +
                "The clock and widgets stay in Home. Cancelling edits here won’t undo an Android change.",
                fontSize = 15.sp, color = LocalContentColor.current)
            when {
                image.unavailable -> Text("Photo unavailable. Choose another in Wallpaper.",
                    color = LocalContentColor.current)
                !image.ready || session.busy -> CatalogProgress()
                else -> Pill("Open Android preview", true, export)
            }
            Pill("Back to design") { session.wallpaper = false }
        }
    }
}
