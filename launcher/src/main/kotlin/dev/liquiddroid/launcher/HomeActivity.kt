package dev.liquiddroid.launcher

import android.app.ActivityOptions
import android.app.role.RoleManager
import androidx.compose.ui.geometry.Rect
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class HomeActivity : ComponentActivity() {
    private val launcher by lazy { getSystemService(LauncherApps::class.java) }
    private val roles by lazy { getSystemService(RoleManager::class.java) }
    private val sound by lazy { getSystemService(AudioManager::class.java) }
    internal val icons by lazy { IconCache((resources.displayMetrics.density * 80).roundToInt().coerceAtMost(256)) }
    internal val sessions by lazy {
        Sessions(this, labelFor = { name ->
            apps?.firstOrNull { it.info.componentName.packageName == name }?.name
        }, unavailable = ::note)
    }
    // A transition can compose multiple sensitive surfaces for one frame.
    // Never clear another surface's (or the system's) secure flag on disposal.
    private var secureUsers = 0
    private var addedSecure = false
    internal fun protectContent(enter: Boolean) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (enter) {
            if (secureUsers++ == 0) {
                addedSecure = window.attributes.flags and flag == 0
                if (addedSecure) window.addFlags(flag)
            }
        } else if (secureUsers > 0 && --secureUsers == 0 && addedSecure) {
            window.clearFlags(flag)
        }
    }

    internal val store by lazy { Store(this) }
    private var ready by mutableStateOf(false)
    internal var launch by mutableStateOf<AppLaunch?>(null)
        private set
    internal var apps by mutableStateOf<List<App>?>(null)
        private set
    internal var packs by mutableStateOf<List<PackInfo>?>(null)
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
    internal var fixedVolume by mutableStateOf(false)
        private set
    private var volumeGeneration = 0L
    private var brightnessGeneration = 0L
    private var volumeKnown = false
    private var refreshJob: Job? = null
    private val request = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshRole()
    }

    private fun refreshRole() {
        lifecycleScope.launch {
            isHome = withContext(Dispatchers.IO) { roles.isRoleHeld(RoleManager.ROLE_HOME) }
        }
    }

    private val packages = object : LauncherApps.Callback() {
        override fun onPackageAdded(name: String, user: UserHandle) = changed(user)
        override fun onPackageRemoved(name: String, user: UserHandle) {
            if (user != Process.myUserHandle()) return
            store.styleApps(store.style.styling.withoutPackage(name))
            store.configureAlerts(store.alertPolicy.forget(name))
            store.layout?.let { layout ->
                val removed = (layout.folders.keys + layout.folders.values.flatten())
                    .filter { it.substringBefore('/') == name }
                if (removed.isNotEmpty()) store.arrange(removed.fold(layout, Layout::unpin))
            }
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

    internal var interactive by mutableStateOf(false)
        private set
    internal var wake by mutableIntStateOf(0)
        private set
    private var sleeping = false
    private val display = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                sleeping = true
                interactive = false
            } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                checkDisplay()
            }
        }
    }

    private fun checkDisplay() {
        interactive = unlocked()
        if (!interactive) sleeping = true
        if (interactive && sleeping) {
            sleeping = false
            wake++
        }
    }

    override fun onPause() {
        interactive = false
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(display)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.content.ContextCompat.registerReceiver(this, display, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // Show the window before waiting for disk or system-server work.
        // Package callbacks are delivered on main only after Store is ready.
        // The static launch surface is cheap. Avoid composing an empty glass
        // scene just before the app catalog and dock arrive on a cold start.
        setContent {
            if (ready && (apps != null || error)) LiquidHome(this) else StartingHome()
        }
        lifecycleScope.launch {
            val effects = withContext(Dispatchers.IO) { SystemEffects(this@HomeActivity, store) }
            ready = true
            launch(Dispatchers.IO) {
                launcher.registerCallback(packages, Handler(Looper.getMainLooper()))
                try {
                    awaitCancellation()
                } finally {
                    launcher.unregisterCallback(packages)
                }
            }
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) refresh()
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { effects.observe() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePress++
    }

    override fun onResume() {
        super.onResume()
        checkDisplay()
        launch = launch?.copy(returning = true)
        refreshRole()
        if (ready) refresh()
    }

    internal fun finishLaunch(value: AppLaunch) {
        if (launch === value) launch = null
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
                val alerts = store.alertPolicy
                if (styling.selected.isNotEmpty() || styling.looks.isNotEmpty() || alerts.selected.isNotEmpty()) {
                    val installed = loaded.associate { it.packageName to it.installation }
                    store.styleApps(styling.reconcile(installed))
                    store.configureAlerts(alerts.reconcile(installed))
                }
                apps = loaded
            }
            // The installed pack scan must not delay showing the first page.
            packs = withContext(Dispatchers.IO) { installedPacks(packageManager) }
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
        val style = store.style
        val native = style.styling.icon(app.installation, style.finish) == IconTreatment.Android
        val bounds = icon?.takeIf { !it.isEmpty && !style.quiet && !native }?.let {
            android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
        }
        val options = bounds?.let {
            ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
        }
        try {
            launcher.startMainActivity(app.info.componentName, Process.myUserHandle(), bounds, options)
            if (bounds != null) launch = AppLaunch(app.id, bounds.exactCenterX(), bounds.exactCenterY())
        } catch (_: RuntimeException) {
            note("This app is unavailable")
            refresh()
        }
    }

    internal fun notifications(app: App) = send(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName),
        Settings.ACTION_SETTINGS
    )

    internal fun details(app: App) = send(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.info.componentName.packageName, null))
    )

    internal fun previewWallpaper(sky: Sky) {
        lifecycleScope.launch {
            val intent = withContext(Dispatchers.IO) { wallpaperChoice(this@HomeActivity, sky) }
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || store.style.sky != sky) return@launch
            if (intent == null) {
                note("Android can’t preview this wallpaper here")
                open(Tool.Wallpaper)
            } else send(intent, Intent.ACTION_SET_WALLPAPER)
        }
    }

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
            Tool.Files -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_FILES)
            Tool.Photos -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            Tool.Wallpaper -> Intent(Intent.ACTION_SET_WALLPAPER)
        }
        val fallback = when (tool) {
            Tool.Network, Tool.Wifi -> Settings.ACTION_WIRELESS_SETTINGS
            Tool.Sound -> Settings.ACTION_SOUND_SETTINGS
            Tool.Home -> Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
            Tool.Camera, Tool.Alarm, Tool.Calendar, Tool.Calculator, Tool.Files, Tool.Photos -> null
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

    // Observe while the panel is visible. An observer wake-up ignores the
    // changed URI. Only read the public brightness and music output levels.
    internal suspend fun observeLevels() {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val changes = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { signals.trySend(Unit) }
        }
        val routes = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { signals.trySend(Unit) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { signals.trySend(Unit) }
        }
        try {
            withContext(Dispatchers.IO) {
                runCatching { contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, changes) }
                runCatching { sound.registerAudioDeviceCallback(routes, Handler(Looper.getMainLooper())) }
            }
            signals.trySend(Unit)
            for (signal in signals) readSliders()
        } finally {
            signals.close()
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { contentResolver.unregisterContentObserver(changes) }
                runCatching { sound.unregisterAudioDeviceCallback(routes) }
            }
        }
    }

    // A brightness gesture must not discard the initial music volume or vice
    // versa. Only a newer edit to the same control invalidates its snapshot.
    internal suspend fun readSliders() {
        val volumeRevision = volumeGeneration
        val lightRevision = brightnessGeneration
        val (fixed, current, light) = withContext(Dispatchers.IO) {
            Triple(sound.isVolumeFixed, sound.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume,
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        }
        fixedVolume = fixed
        if (volumeRevision == volumeGeneration) {
            volume = current
            volumeKnown = true
        }
        if (lightRevision == brightnessGeneration && !overridesBrightness) brightness = light.coerceIn(.08f, 1f)
    }

    internal fun adjustVolume(value: Float) {
        if (!value.isFinite()) return
        val index = (maxVolume * value.coerceIn(0f, 1f)).roundToInt()
        if (volumeKnown && (volume * maxVolume).roundToInt() == index) return
        try {
            if (index != sound.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                sound.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
            }
            volume = sound.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            volumeGeneration++
            volumeKnown = true
        } catch (_: SecurityException) {
            note("Use the system volume panel")
        }
    }

    internal fun adjustLight(value: Float?) {
        brightnessGeneration++
        overridesBrightness = value != null
        window.attributes = window.attributes.apply {
            screenBrightness = value?.coerceIn(.08f, 1f) ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        if (value == null) lifecycleScope.launch { readSliders() } else brightness = value.coerceIn(.08f, 1f)
    }

    internal fun note(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
