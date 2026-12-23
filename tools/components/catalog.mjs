// Page IDs double as preview keys and deep links. Samples are Kotlin function bodies.
const base = section => `library/${section}/src/main/kotlin/dev/liquiddroid/${section}`
const source = (name, section = 'compose') => `${base(section)}/${name}.kt`
const sceneSource = source('LiquidScene', 'liquid')

function page(group) {
  return (id, name, file, symbols, summary, interaction, code, params, related, keywords = []) => ({
    id, name, group, summary, interaction, symbols, code,
    source: file.endsWith('.kt') ? file : source(file),
    params: params.map(([name, type, description]) => ({name, type, description})),
    related: related.split(' '), keywords,
  })
}

const foundation = page('Foundations')
const control = page('Controls')
const picker = page('Pickers')
const navigation = page('Navigation')
const overlay = page('Overlays')
const native = page('Native')
const modifier = ['modifier', 'Modifier', 'Apply the size, placement and accessibility of this element.']
const enabled = ['enabled', 'Boolean', 'Set to false to keep the current value visible and block changes.']
const settings = ['settings', 'GlassSettings', 'Choose the appearance, diffusion, refraction and haptic policy.']
const interval = ['minuteInterval', 'Int', 'Choose a step from 1 to 30 minutes that divides 60 evenly.']
const locale = ['locale', 'Locale', 'Override the language and formatting conventions inherited from Compose.']
const finish = ['onValueChangeFinished', '(() -> Unit)?', 'Commit expensive work once the gesture ends.']
const floatChange = ['onValueChange', '(Float) -> Unit', 'Store the new level as the thumb moves.']
const closeRequest = ['onDismissRequest', '() -> Unit', 'Update your visibility state when dismissal is requested.']
const sceneId = ['id', 'Int', 'Give this element a stable positive ID unique across the scene.']

// Native controls each need a single screen surface. Use a distinct scene per example.
function scene(body, state = '', keys = '') {
  const rows = body.split('\n').map(row => row ? '        ' + row : '').join('\n')
  const remember = keys ? `remember(${keys})` : 'remember'
  return (state ? state + '\n' : '') +
    `val scene = ${remember} {\n    liquidScene("Studio") {\n` + rows +
    '\n    }\n}\nLiquidDroid(scene, Modifier.fillMaxSize())'
}

