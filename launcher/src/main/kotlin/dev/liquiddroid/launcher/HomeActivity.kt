package dev.liquiddroid.launcher

import android.app.ActivityOptions
import android.app.role.RoleManager
import androidx.compose.ui.geometry.Rect
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class HomeActivity : ComponentActivity() {
    private val launcher by lazy { getSystemService(LauncherApps::class.java) }
    private val roles by lazy { getSystemService(RoleManager::class.java) }
    private val sound by lazy { getSystemService(AudioManager::class.java) }
    internal val icons by lazy { IconCache((resources.displayMetrics.density * 76).roundToInt().coerceAtMost(192)) }
    internal val sessions by lazy {
        Sessions(this, labelFor = { name ->
            apps?.firstOrNull { it.info.componentName.packageName == name }?.name
        }, unavailable = ::note)
    }
    internal val store by lazy { Store(this) }
    private val effects by lazy { SystemEffects(this, store) }
    internal var apps by mutableStateOf<List<App>?>(null)
        private set
    internal var error by mutableStateOf(false)
        private set
    internal var isHome by mutableStateOf(false)
        private set
    internal var homePress by mutableIntStateOf(0)
        private set
    internal var brightness by mutableFloatStateOf(.5f)
        private set
    internal var overridesBrightness by mutableStateOf(false)
        private set
    internal var volume by mutableFloatStateOf(0f)
        private set
    internal val fixedVolume get() = sound.isVolumeFixed
    private var refreshJob: Job? = null
    private val request = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isHome = roles.isRoleHeld(RoleManager.ROLE_HOME)
    }

    private val packages = object : LauncherApps.Callback() {
        override fun onPackageAdded(name: String, user: UserHandle) = changed(user)
        override fun onPackageRemoved(name: String, user: UserHandle) {
            if (user != Process.myUserHandle()) return
            store.styleApps(store.style.styling.withoutPackage(name))
            changed(user)
        }
        override fun onPackageChanged(name: String, user: UserHandle) = changed(user)
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed(user)
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = changed(user)
        private fun changed(user: UserHandle) {
            if (user != Process.myUserHandle()) return
            icons.clear()
            refresh(150)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        launcher.registerCallback(packages)
        setContent { LiquidHome(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePress++
    }

    override fun onStart() {
        super.onStart()
        effects.start()
    }

    override fun onStop() {
        effects.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        isHome = roles.isRoleHeld(RoleManager.ROLE_HOME)
        readSliders()
        refresh()
    }

    override fun onDestroy() {
        launcher.unregisterCallback(packages)
        super.onDestroy()
    }

    internal fun refresh(wait: Long = 0) {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            delay(wait)
            val seed = store.layout == null
            val (loaded, initial) = withContext(Dispatchers.IO) {
                runCatching {
                    val list = readApps(this@HomeActivity, launcher)
                    list to if (seed && list.isNotEmpty()) initialLayout(list, packageManager) else null
                }.getOrNull() ?: (null to null)
            }
            error = loaded == null
            if (initial != null && store.layout == null) store.arrange(initial)
            if (loaded != null) {
                val styling = store.style.styling
                if (styling.selected.isNotEmpty()) {
                    store.styleApps(styling.reconcile(loaded.associate { it.packageName to it.installation }))
                }
                apps = loaded
            }
        }
    }

    internal fun chooseHome() {
        if (!roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            open(Tool.Home)
            return
        }
        try {
            request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } catch (_: RuntimeException) {
            open(Tool.Home)
        }
    }

    internal fun launchApp(app: App, icon: Rect? = null) {
        val native = store.style.styling.icon(app.installation, store.style.finish) == IconTreatment.Android
        val bounds = icon?.takeIf { !it.isEmpty && !store.style.quiet && !native }?.let {
            android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
        }
        val options = bounds?.let {
            ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
        }
        try {
            launcher.startMainActivity(app.info.componentName, Process.myUserHandle(), bounds, options)
        } catch (_: RuntimeException) {
            note("This app is unavailable")
            refresh()
        }
    }

    internal fun details(app: App) = send(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.info.componentName.packageName, null))
    )

    internal fun open(tool: Tool) {
        val intent = when (tool) {
            Tool.Network -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            Tool.Wifi -> Intent(Settings.Panel.ACTION_WIFI)
            Tool.Bluetooth -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            Tool.Camera -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            Tool.Alarm -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            Tool.Battery -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            Tool.Display -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            Tool.Sound -> Intent(Settings.Panel.ACTION_VOLUME)
            Tool.Settings -> Intent(Settings.ACTION_SETTINGS)
            Tool.Calendar -> Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon()
                .appendPath("time").appendPath(System.currentTimeMillis().toString()).build())
            Tool.Calculator -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            Tool.Airplane -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            Tool.Accessibility -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            Tool.Location -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            Tool.Notifications -> Intent(if (android.os.Build.VERSION.SDK_INT >= 33)
                Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS else Settings.ACTION_SOUND_SETTINGS)
            Tool.Home -> Intent(Settings.ACTION_HOME_SETTINGS)
        }
        val fallback = when (tool) {
            Tool.Network, Tool.Wifi -> Settings.ACTION_WIRELESS_SETTINGS
            Tool.Sound -> Settings.ACTION_SOUND_SETTINGS
            Tool.Home -> Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
            Tool.Camera, Tool.Alarm, Tool.Calendar, Tool.Calculator -> null
            else -> Settings.ACTION_SETTINGS
        }
        send(intent, fallback)
    }

    internal fun send(intent: Intent, fallback: String? = null) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            if (fallback != null) send(Intent(fallback)) else note("No app can open this action")
        } catch (_: SecurityException) {
            note("This action is restricted on this device")
        }
    }

    private val maxVolume by lazy { sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    internal fun readSliders() {
        volume = sound.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        if (!overridesBrightness) {
            brightness = (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
                .coerceIn(.08f, 1f)
        }
    }

    internal fun adjustVolume(value: Float) {
        val index = (maxVolume * value).roundToInt()
        if ((volume * maxVolume).roundToInt() == index) return
        try {
            if (index != sound.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                sound.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
            }
            volume = sound.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
        } catch (_: SecurityException) {
            note("Use the system volume panel")
        }
    }

    internal fun adjustLight(value: Float?) {
        overridesBrightness = value != null
        window.attributes = window.attributes.apply {
            screenBrightness = value?.coerceIn(.08f, 1f) ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        if (value == null) readSliders() else brightness = value.coerceIn(.08f, 1f)
    }

    internal fun note(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
