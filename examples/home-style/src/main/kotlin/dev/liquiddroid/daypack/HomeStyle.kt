package dev.liquiddroid.daypack

import android.content.Context
import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val Authority = "dev.liquiddroid.launcher.appearance"

/** The provider derives the caller from Android. Never send a target package or user data. */
internal fun readHomeGlass(context: Context): Boolean? {
    val provider = context.packageManager.resolveContentProvider(Authority, 0) ?: return null
    if (provider.packageName != "dev.liquiddroid.launcher") return null
    return queryHomeGlass(context.contentResolver)
}

@Suppress("DEPRECATION") // Bundle.get lets us reject non-Boolean replies, including a string "false".
internal fun queryHomeGlass(resolver: ContentResolver): Boolean? {
    val result = resolver.call(Uri.parse("content://$Authority"), "isGlassEnabled", null, null)
    return result?.get("enabled") as? Boolean
}

/** Read once on each resume. A late result from before a pause cannot replace a newer choice. */
@Composable
internal fun followHomeStyle(
    defaultGlass: Boolean,
    read: (Context) -> Boolean? = ::readHomeGlass,
): Boolean {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var choice by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(app, read) {
        val update = scope.launch {
            choice = withContext(Dispatchers.IO) {
                try {
                    read(app)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: RuntimeException) {
                    // The provider can disappear, reject the caller or return a malformed bundle.
                    null
                }
            }
        }
        onPauseOrDispose { update.cancel() }
    }
    return choice ?: defaultGlass
}
