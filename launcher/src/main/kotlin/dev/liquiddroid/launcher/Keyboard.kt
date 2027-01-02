package dev.liquiddroid.launcher

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable

@Composable
internal fun KeyboardChoices(host: HomeActivity) {
    MenuItem("Choose keyboard", Glyph.Apps) {
        if (host.hasWindowFocus() && host.interactive && host.unlocked()) {
            host.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
    }
    MenuItem("Keyboard settings", Glyph.Settings) {
        host.send(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS), Settings.ACTION_SETTINGS)
    }
}