export const components = [

  foundation('app', 'App host', 'LiquidDroidApp', ['LiquidDroidApp'],
    'Give every screen a shared glass appearance and touch policy while keeping your existing Material theme.',
    'Change the switch to update the whole subtree. A screen can still supply its own live backdrop.',
    `var dark by remember { mutableStateOf(false) }
val appearance = if (dark) GlassAppearance.Dark else GlassAppearance.Light
LiquidDroidApp(settings = GlassSettings(appearance)) {
    LiquidSwitch(dark, { dark = it })
}`, [
      settings,
      ['strongHaptics', 'Boolean', 'Request stronger system touch feedback. Add android.permission.VIBRATE for this mode.'],
      ['preserveMaterialTheme', 'Boolean', 'Keep existing Material colors, shapes and typography by default.'],
      ['content', '@Composable () -> Unit', 'Place your navigation graph or feature here.'],
    ], 'theme host material', ['design system', 'global settings', 'haptic feedback']),

  foundation('theme', 'Glass theme', 'LiquidGlass', ['LiquidGlassTheme', 'rememberLiquidTouchFeedback'],
    'Set the glass palette, text family and accessibility preferences for part of a screen.',
    'Turn down transparency for a denser surface while keeping text and touch targets in place.',
    `val touch = rememberLiquidTouchFeedback(strong = false)
CompositionLocalProvider(
    androidx.compose.ui.platform.LocalHapticFeedback provides touch,
) {
    LiquidGlassTheme(GlassSettings(reducedTransparency = true)) {
        LiquidGlassHost(Color(0xFFB8CDED)) {
            LiquidPane(Modifier.padding(16.dp)) { Text("Reading mode") }
        }
    }
}`, [
      settings,
      ['font', 'FontFamily', 'Override the inherited family for glass controls in this subtree.'],
      ['content', '@Composable () -> Unit', 'Supply the hosts and controls that share this theme.'],
    ], 'app host pane', ['dark mode', 'contrast', 'reduce transparency', 'typography', 'vibration']),

  foundation('host', 'Glass host', 'LiquidGlass', ['LiquidGlassHost'],
    'Draw your existing Compose screen behind controls that sample its live pixels.',
    'Place moving content in the backdrop slot. Foreground labels stay sharp as the image behind them changes.',
    `LiquidGlassHost(
    modifier = Modifier.fillMaxSize(),
    backdrop = {
        val sky = listOf(Color(0xFF87CCFF), Color(0xFFFBDFBE))
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(sky)))
    },
) {
    LiquidPane(Modifier.align(Alignment.Center).size(200.dp, 96.dp)) {
        Text("Sunset")
    }
}`, [
      ['backdrop', '@Composable BoxScope.() -> Unit', 'Draw the source once. Keep glass controls outside this slot.'],
      ['background', 'Color', 'Use the solid-color overload when the source is uniform.'],
      settings,
      ['content', '@Composable BoxScope.() -> Unit', 'Place the glass foreground above the captured content.'],
    ], 'pane wallpaper wallpaper-layer portable', ['blur', 'live backdrop', 'refraction', 'background']),

  foundation('pane', 'Glass pane', 'LiquidGlass', ['LiquidPane', 'SceneBuilder.surface'],
    'Put a shaped glass surface around text, artwork or a control group.',
    'Tap the pane to pin a note. Omit the action when the pane is only a visual container.',
    `var pinned by remember { mutableStateOf(false) }
LiquidPane(
    modifier = Modifier.size(212.dp, 108.dp),
    recipe = GlassRecipe.RegularLarge,
    onClick = { pinned = !pinned },
) {
    Text(if (pinned) "Pinned" else "Pin this note")
}`, [
      ['recipe', 'GlassRecipe', 'Pick RegularSmall, RegularMedium, RegularLarge or Clear.'],
      ['shape', 'Shape', 'Set the outline used to crop the material.'],
      ['onClick', '(() -> Unit)?', 'Handle a tap if the whole surface acts as a control.'],
      ['onLongClick', '(() -> Unit)?', 'Offer a secondary action on a sustained press.'],
      ['content', '@Composable BoxScope.() -> Unit', 'Draw the foreground above the optical layer.'],
    ], 'host button wallpaper', ['card', 'surface', 'clear', 'regular', 'lens']),

  foundation('wallpaper', 'Wallpaper host', 'LiquidWallpaperHost', ['LiquidWallpaperHost'],
    'Use one photo as the shared backdrop for several moving controls.',
    'The photo is cropped to fill the host. Replace the image to refresh the source. Use a live host for video or scrolling content.',
    `val photo = ImageBitmap.imageResource(R.drawable.lagoon)
LiquidWallpaperHost(photo, Modifier.fillMaxSize()) {
    LiquidPane(Modifier.align(Alignment.Center).size(192.dp, 88.dp)) {
        Text("At the coast")
    }
}`, [
      ['image', 'ImageBitmap', 'Pass a decoded photo. The starter includes the lagoon drawable.'],
      ['alignment', 'Alignment', 'Choose the focal point when the photo is cropped.'],
      ['content', '@Composable BoxScope.() -> Unit', 'Add glass elements that sample the same photo.'],
    ], 'wallpaper-layer host pane', ['image', 'photo', 'static backdrop']),

  foundation('wallpaper-layer', 'Wallpaper layer', 'LiquidWallpaperHost', ['LiquidWallpaperLayer'],
    'Record one custom background drawing and reuse it beneath your overlays.',
    'Keep the drawing in one layer. A change to that source refreshes the recording. Independent moving layers belong in a live host.',
    `LiquidGlassTheme {
    LiquidWallpaperLayer(
        modifier = Modifier.fillMaxSize(),
        wallpaper = {
            val colors = listOf(Color(0xFFFAD8A5), Color(0xFFAEAEED))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors)))
        },
    ) { _ ->
        LiquidPane(Modifier.align(Alignment.Center).size(156.dp, 76.dp)) {
            Text("Twilight")
        }
    }
}`, [
      ['wallpaper', '@Composable BoxScope.() -> Unit', 'Draw a single static source, such as a gradient or artwork.'],
      ['overlay', '@Composable BoxScope.(LayerBackdrop) -> Unit', 'Draw the foreground. Descendant glass controls inherit the recorded layer.'],
      modifier,
    ], 'wallpaper host theme', ['static layer', 'shared image', 'cache']),

  foundation('portable', 'Android 8 backdrop', source('RuneBackdrop', 'portable'),
    ['rememberRuneBackdrop', 'runeSource', 'runeGlass'],
    'Apply a bounded glass modifier with the separate portable module for Android 8 and newer.',
    'Android 8–11 draw the opaque fallback. Android 12 adds live blur. Android 13 and newer can also apply the lens shader.',
    `val backdrop = rememberRuneBackdrop()
Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxSize().runeSource(backdrop).background(Color(0xFF87B8FB)))
    Text(
        "Downloads",
        Modifier.runeGlass(
            backdrop, RoundedCornerShape(24.dp),
            tint = Color.White.copy(alpha = 0.3f),
            fallback = Color(0xFFE5EAF4),
        ).padding(20.dp),
    )
}`, [
      ['backdrop', 'RuneBackdrop?', 'Share a source between sibling layers. Null always uses the fallback.'],
      ['shape', 'Shape', 'Supply the clip outline of the foreground.'],
      ['tint', 'Color', 'Blend a translucent color over the captured image.'],
      ['fallback', 'Color', 'Choose an opaque color with enough contrast for the label.'],
      ['blur', 'Dp', 'Set the blur radius for supported devices. The default is 18 dp.'],
    ], 'host pane wallpaper', ['API 26', 'compatibility', 'Android 12', 'fallback', 'runeGlass']),

  control('button', 'Button', 'LiquidGlass', ['LiquidButton', 'SceneBuilder.button'],
    'Use a text label or a custom row for the main action in a form, sheet or toolbar.',
    'Press to feel the control lift. Release inside to commit. Show a loading state while the action is running.',
    `var saved by remember { mutableStateOf(false) }
LiquidButton(
    title = if (saved) "Saved" else "Save draft",
    onClick = { saved = true },
    style = ButtonStyle.Prominent,
    enabled = !saved,
)`, [
      ['title', 'String', 'Use a short action label. The other overload accepts a custom row.'],
      ['onClick', '() -> Unit', 'Run the action when the press completes.'],
      ['style', 'ButtonStyle', 'Choose Regular, Prominent or Destructive for the action.'],
      ['size', 'GlassButtonSize', 'Use Small, Medium or Large to match nearby controls.'],
      ['loading', 'Boolean', 'Show progress while waiting for a response.'],
      enabled,
    ], 'icon-button pane material', ['press', 'save', 'loading', 'destructive', 'primary']),

  control('icon', 'Icon', 'LiquidIcons', ['LiquidIcon', 'GlassSymbol'],
    'Draw a named symbol or an ImageVector that belongs to your app.',
    'An icon alone has no tap action. Use an icon button when it should respond to a press.',
    `Row(verticalAlignment = Alignment.CenterVertically) {
    LiquidIcon(GlassSymbol.Heart, contentDescription = null)
    Text("Favorites", Modifier.padding(start = 8.dp))
}`, [
      ['symbol', 'GlassSymbol', 'Use a preset, a named symbol or GlassSymbol.Vector with your vector.'],
      ['contentDescription', 'String?', 'Describe a standalone icon. Pass null when the adjacent label already explains it.'],
      ['size', 'Dp', 'Set the drawing size independently of its container.'],
      ['tint', 'Color', 'Override the color supplied by the surrounding theme.'],
    ], 'icon-button badge toolbar', ['symbol', 'glyph', 'vector', 'image']),

  control('icon-button', 'Icon button', 'LiquidIcons', ['LiquidIconButton', 'SceneBuilder.iconButton'],
    'Give a compact action its own press target and accessible name.',
    'Tap the heart to save a track. Both the symbol and its spoken action change with the saved state.',
    `var liked by remember { mutableStateOf(false) }
LiquidIconButton(
    symbol = if (liked) GlassSymbol.HeartFilled else GlassSymbol.Heart,
    contentDescription = if (liked) "Remove from favorites" else "Add to favorites",
    onClick = { liked = !liked },
)`, [
      ['symbol', 'GlassSymbol', 'Choose the visible icon. A second overload accepts custom content.'],
      ['contentDescription', 'String', 'Name the next action for screen readers.'],
      ['size', 'Dp', 'Set the button diameter. The default is 48 dp.'],
      ['iconSize', 'Dp', 'Adjust the glyph inside the target. The default is 22 dp.'],
      ['onLongClick', '(() -> Unit)?', 'Provide an optional secondary gesture.'],
      ['onClick', '() -> Unit', 'Perform the action when activated.'],
    ], 'button icon badge', ['heart', 'favorite', 'long press', 'shortcut']),

  control('badge', 'Badged icon', 'LiquidToolbar', ['LiquidBadgedIcon', 'GlassBadge', 'SceneBuilder.badge'],
    'Attach a status dot, a count or short text to an icon without moving the icon.',
    'Hide the badge by passing null after the user reads the update. The badge can announce its meaning to TalkBack.',
    `var unread by remember { mutableStateOf(true) }
LiquidIconButton(onClick = { unread = false }) {
    LiquidBadgedIcon(
        GlassSymbol.Named("bell"),
        contentDescription = "Notifications",
        badge = if (unread) GlassBadge.indicatorBadge("New activity") else null,
    )
}`, [
      ['symbol', 'GlassSymbol', 'Choose the icon that carries the badge.'],
      ['contentDescription', 'String', 'Identify the underlying destination or action.'],
      ['badge', 'GlassBadge?', 'Supply the status and its accessible description. Pass null to hide it.'],
    ], 'icon icon-button dock', ['dot', 'notification', 'counter', 'unread']),

  control('switch', 'Switch', 'LiquidGlass', ['LiquidSwitch', 'SceneBuilder.toggle'],
    'Change a setting that takes effect immediately.',
    'Tap the track or drag the thumb. Keep the value in your screen state so the control follows accepted changes.',
    `var enabled by remember { mutableStateOf(true) }
Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Spatial audio", Modifier.padding(end = 12.dp))
    LiquidSwitch(enabled, { enabled = it })
}`, [
      ['checked', 'Boolean', 'Pass the current on or off value.'],
      ['onCheckedChange', '(Boolean) -> Unit', 'Accept or reject a requested state change.'],
      enabled,
    ], 'segments button material', ['toggle', 'boolean', 'settings', 'on off']),

  control('slider', 'Slider', 'LiquidGlass', ['LiquidSlider', 'SceneBuilder.slider', 'SceneBuilder.steppedSlider'],
    'Adjust a numeric value on a track with a movable glass thumb.',
    'Drag for continuous updates. Use the finished callback to save a setting once after the gesture.',
    `var amount by remember { mutableFloatStateOf(65f) }
Column {
    Text("Brightness " + amount.toInt() + "%")
    LiquidSlider(
        value = amount,
        onValueChange = { amount = it },
        valueRange = 0f..100f,
        modifier = Modifier.fillMaxWidth(),
    )
}`, [
      ['value', 'Float', 'Keep the thumb within the current range.'],
      floatChange,
      ['valueRange', 'ClosedFloatingPointRange<Float>', 'Set the minimum and maximum. The default is 0 through 1.'],
      ['track', 'GlassTrack?', 'Supply optional tick marks and enabled limits.'],
      ['isContinuous', 'Boolean', 'Choose whether the value updates throughout the drag.'],
      finish,
    ], 'adaptive-slider volume-slider stepper', ['track', 'range', 'brightness', 'thumb', 'scrub']),

  control('adaptive-slider', 'Adaptive slider', 'LiquidControls', ['LiquidAdaptiveSlider', 'SceneBuilder.adaptiveSlider'],
    'Display a normalized value with labels at the start, middle and end of the track.',
    'Drag between three stops or turn off discrete mode to choose any level. A null value represents an indeterminate level.',
    `var level by remember { mutableFloatStateOf(0.5f) }
LiquidAdaptiveSlider(
    value = level,
    onValueChange = { level = it },
    discrete = true,
    showLabels = true,
    labels = listOf("Soft", "Auto", "Strong"),
)`, [
      ['value', 'Float?', 'Pass a level from 0 to 1, or null for an indeterminate state.'],
      floatChange,
      ['discrete', 'Boolean', 'Restrict changes to 0, 0.5 and 1.'],
      ['showLabels', 'Boolean', 'Display the captions alongside the track.'],
      ['labels', 'List<String>', 'Provide three captions in increasing order.'],
      finish,
    ], 'slider segments volume-slider', ['discrete', 'levels', 'stops', 'caption']),

  control('volume-slider', 'Volume slider', 'LiquidControls', ['LiquidVolumeSlider'],
    'Adjust an audio level with a dedicated volume track.',
    'Drag from silence to full level. Connect the value to your own player to change audio output.',
    `var volume by remember { mutableFloatStateOf(0.38f) }
LiquidVolumeSlider(
    value = volume,
    onValueChange = { volume = it },
    modifier = Modifier.fillMaxWidth(),
)`, [
      ['value', 'Float', 'Supply the current volume from 0 to 1.'],
      floatChange, enabled, finish,
    ], 'slider adaptive-slider switch', ['audio', 'sound', 'player', 'mute']),

  control('stepper', 'Stepper', 'LiquidControls', ['LiquidStepper', 'SceneBuilder.stepper'],
    'Nudge a quantity up or down by a fixed amount.',
    'Tap for one step. Hold to repeat. Keep the range bounded or enable wrapping to cycle through it.',
    `var copies by remember { mutableIntStateOf(2) }
Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Copies " + copies, Modifier.padding(end = 12.dp))
    LiquidStepper(copies, { copies = it }, range = 1..12)
}`, [
      ['value', 'Int', 'Display the current number next to the control.'],
      ['onValueChange', '(Int) -> Unit', 'Store the next number.'],
      ['range', 'IntRange', 'Set the inclusive lower and upper bounds.'],
      ['step', 'Int', 'Set a positive amount to add or subtract with each press.'],
      ['wraps', 'Boolean', 'Continue at the other end when a bound is reached.'],
      ['autorepeat', 'Boolean', 'Allow a sustained press to repeat.'],
    ], 'slider wheel select', ['plus', 'minus', 'increment', 'decrement', 'quantity']),

  control('segments', 'Segments', 'LiquidControls', ['LiquidSegments', 'SceneBuilder.segments', 'SceneBuilder.tabRow'],
    'Switch between a few related views or filters with a sliding selection.',
    'Tap or drag across the labels. Keep each key independent of its translated label so the same choice stays selected.',
    `var filter by remember { mutableIntStateOf(0) }
LiquidSegments(
    items = listOf(0 to "Day", 1 to "Week", 2 to "Month"),
    selected = filter,
    onSelected = { filter = it },
    modifier = Modifier.fillMaxWidth(),
)`, [
      ['items', 'List<Pair<T, String>>', 'Pair each stable key with a readable label.'],
      ['selected', 'T?', 'Supply the current key. Null hides the indicator.'],
      ['onSelected', '(T) -> Unit', 'Store the selected key.'],
      ['disabledItems', 'Set<T>', 'Keep unavailable choices visible while preventing selection.'],
      ['onReselect', '((T) -> Unit)?', 'Handle a tap on the active segment.'],
    ], 'select dock adaptive-slider', ['segmented control', 'tabs', 'filters', 'selection']),

  control('material', 'Material adapters', 'material3/Buttons',
    ['Button', 'FilledTonalButton', 'OutlinedButton', 'TextButton', 'ElevatedButton',
      'IconButton', 'FilledIconButton', 'OutlinedIconButton', 'FilledTonalIconButton', 'Switch', 'Slider'],
    'Adopt glass in an existing Material 3 screen while keeping its state and event handlers.',
    'Start with a supported call. Custom colors, shapes and interaction sources need a manual review before changing imports.',
    `var checked by remember { mutableStateOf(false) }
Column {
    dev.liquiddroid.compose.material3.Switch(checked, { checked = it })
    dev.liquiddroid.compose.material3.Button(
        onClick = { checked = false },
        enabled = checked,
    ) { Text("Reset") }
}`, [
      ['onClick', '() -> Unit', 'Keep the original action on compatible button calls.'],
      ['onCheckedChange', '((Boolean) -> Unit)?', 'Pass null when a surrounding row owns switch interaction.'],
      ['steps', 'Int', 'Set intermediate stops on the slider adapter. Use 0 for a continuous range.'],
      enabled,
    ], 'app button switch slider', ['migration', 'Material 3', 'drop in', 'adapter', 'existing app']),

  picker('select', 'Select', 'LiquidPickers', ['LiquidSelect', 'SceneBuilder.picker'],
    'Show a single current choice in a compact pop-up control.',
    'Open the list and choose an option. Store the underlying value so labels can change with the language.',
    `val sizes = listOf("Small", "Medium", "Large")
var size by remember { mutableStateOf(sizes[1]) }
LiquidSelect(
    selected = size,
    items = sizes,
    onSelected = { size = it },
    label = { it },
)`, [
      ['selected', 'T', 'Supply one of the available choices.'],
      ['items', 'List<T>', 'List the options in display order.'],
      ['onSelected', '(T) -> Unit', 'Receive the chosen value.'],
      ['label', '@Composable (T) -> String', 'Return a human-readable name for each option.'],
      enabled,
    ], 'segments wheel menu', ['pop-up', 'dropdown', 'choice', 'option']),

  picker('calendar', 'Calendar', 'LiquidCalendar', ['LiquidCalendar', 'SceneBuilder.calendar'],
    'Choose days on a month grid with optional bounds, multi-date highlights and custom decorations.',
    'Browse to another month without changing the selected day. Tap a valid date to commit it.',
    `val today = remember { LocalDate.now() }
var day by remember { mutableStateOf(today) }
LiquidCalendar(
    date = day,
    onDateChange = { day = it },
    minimumDate = today,
    maximumDate = today.plusMonths(3),
)`, [
      ['date', 'LocalDate', 'Set the currently selected calendar day.'],
      ['onDateChange', '(LocalDate) -> Unit', 'Update the selection when a day is chosen.'],
      ['minimumDate', 'LocalDate?', 'Set the earliest selectable day, including that date.'],
      ['maximumDate', 'LocalDate?', 'Set the latest selectable day, including that date.'],
      ['visibleMonth', 'YearMonth?', 'Control the viewed month separately from the selected day.'],
      ['onVisibleMonthChange', '((YearMonth) -> Unit)?', 'Keep a separate month title or data source in sync.'],
      ['selectedDates', 'Set<LocalDate>?', 'Highlight a set of days. Your handler owns additions and removals.'],
    ], 'date month-year date-time', ['month grid', 'schedule', 'multi-select', 'day']),

  picker('month-year', 'Month and year', 'LiquidCalendar', ['LiquidMonthYearPicker'],
    'Choose a billing period or report month without asking the user for a day.',
    'Spin the month and year independently. Their order follows the locale and both bounds are inclusive.',
    `val start = remember { YearMonth.now() }
var month by remember { mutableStateOf(start) }
LiquidMonthYearPicker(
    month = month,
    onMonthChange = { month = it },
    minimumMonth = start.minusMonths(11),
    maximumMonth = start,
)`, [
      ['month', 'YearMonth', 'Supply the selected month and year.'],
      ['onMonthChange', '(YearMonth) -> Unit', 'Store a new reporting period.'],
      ['minimumMonth', 'YearMonth?', 'Set the earliest available month.'],
      ['maximumMonth', 'YearMonth?', 'Set the latest available month.'],
      locale,
    ], 'calendar date wheel', ['month picker', 'expiry', 'year wheel', 'billing']),

  picker('date', 'Date picker', 'LiquidPickers', ['LiquidDatePicker', 'SceneBuilder.dateWheel'],
    'Select a local date from a compact field, inline calendar or set of wheels.',
    'Tap the compact date to open its picker. Date values stay in the local calendar with no time zone conversion.',
    `var departure by remember { mutableStateOf(LocalDate.now()) }
LiquidDatePicker(
    date = departure,
    onDateChange = { departure = it },
    style = GlassDatePickerStyle.Compact,
)`, [
      ['date', 'LocalDate', 'Set the displayed day.'],
      ['onDateChange', '(LocalDate) -> Unit', 'Receive a calendar date without a time component.'],
      ['style', 'GlassDatePickerStyle', 'Choose Automatic, Compact, Inline or Wheels.'],
      ['minimumDate', 'LocalDate?', 'Block earlier dates.'],
      ['maximumDate', 'LocalDate?', 'Block later dates.'],
      locale,
    ], 'calendar date-time month-year', ['birthday', 'day', 'compact date', 'date wheel']),

  picker('time', 'Time picker', 'LiquidPickers', ['LiquidTimePicker', 'SceneBuilder.timePicker'],
    'Set a time of day with the device’s preferred clock format.',
    'Roll hours and minutes to choose a time within one day. The example limits appointments to quarter-hour slots.',
    `var start by remember { mutableStateOf(LocalTime.of(9, 30)) }
LiquidTimePicker(
    time = start,
    onTimeChange = { start = it },
    minuteInterval = 15,
    minimumTime = LocalTime.of(8, 0),
    maximumTime = LocalTime.of(18, 0),
    style = GlassDatePickerStyle.Wheels,
)`, [
      ['time', 'LocalTime', 'Supply the current clock reading.'],
      ['onTimeChange', '(LocalTime) -> Unit', 'Store an accepted time.'],
      interval,
      ['is24Hour', 'Boolean', 'Override the device setting for 12-hour or 24-hour display.'],
      ['minimumTime', 'LocalTime?', 'Set the earliest available time on this day.'],
      ['maximumTime', 'LocalTime?', 'Set the latest available time on this day.'],
    ], 'date-time timer countdown', ['clock', 'AM PM', 'minutes', 'appointment']),

  picker('date-time', 'Date and time', 'LiquidPickers', ['LiquidDateTimePicker'],
    'Keep a calendar date and a clock reading in one local appointment value.',
    'Change days and the available times follow the new date. Apply a time zone in your app when saving an instant.',
    `val first = remember { LocalDate.now().atTime(9, 0) }
var meeting by remember { mutableStateOf(first) }
LiquidDateTimePicker(
    dateTime = meeting,
    onDateTimeChange = { meeting = it },
    minimumDateTime = first,
    minuteInterval = 10,
    style = GlassDatePickerStyle.Inline,
)`, [
      ['dateTime', 'LocalDateTime', 'Keep the day and time together without a time zone.'],
      ['onDateTimeChange', '(LocalDateTime) -> Unit', 'Receive both parts in a single update.'],
      ['style', 'GlassDatePickerStyle', 'Use Inline to show the calendar and clock together.'],
      ['minimumDateTime', 'LocalDateTime?', 'Set the first valid appointment.'],
      ['maximumDateTime', 'LocalDateTime?', 'Set the last valid appointment.'],
      interval,
    ], 'date time calendar', ['datetime', 'booking', 'event', 'appointment']),

  picker('timer', 'Timer', 'LiquidTimerPicker', ['LiquidTimerPicker'],
    'Set an interval with independent wheels for hours, minutes and seconds.',
    'Spin seconds past the end without carrying into minutes. The picker sets a duration. Your application starts and stops the timer.',
    `var length by remember { mutableStateOf(Duration.ofSeconds(90)) }
LiquidTimerPicker(
    duration = length,
    onDurationChange = { length = it },
)`, [
      ['duration', 'Duration', 'Use a java.time.Duration. Display values are clamped between zero and 23 hours, 59 minutes, 59 seconds.'],
      ['onDurationChange', '(Duration) -> Unit', 'Store the new length with second precision.'],
      enabled,
    ], 'countdown time wheel', ['duration', 'seconds', 'interval', 'stopwatch']),

  picker('countdown', 'Countdown', 'LiquidPickers', ['LiquidCountdownPicker'],
    'Pick a duration in hours and minutes for a sleep timer or focus session.',
    'Use minute steps to shorten the wheel. Start the countdown separately once the user confirms the duration.',
    `var length by remember { mutableStateOf(Duration.ofMinutes(25)) }
LiquidCountdownPicker(
    duration = length,
    onDurationChange = { length = it },
    minuteInterval = 5,
)`, [
      ['duration', 'Duration', 'Use a java.time.Duration from zero through 23 hours and 59 minutes.'],
      ['onDurationChange', '(Duration) -> Unit', 'Save the chosen hour and minute combination.'],
      interval, locale, enabled,
    ], 'timer time wheel', ['focus', 'hours', 'minutes', 'duration']),

  picker('wheel', 'Wheel picker', 'LiquidPickers', ['LiquidWheelPicker', 'GlassWheelColumn'],
    'Build one or more scrolling columns from your own labels.',
    'Fling a column and let it settle on a row. The callback identifies both the column and its selected row.',
    `var row by remember { mutableIntStateOf(1) }
val size = GlassWheelColumn(
    labels = listOf("Small", "Medium", "Large"),
    selectedRow = row,
    contentDescription = "Cup size",
)
LiquidWheelPicker(
    components = listOf(size),
    onSelectedRowChange = { _, next -> row = next },
    visibleRowCount = 5,
)`, [
      ['components', 'List<GlassWheelColumn>', 'Supply labels, selection and an accessible name for each column.'],
      ['onSelectedRowChange', '(Int, Int) -> Unit', 'Update the indicated column with the new zero-based row.'],
      ['visibleRowCount', 'Int', 'Use a positive odd number so one row sits at the center.'],
      ['rowHeight', 'Dp', 'Give each row a consistent height.'],
      enabled,
    ], 'select timer month-year', ['spinning', 'picker view', 'column', 'detent']),

  picker('color-well', 'Color well', 'LiquidPickers', ['LiquidColorWell', 'SceneBuilder.colorWell'],
    'Show a small swatch that opens its own color picker.',
    'Tap the swatch to edit its color. Each accepted edit updates the swatch immediately.',
    `var accent by remember { mutableStateOf(Color(0xFF4868E8)) }
LiquidColorWell(
    color = accent,
    onColorChange = { accent = it },
    title = "Calendar color",
)`, [
      ['color', 'Color', 'Set the current swatch.'],
      ['onColorChange', '(Color) -> Unit', 'Store each accepted edit.'],
      ['title', 'String', 'Name the picker and provide the default accessibility label.'],
      ['eyedropperSource', 'ImageBitmap?', 'Pass a bitmap when users should be able to sample an image.'],
      enabled,
    ], 'color icon-button sheet', ['swatch', 'palette', 'eyedropper']),

  picker('color', 'Color picker', 'LiquidPickers', ['LiquidColorPicker', 'SceneBuilder.colorPicker'],
    'Open a full color editor from your own button or settings row.',
    'Switch between swatches, spectrum and sliders. Keep the picker mounted and use visibility state to present or dismiss it.',
    `var open by remember { mutableStateOf(false) }
var accent by remember { mutableStateOf(Color(0xFF5775DF)) }
LiquidButton("Edit color", onClick = { open = true })
LiquidColorPicker(
    visible = open,
    color = accent,
    onColorChange = { accent = it },
    onDismiss = { open = false },
    title = "Accent color",
)`, [
      ['visible', 'Boolean', 'Control whether the editor is presented.'],
      ['color', 'Color', 'Provide the current Compose color.'],
      ['onColorChange', '(Color) -> Unit', 'Update the live preview while the user edits.'],
      ['onDismiss', '() -> Unit', 'Close the editor in your state owner.'],
      ['title', 'String', 'Identify the property being edited.'],
      ['eyedropperSource', 'ImageBitmap?', 'Choose the image from which colors can be sampled.'],
    ], 'color-well sheet slider', ['picker', 'swatches', 'RGB', 'spectrum', 'palette', 'eyedropper']),

  navigation('toolbar', 'Toolbar', 'LiquidToolbar', ['LiquidToolbar', 'SceneBuilder.actionGroup'],
    'Group a title, optional subtitle and actions above your content.',
    'Tap the trailing control to toggle a favorite. The action shares its glass backdrop with the rest of the bar.',
    `var liked by remember { mutableStateOf(false) }
LiquidToolbar(
    title = "Now playing",
    subtitle = "Coastline",
    actions = {
        LiquidIconButton(
            symbol = if (liked) GlassSymbol.HeartFilled else GlassSymbol.Heart,
            contentDescription = if (liked) "Unlike" else "Like",
            onClick = { liked = !liked },
        )
    },
)`, [
      ['title', 'String', 'Use the screen title or current context.'],
      ['subtitle', 'String?', 'Add a short supporting detail.'],
      ['navigation', '(@Composable () -> Unit)?', 'Place a back or close button on the leading edge.'],
      ['actions', '@Composable RowScope.() -> Unit', 'Group actions at the trailing edge.'],
    ], 'scaffold icon-button badge', ['top bar', 'navigation bar', 'title', 'header']),

  navigation('dock', 'Dock', 'LiquidDock',
    ['LiquidDock', 'LiquidDockItem', 'LiquidDockSymbol', 'SceneBuilder.navigationBar', 'SceneBuilder.navigationAccessory'],
    'Move between destinations with stable keys, a sliding glass lens and optional floating Search.',
    'Tap or drag across tabs. Search invokes an independent action and keeps the active tab selected. A repeated tap can scroll the current page to the top.',
    `val tabs = remember {
    listOf(
        LiquidDockItem(0, "Home", LiquidDockSymbol.House),
        LiquidDockItem(1, "Saved", LiquidDockSymbol.Star),
        LiquidDockItem(2, "Audio", LiquidDockSymbol.Waveform),
        LiquidDockItem(3, "Settings", LiquidDockSymbol.Gearshape),
    )
}
var selected by remember { mutableIntStateOf(0) }
var searching by remember { mutableStateOf(false) }
Box(Modifier.fillMaxSize()) {
    Text(if (searching) "Search" else tabs[selected].label)
    LiquidDock(
        items = tabs,
        selectedKey = selected,
        onSelected = { selected = it },
        onSearch = { searching = !searching },
        modifier = Modifier.align(Alignment.BottomCenter),
    )
}`, [
      ['items', 'List<LiquidDockItem<K>>', 'Give each destination a unique key and an accessible label.'],
      ['selectedKey', 'K', 'Choose a key that belongs to the visible destinations.'],
      ['onSelected', '(K) -> Unit', 'Accept the requested tab in your navigation state.'],
      ['onSearch', '(() -> Unit)?', 'Open your search flow. Omit this action to hide the floating button.'],
      ['onReselect', '((K) -> Unit)?', 'Respond to a tap on the current destination.'],
      ['compactProgress', 'State<Float>', 'Animate from 0 for full size to 1 for the compact control.'],
      ['onExpand', '() -> Unit', 'Return a collapsed dock to its expanded state.'],
      ['windowInsets', 'WindowInsets', 'Respect navigation and cutout areas. Pass zero insets if a parent already owns them.'],
    ], 'tab-host scaffold search', ['bottom bar', 'tab bar', 'floating search', 'navigation', 'tabs']),

  navigation('tab-host', 'Tab host', 'LiquidTabHost', ['LiquidTabHost'],
    'Keep a small set of tab screens in memory so each one can retain its own Compose state.',
    'Switch tabs while the fade is running. The newest page takes input. Use the active flag to pause work on hidden screens.',
    `val tabs = listOf(0 to "Library", 1 to "Saved")
var tab by remember { mutableIntStateOf(0) }
Column {
    LiquidSegments(tabs, tab, { tab = it })
    LiquidTabHost(tab, prepare = listOf(1)) { key, active ->
        var count by remember { mutableIntStateOf(0) }
        LiquidButton(
            title = tabs[key].second + " · " + count,
            onClick = { count++ },
            enabled = active,
        )
    }
}`, [
      ['selected', 'K', 'Keep the selected key in sync with your dock or segments.'],
      ['prepare', 'List<K>', 'Prepare cheap destinations during quiet time. Skip pages with expensive side effects.'],
      ['content', '@Composable (K, Boolean) -> Unit', 'Render by stable key. Use the active flag for input handlers or playback.'],
      modifier,
    ], 'dock segments list page-control', ['tabs', 'fade', 'screen state', 'navigation', 'preload']),

  navigation('scaffold', 'Scaffold', 'LiquidScaffold', ['LiquidScaffold'],
    'Lay out floating bars above a scrolling body with shared insets and edge blur.',
    'Scroll the list beneath the toolbar. Forward content padding to keep the first and last rows reachable.',
    `LiquidScaffold(
    topBar = { LiquidToolbar("Library") },
) { insets ->
    LiquidListPage(contentPadding = insets) {
        items(30) { index ->
            Text("Track " + (index + 1), Modifier.fillMaxWidth().padding(16.dp))
        }
    }
}`, [
      ['topBar', '@Composable () -> Unit', 'Place a toolbar above the body.'],
      ['bottomBar', '@Composable () -> Unit', 'Place a dock or action strip below it.'],
      ['edgeBlur', 'Boolean', 'Disable body capture when the bars are opaque.'],
      ['content', '@Composable (PaddingValues) -> Unit', 'Pass the measured insets into your scrolling content.'],
    ], 'toolbar dock list', ['layout', 'screen', 'insets', 'scroll edge']),

  navigation('list', 'List page', 'LiquidScaffold', ['LiquidListPage', 'SceneBuilder.group', 'SceneBuilder.row', 'SceneBuilder.section'],
    'Build a lazy list with a springy scroll boundary and an interactive indicator.',
    'Fling through rows or drag the indicator. Supply your own list state to coordinate a scroll-to-top action.',
    `LiquidListPage(
    contentPadding = PaddingValues(vertical = 12.dp),
) {
    items(40, key = { it }) { index ->
        Text(
            "Episode " + (index + 1),
            Modifier.fillMaxWidth().padding(16.dp),
        )
    }
}`, [
      ['contentPadding', 'PaddingValues', 'Reserve space for floating controls inside the scrollable list.'],
      ['state', 'LazyListState', 'Use a remembered state to read position and scroll programmatically.'],
      ['content', 'LazyListScope.() -> Unit', 'Add stable keyed items and headers.'],
    ], 'scaffold refresh swipe reorder', ['lazy list', 'scroll', 'rows', 'bouncing', 'indicator']),

  overlay('alert', 'Alert', 'LiquidPresentations', ['LiquidAlert', 'GlassAlertButton', 'SceneBuilder.alert'],
    'Ask for a decision with a title, a short explanation and explicit actions.',
    'Each button owns its dismissal. Close the alert after accepting the result, or keep it open while an input needs attention.',
    `var open by remember { mutableStateOf(false) }
var saved by remember { mutableStateOf(false) }
val dismiss = { open = false }
LiquidButton(if (saved) "Saved" else "Save draft", onClick = { open = true })
LiquidAlert(
    visible = open,
    onDismissRequest = dismiss,
    title = "Save this draft?",
    buttons = listOf(
        GlassAlertButton("Cancel", dismiss, GlassAlertRole.Cancel),
        GlassAlertButton("Save", {
            saved = true
            dismiss()
        }),
    ),
)`, [
      ['visible', 'Boolean', 'Control the presentation from screen state.'],
      closeRequest,
      ['title', 'String', 'Ask one concise question.'],
      ['message', 'String?', 'Explain the effect of the action when needed.'],
      ['buttons', 'List<GlassAlertButton>', 'Supply labels, callbacks and roles for the choices.'],
    ], 'actions sheet menu', ['dialog', 'confirm', 'cancel', 'validation']),

  overlay('sheet', 'Sheet', 'LiquidPresentations', ['LiquidSheet', 'rememberLiquidSheetState', 'SceneBuilder.sheet'],
    'Present a focused task over the current page with a draggable sheet.',
    'Open at medium height, drag to expand and swipe down to close. Leave the composable mounted during dismissal.',
    `var open by remember { mutableStateOf(false) }
val sheet = rememberLiquidSheetState(skipPartiallyExpanded = false)
LiquidButton("Details", onClick = { open = true })
LiquidSheet(
    visible = open,
    onDismissRequest = { open = false },
    title = "Track details",
    sheetState = sheet,
) {
    Text("Coastline · 3 min", Modifier.padding(20.dp))
    LiquidButton("Done", onClick = { open = false })
}`, [
      ['visible', 'Boolean', 'Toggle sheet presentation without removing the component.'],
      closeRequest,
      ['sheetState', 'GlassSheetState', 'Enable a medium stop with rememberLiquidSheetState and skipPartiallyExpanded set to false.'],
      ['fitContent', 'Boolean', 'Size a short sheet to its content when you need one stop.'],
      ['content', '@Composable ColumnScope.() -> Unit', 'Add the task, controls and completion action.'],
    ], 'alert actions color', ['bottom sheet', 'modal', 'detent', 'grabber', 'swipe dismiss']),

  overlay('menu', 'Menu', 'LiquidPresentations', ['LiquidMenu', 'SceneBuilder.menu', 'SceneBuilder.actionMenu'],
    'Anchor a glass pop-up menu to an existing button.',
    'Open the menu, choose a sort order and close it with the supplied callback. Count action rows separately from separators.',
    `var open by remember { mutableStateOf(false) }
var order by remember { mutableStateOf("Newest") }
val choices = listOf("Newest", "Oldest")
LiquidMenu(
    expanded = open,
    onExpandedChange = { open = it },
    itemCount = choices.size,
    reserveCheckmarkSpace = true,
    anchor = { show -> LiquidButton(order, onClick = show) },
) { layer, close ->
    for (choice in choices) {
        LiquidMenuItem(choice, {
            order = choice
            close()
        }, backdrop = layer, checked = order == choice)
    }
}`, [
      ['expanded', 'Boolean', 'Keep the menu open state in your screen.'],
      ['onExpandedChange', '(Boolean) -> Unit', 'Receive requests to open or close.'],
      ['itemCount', 'Int', 'Count the visible action rows.'],
      ['separatorCount', 'Int', 'Count dividers separately so the menu can measure its height.'],
      ['anchor', '@Composable (() -> Unit) -> Unit', 'Connect your trigger to the supplied open function.'],
      ['content', '@Composable ColumnScope.(GlassMenuLayer, () -> Unit) -> Unit', 'Pass the menu layer to each action and close after selection.'],
    ], 'menu-item menu-separator select popover', ['context menu', 'popup', 'dropdown', 'sorting']),

  overlay('menu-item', 'Menu item', 'LiquidPresentations', ['LiquidMenuItem'],
    'Add an action, toggle or checked choice to a glass menu.',
    'Use a nullable check state to distinguish an ordinary command from a selectable option. Pass the popup’s own layer to the row.',
    `var open by remember { mutableStateOf(false) }
var pinned by remember { mutableStateOf(false) }
LiquidMenu(
    expanded = open,
    onExpandedChange = { open = it },
    itemCount = 1,
    reserveCheckmarkSpace = true,
    anchor = { show -> LiquidButton("Options", onClick = show) },
) { layer, close ->
    LiquidMenuItem(
        title = "Pin to top",
        checked = pinned,
        backdrop = layer,
        onClick = {
            pinned = !pinned
            close()
        },
    )
}`, [
      ['title', 'String', 'Describe the command or preference.'],
      ['onClick', '() -> Unit', 'Perform the action, then call the menu’s close function.'],
      ['backdrop', 'GlassMenuLayer', 'Use the layer supplied by LiquidMenu.'],
      ['checked', 'Boolean?', 'Show a selection state or pass null for a command.'],
      ['destructive', 'Boolean', 'Mark an action with destructive consequences.'],
      enabled,
    ], 'menu menu-separator switch', ['checkmark', 'command', 'option']),

  overlay('menu-separator', 'Menu separator', 'LiquidPresentations', ['LiquidMenuSeparator'],
    'Separate groups of actions within a menu.',
    'The divider has no tap action. Include it in the menu’s separator count so the last row stays in reach.',
    `var open by remember { mutableStateOf(false) }
var filter by remember { mutableStateOf("All tracks") }
LiquidMenu(
    expanded = open,
    onExpandedChange = { open = it },
    itemCount = 2,
    separatorCount = 1,
    anchor = { show -> LiquidButton(filter, onClick = show) },
) { layer, close ->
    LiquidMenuItem("Favorites", {
        filter = "Favorites"
        close()
    }, layer)
    LiquidMenuSeparator()
    LiquidMenuItem("Clear filter", {
        filter = "All tracks"
        close()
    }, layer)
}`, [
      modifier,
    ], 'menu menu-item', ['divider', 'group', 'section']),

  native('native', 'Native scene', source('LiquidDroid', 'liquid'),
    ['LiquidDroid', 'liquidScene', 'LiquidView', 'LiquidScene', 'SceneBuilder', 'galleryScene',
      'rememberSystemReducedTransparency', 'SceneBuilder.text'],
    'Give an entire screen to the Rune renderer. Kotlin supplies the model and receives events from native controls.',
    'Keep one active surface and stable positive IDs. Rebuild the scene when its model changes. The renderer owns gesture state between revisions.',
    `var online by remember { mutableStateOf(true) }
val reduced = rememberSystemReducedTransparency()
val scene = remember(online, reduced) {
    liquidScene(
        title = "Listening",
        background = GlassBackground.Lagoon,
        quality = GlassQuality.Automatic,
        reduceTransparency = reduced,
    ) {
        text(1, "Playback", role = TextRole.Headline)
        toggle(2, "Stream over Wi-Fi", online) { online = it }
    }
}
LiquidDroid(scene, Modifier.fillMaxSize())`, [
      ['scene', 'LiquidScene?', 'Build your screen with liquidScene. A null scene opens the built-in gallery.'],
      ['onFirstFrame', '(() -> Unit)?', 'Remove a loading placeholder after the first native frame.'],
      ['onRenderError', '((String) -> Unit)?', 'Show a fallback if the renderer cannot present the screen.'],
      ['quality', 'GlassQuality', 'Choose the policy in liquidScene. Automatic adapts to render cost.'],
      ['reduceMotion', 'Boolean', 'Pass your motion preference into the scene builder.'],
    ], 'app host editor progress', ['Rust', 'Rune', 'wgpu', 'GPU', 'full screen', 'SurfaceView', 'GlassBackdrop']),

  native('editor', 'Text editor', sceneSource,
    ['SceneBuilder.editor', 'SceneBuilder.field', 'SceneBuilder.magnifiedText', 'SelectionLabels'],
    'Edit a note in a native scene with text selection actions.',
    'Tap into the text to edit it. Keep the latest value in Kotlin and preserve the control ID as the note changes.',
    scene(`editor(1, "Notes", note) { note = it }`,
      `var note by remember { mutableStateOf("Remember the bridge") }`, 'note'), [
      sceneId,
      ['title', 'String', 'Describe the field to users and accessibility services.'],
      ['text', 'String', 'Supply the current text.'],
      ['labels', 'SelectionLabels', 'Localize Select All, Cut, Copy and Paste actions.'],
      ['onEdit', '(String) -> Unit', 'Store each revision of the text.'],
    ], 'native search message', ['text field', 'input', 'magnifier', 'selection', 'keyboard']),

  native('swipe', 'Swipe actions', sceneSource, ['SceneBuilder.swipeRow', 'SwipeAction'],
    'Reveal contextual commands from either edge of a list row.',
    'Swipe to expose an action or tap the row itself. Leading and trailing directions mirror in right-to-left layouts.',
    scene(`swipeRow(
    1, "Coastline",
    subtitle = if (pinned) "Pinned" else "Unpinned",
    leading = SwipeAction(if (pinned) "Unpin" else "Pin") {
        pinned = !pinned
    },
    onClick = { pinned = !pinned },
)`, 'var pinned by remember { mutableStateOf(false) }', 'pinned'), [
      sceneId,
      ['leading', 'SwipeAction?', 'Assign a command to the leading side.'],
      ['trailing', 'SwipeAction?', 'Assign a command to the trailing side. Include at least one action.'],
      ['onClick', '() -> Unit', 'Handle a regular tap on the row.'],
    ], 'list reorder actions', ['gesture', 'row', 'leading', 'trailing', 'pin']),

  native('reorder', 'Reorderable list', sceneSource, ['SceneBuilder.reorderableList', 'ReorderItem'],
    'Let people rearrange a short playlist, queue or group of settings.',
    'Drag an item to a new position. The callback reports the original index and the final insertion index.',
    scene(`reorderableList(1, "Play next", tracks) { from, to ->
    val next = tracks.toMutableList()
    next.add(to, next.removeAt(from))
    tracks = next
}`, `var tracks by remember {
    mutableStateOf(listOf(
        ReorderItem(1, "Morning"),
        ReorderItem(2, "Coastline"),
        ReorderItem(3, "Dusk"),
    ))
}`, 'tracks'), [
      sceneId,
      ['title', 'String', 'Name the collection.'],
      ['rows', 'List<ReorderItem>', 'Supply 1 to 127 rows with unique positive keys that stay with each item.'],
      ['onMove', '(Int, Int) -> Unit', 'Remove the original item before inserting at the destination.'],
    ], 'list swipe native', ['drag and drop', 'sorting', 'playlist', 'move']),

  native('progress', 'Progress and activity', sceneSource, ['SceneBuilder.progress', 'SceneBuilder.activity'],
    'Show how much work is complete, or display ongoing activity when the total is unknown.',
    'Use the sample slider to change the completed fraction. A circular indicator and a horizontal bar can share the same value.',
    scene(`progress(1, "Downloading", fraction)
progress(2, "Cover artwork", fraction, circular = true)
activity(3, "Finding devices")
slider(4, "Completed", fraction) { fraction = it }`,
      'var fraction by remember { mutableFloatStateOf(0.6f) }', 'fraction'), [
      sceneId,
      ['title', 'String', 'Name the task being measured.'],
      ['value', 'Float', 'Use a fraction from 0 to 1 for determinate progress.'],
      ['circular', 'Boolean', 'Switch between the horizontal and circular presentation.'],
    ], 'refresh slider native', ['loading', 'spinner', 'activity indicator', 'progress bar']),

  native('refresh', 'Pull to refresh', sceneSource, ['SceneBuilder.pullToRefresh'],
    'Start a single refresh request when the user pulls from the top of a native screen.',
    'Keep the refreshing flag true while work is in flight. This example simulates a short update. Replace the delay with your data request.',
    scene(`pullToRefresh(1, "Refresh library", refreshing) { refreshing = true }
text(2, if (refreshing) "Updating library" else "Library is current")`,
      `var refreshing by remember { mutableStateOf(false) }
LaunchedEffect(refreshing) {
    if (refreshing) {
        kotlinx.coroutines.delay(800)
        refreshing = false
    }
}`, 'refreshing'), [
      sceneId,
      ['label', 'String', 'Describe the refresh action.'],
      ['refreshing', 'Boolean', 'Keep repeated pulls from starting overlapping requests.'],
      ['onRefresh', '() -> Unit', 'Start your data request and update the in-flight flag.'],
    ], 'progress list native', ['reload', 'pull down', 'sync']),

  native('message', 'Messages', sceneSource, ['SceneBuilder.message'],
    'Display incoming and outgoing chat bubbles with a separate open action for each message.',
    'Tap a bubble to inspect the message. Use the same ID when a message changes status.',
    scene(`message(1, "Ready to listen?", outgoing = false) { selected = 1 }
message(2, "Press play.", outgoing = true) { selected = 2 }
if (selected > 0) text(3, "Selected message " + selected)`,
      'var selected by remember { mutableIntStateOf(0) }', 'selected'), [
      sceneId,
      ['text', 'String', 'Provide the message body.'],
      ['outgoing', 'Boolean', 'Identify a message sent by the current user.'],
      ['onOpen', '() -> Unit', 'Choose what happens when the bubble is activated.'],
    ], 'editor swipe native', ['chat', 'bubble', 'conversation', 'incoming', 'outgoing']),

  native('page-control', 'Page control', sceneSource, ['SceneBuilder.pageControl'],
    'Show a row of dots that tracks the current page in a small collection.',
    'Choose a dot to move between pages. Keep the page content and selected dot in the same state.',
    scene(`text(1, "Photo " + (page + 1))
pageControl(2, "Photos", count = 4, selected = page) { page = it }`,
      'var page by remember { mutableIntStateOf(0) }', 'page'), [
      sceneId,
      ['count', 'Int', 'Supply a page count from 1 to 255.'],
      ['selected', 'Int', 'Use a zero-based index within the collection.'],
      ['onSelect', '(Int) -> Unit', 'Navigate to the chosen page.'],
    ], 'segments tab-host native', ['page dots', 'pagination', 'carousel', 'indicator']),

  native('popover', 'Popover', sceneSource, ['SceneBuilder.popover'],
    'Offer a short explanation from a control without leaving the current screen.',
    'Activate the label to reveal its message. Keep the text brief so the underlying context remains clear.',
    scene(`popover(1, "Lossless audio", "Uses more data when streaming.")`), [
      sceneId,
      ['title', 'String', 'Label the control that opens the popover.'],
      ['message', 'String', 'Explain a setting or provide a short tip.'],
    ], 'menu alert native', ['help', 'hint', 'tooltip', 'information']),

  native('search', 'Search', sceneSource, ['SceneBuilder.floatingSearch', 'SceneBuilder.searchToken'],
    'Expand a floating search button into a focused field with an optional removable filter.',
    'Enter a query to update the results. Closing the field clears the query. Remove a token to widen the search.',
    scene(`if (favorites) searchToken(1, "Favorites") { favorites = false }
val matches = tracks.filter { (name, liked) ->
    (!favorites || liked) && name.contains(query, ignoreCase = true)
}
text(2, matches.joinToString { it.first }.ifEmpty { "No matches" })
floatingSearch(3, "Find a track", query) { query = it }`,
      `val tracks = remember { listOf("Coastline" to true, "Dusk" to false) }
var query by remember { mutableStateOf("") }
var favorites by remember { mutableStateOf(true) }`, 'query, favorites'), [
      sceneId,
      ['title', 'String', 'Name the field or filter.'],
      ['query', 'String', 'Supply the current search term. Use one floating search per scene.'],
      ['onEdit', '(String) -> Unit', 'Update the query and filter your data.'],
      ['onRemove', '() -> Unit', 'Remove the corresponding search token from the model.'],
    ], 'dock editor unavailable', ['find', 'magnifying glass', 'token', 'filter', 'query']),

  native('actions', 'Action sheet', sceneSource, ['SceneBuilder.actionSheet'],
    'Offer a short list of commands for a single item.',
    'Choose a destination or cancel. The callback receives the original option index, or null for dismissal.',
    scene(`actionSheet(1, "Move track", folders) { index ->
    if (index != null) folder = folders[index]
}
text(2, "Folder · " + folder)`,
      `val folders = remember { listOf("Favorites", "Archive") }
var folder by remember { mutableStateOf(folders.first()) }`, 'folders, folder'), [
      sceneId,
      ['actions', 'List<String>', 'Provide nonblank choices in the order they should appear.'],
      ['cancel', 'String', 'Localize the dismissal label.'],
      ['destructiveIndex', 'Int?', 'Mark an irreversible choice by its index.'],
      ['onResult', '(Int?) -> Unit', 'Treat null as dismissal without changing the model.'],
    ], 'alert menu sheet', ['options', 'confirmation', 'command', 'cancel']),

  native('unavailable', 'Empty state', sceneSource, ['SceneBuilder.unavailable'],
    'Explain why a screen has no results and offer one way forward.',
    'Try a filter with no matches. Tap Clear filter to restore the original content.',
    scene(`if (filtered) {
    unavailable(1, "No matches", "Try another genre.", "Clear filter") {
        filtered = false
    }
} else {
    text(2, "All tracks")
    button(3, "Filter tracks") { filtered = true }
}`, 'var filtered by remember { mutableStateOf(true) }', 'filtered'), [
      sceneId,
      ['title', 'String', 'Explain what is missing in a few words.'],
      ['description', 'String', 'Suggest a concrete next step.'],
      ['action', 'String', 'Label a single recovery action.'],
      ['onClick', '() -> Unit', 'Clear the filter, retry or open the relevant flow.'],
    ], 'search refresh native', ['no results', 'content unavailable', 'empty', 'retry', 'error']),

]
