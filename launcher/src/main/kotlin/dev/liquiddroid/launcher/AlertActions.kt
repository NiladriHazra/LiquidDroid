package dev.liquiddroid.launcher

import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** A reply stays in one unsaved input view owned by one notification
 * revision. The only operation that reads its value is an explicit Send. */
@Composable
internal fun AlertActions(
    host: HomeActivity, alert: Alert, source: String,
    open: () -> Unit, dismiss: () -> Unit, reply: (String) -> Boolean
) {
    var writing by remember(alert) { mutableStateOf(false) }
    var dispatched by remember(alert) { mutableStateOf(false) }
    if (!writing) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (alert.openable) Pill("Open", action = open)
            if (alert.reply && !dispatched) Pill("Reply") { writing = true }
            if (alert.clearable) Pill("Dismiss", action = dismiss)
        }
        return
    }
    BackHandler { writing = false }
    val input = remember(alert) {
        EditText(host).apply {
            hint = "Reply to $source"
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(1000))
            maxLines = 4
            setTextColor(Color.White.toArgb())
            setHintTextColor(Mist.toArgb())
        }
    }
    DisposableEffect(input) { onDispose { input.text.clear() } }
    AndroidView(factory = { input }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Cancel") { writing = false }
        Pill("Send", true) {
            if (!dispatched) {
                val text = input.text.toString()
                if (text.isBlank()) host.note("Enter a reply")
                else {
                    dispatched = reply(text)
                    writing = false
                }
            }
        }
    }
}

@Composable
internal fun SecureSurface(host: HomeActivity) {
    DisposableEffect(host) {
        host.protectContent(true)
        onDispose { host.protectContent(false) }
    }
}
