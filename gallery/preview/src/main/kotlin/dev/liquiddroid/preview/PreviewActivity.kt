package dev.liquiddroid.preview

import android.content.Intent
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.runedroid.gallery.ComponentStage
import dev.runedroid.gallery.Section
import dev.runedroid.gallery.componentIds
import dev.runedroid.gallery.components
import dev.runedroid.gallery.nativeIds

class PreviewActivity : ComponentActivity() {
    private var selection by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        selection = if (savedInstanceState != null) {
            savedInstanceState.getString(SELECTION)?.takeIf(componentIds::contains)
        } else componentFor(intent)
        setContent {
            val id = selection
            val states = rememberSaveableStateHolder()
            BackHandler(enabled = id != null) { selection = null }
            LaunchedEffect(id) {
                window.insetsController?.apply {
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (id == null) show(WindowInsets.Type.systemBars()) else hide(WindowInsets.Type.systemBars())
                }
            }
            // A Rune surface owns the renderer until its AndroidView has been released.
            // Let Compose detach it before replacing it via a second external link.
            var displayed by remember { mutableStateOf(id) }
            LaunchedEffect(id) {
                if (displayed != id && displayed in nativeIds && id in nativeIds) {
                    displayed = null
                    repeat(2) { withFrameNanos { } }
                }
                displayed = id
            }
            val active = displayed
            when {
                id == null -> states.SaveableStateProvider("directory") {
                    ComponentDirectory { selection = it }
                }
                active != null && active == id -> states.SaveableStateProvider(active) {
                    ComponentStage(active, R.drawable.lagoon)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            setIntent(intent)
            selection = componentFor(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(SELECTION, selection)
        super.onSaveInstanceState(outState)
    }

    private fun componentFor(intent: Intent): String? =
        if (intent.action == Intent.ACTION_VIEW) componentFromLink(intent.dataString) else null

    private companion object {
        const val SELECTION = "component"
    }
}

@Composable
private fun ComponentDirectory(select: (String) -> Unit) {
    val groups = remember { components.groupBy { it.section } }
    LazyColumn(Modifier.fillMaxSize().background(Color(0xFFF2F2F7)).safeDrawingPadding().padding(horizontal = 18.dp)) {
        item {
            Text(
                stringResource(R.string.components), Modifier.padding(vertical = 16.dp).semantics { heading() },
                color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 32.sp,
            )
        }
        Section.entries.forEach { section ->
            item {
                Text(
                    section.title, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
                    color = Color(0xFF54545B), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            items(groups.getValue(section), key = { it.id }) { component ->
                Box(
                    Modifier.fillMaxWidth().background(Color.White)
                        .clickable(role = Role.Button) { select(component.id) }
                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(component.title, color = Color(0xFF16171C), fontSize = 17.sp)
                }
            }
        }
    }
}
