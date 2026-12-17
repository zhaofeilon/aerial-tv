package app.orchard.tv.settings

import app.orchard.tv.system.BluetoothLinkGuard
import app.orchard.tv.system.NavVolumeGuard

import android.content.Context
import app.orchard.tv.cardesk.CarShortcuts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import android.os.SystemClock
import android.provider.Settings
import app.orchard.tv.apps.IconLibrary
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.system.DeviceClass
import app.orchard.tv.wallpaper.AerialQuality
import java.security.MessageDigest

/**
 * How the focused app shows itself, named after tvOS's Accessibility > Increase Contrast > Focus Style.
 *
 * tvOS's standard focus relies on the Siri Remote's touch surface: the icon tilts with the thumb, and
 * that motion is what the eye follows. With the D-pad remotes these TVs ship with, the icon only
 * grows, and owners lost track of it. High Contrast adds a white frame and is the default here.
 */
enum class FocusStyle(val key: String) {
    Standard("standard"), HighContrast("high_contrast");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: HighContrast
    }
}

/**
 * Where interface sounds come from. The TV's own are silent wherever its key sound setting is off,
 * which many TVs ship with (Sony, issue #160; #169), so that is not the default there.
 */
enum class UiSounds(val key: String) {
    Tv("tv"), Aerial("aerial"), Off("off");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key }
    }
}

/**
 * How much of the interface's light and motion to draw. Full is the glass panels, a focused tile's
 * sheen, parallax and shadow, and the panel's highest refresh rate. Lite draws the panels in plain
 * dark glass (no offscreen layer per frame), a focused tile without sheen, parallax or shadow, and
 * stays at 60 Hz: for TVs whose GPU cannot keep up (issues #232, #354). Auto is Lite on a low-end
 * TV (DeviceClass) and Full elsewhere.
 */
/** 车控快捷块的底板：透明（只有字形，直接浮在壁纸上）、浅色、深色。 */
enum class CarTileStyle(val key: String) {
    Clear("clear"), Light("light"), Dark("dark");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Light
    }
}

enum class Effects(val key: String) {
    Auto("auto"), Full("full"), Lite("lite");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Auto
    }
}

/**
 * 24- or 12-hour time. System follows the TV's own setting, and 24 hours where the TV has none: an
 * unset setting means the locale's habit, and zh_CN's is 12-hour, which TV clocks here never show
 * (TCL 65S515D, issue #15).
 */
enum class ClockHours(val key: String) {
    System("system"), H24("24"), H12("12");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** Aerial's own preferences. Compose state, written on the main thread only. */
object AerialSettings {
    private const val PREFS = "settings"
    private var started = false
    private lateinit var app: Context

    private var chosenFocusStyle by mutableStateOf(FocusStyle.HighContrast)

    /** The style chosen; always the white frame in Elders mode (Restricted), where it is easiest to see (#969). */
    val focusStyle: FocusStyle get() = if (Restricted.active && Restricted.kind == RestrictedKind.Elders) FocusStyle.HighContrast else chosenFocusStyle


    /**
     * TV inputs the owner took out of the inputs list, by id: ports the firmware lists but the TV
     * does not have (TCL 75V2 lists four HDMI for its two, issue #279), or never uses (#744).
     */
    var hiddenSources by mutableStateOf<Set<String>>(emptySet()); private set

    /**
     * Switch to an input when the device on it switches itself on over HDMI-CEC (CecSwitch, issue
     * #1020). Off unless chosen: a console waking should not take the TV from everyone.
     */
    var cecSwitch by mutableStateOf(false); private set

    /** TV inputs pinned to Home as tiles, by TvInputInfo id. */
    var pinnedSources by mutableStateOf<Set<String>>(emptySet()); private set

    /**
     * The input to open when the TV is switched on (a set-top box, an Apple TV), by TvSource id;
     * null for none. Home still comes back to Aerial. Issue #25.
     */
    var bootSource by mutableStateOf<String?>(null); private set

    /**
     * An app to open when the TV is switched on instead of an input, by package name: a live TV
     * app that plays the last channel. Only one of this and [bootSource] is set.
     */
    var bootApp by mutableStateOf<String?>(null); private set

    /**
     * Only the top row on Home, low on the screen, so the wallpaper (a family photo) shows above it,
     * as tvOS does under a full-screen top shelf. The rest of the grid is one press down.
     */
    var oneRowHome by mutableStateOf(true); private set

    /**
     * Apps a row on Home: [HOME_COLUMNS], five by default as Aerial always had, six as tvOS 26 lays
     * them out, four for bigger tiles from the sofa. Folders follow it.
     */
    private var chosenColumns by mutableIntStateOf(DEFAULT_HOME_COLUMNS)

    /** The number chosen; [Restricted.COLUMNS] in Kids and Elders mode, for bigger tiles from the sofa. */
    val homeColumns: Int get() = if (Restricted.active) Restricted.COLUMNS else chosenColumns

    /**
     * Home shows only its first this many tiles, for trying a nearly empty Home on a TV that has
     * many apps (ConfigReceiver preview_apps). Kept in memory only: nothing is hidden or moved,
     * and the next start, or 0, shows them all again.
     */
    var previewApps by mutableIntStateOf(0)

    /** In one-row mode, the top of the second row peeking under the first; off hides it until you go down. */
    var peekNextRow by mutableStateOf(true); private set

    /** Interface sounds (system/Sounds), as tvOS plays them on every press. */
    var uiSounds by mutableStateOf(UiSounds.Tv); private set

    const val DAY_MINUTES = 1440
    /** The choices for [photoMinutes]: a day, an hour, 15, 5 and 1 minutes. */
    val PHOTO_MINUTES = listOf(DAY_MINUTES, 60, 15, 5, 1)

    /**
     * Home's apps stay where they are: holding OK or Menu on one opens no menu, so nothing gets
     * moved, hidden, put in a folder or uninstalled by a stray press (issues #717 #1013 #1106).
     * Unlocking asks for the parental PIN when one is set.
     */
    var homeLocked by mutableStateOf(false); private set

    /** The Liquid Glass plate under the top row; some prefer the apps straight on the wallpaper (#151). */
    var homePlate by mutableStateOf(true); private set

    /** The clock, with the date and weather, in the top right instead of the top left. */
    var clockRight by mutableStateOf(false); private set

    /** The date and weather over a big clock above the top row, instead of one small line in the corner. */
    var largeClock by mutableStateOf(false); private set

    /**
     * Control Center drops in from the top left instead of the top right: on a car head unit the
     * volume and climate keys sit on the right of the screen, and the panel opened over them.
     */
    var ccLeft by mutableStateOf(false); private set

    /**
     * Room left under Home for a bar the screen draws over it: a car head unit's climate strip, a
     * phone's gesture bar. Aerial hides the system bars and draws edge to edge, so a bar that its
     * firmware keeps on top covers the names under the top row. In dp of the 960×540 canvas.
     */
    var homeBottomInset by mutableIntStateOf(0); private set

    /** The inset in dp, 0 to 100: the owner sets it on a slider, not from a few fixed steps. */
    val BOTTOM_INSET_MIN = 0
    val BOTTOM_INSET_MAX = 100

    /**
     * How big a tile is, in percent of the width its column gives it: 100 as Aerial always had
     * them, 90, 80 and 70 for a screen watched close up, where the apps looked oversized (a car
     * head unit's 1080p panel).
     */
    var iconScale by mutableIntStateOf(100); private set

    /** The scale as a factor: [iconScale] percent. */
    val tileScale: Float get() = iconScale / 100f

    /** 图标尺寸的旧档位，只在默认值与旧配置兜底时用到。 */
    val ICON_SCALES = listOf(100, 90, 80, 70)

    /**
     * 图标名字的字号，百分比（基准 15sp）。车机上名字压着壁纸、又和图标挤在一起，
     * 15sp 偏大：默认 80%，想大一点也可以调到 100 或 120。
     */
    var nameScale by mutableIntStateOf(80); private set

    /** 名字字号的旧档位，同上。 */
    val NAME_SCALES = listOf(40, 50, 60, 70, 80, 90, 100, 110, 120)

    /** Behind a logo: nothing, a faint black tile, or the app's own color plate. */
    val PLATE_CLEAR = 0
    val PLATE_DIM = 1
    val PLATE_COLOR = 2
    val PLATE_STYLES = listOf(PLATE_CLEAR, PLATE_DIM, PLATE_COLOR)

    /**
     * What sits behind a logo on Home, for a car screen where the brands' plates read as large
     * blocks of color: [PLATE_CLEAR] nothing at all, the logo on the wallpaper; [PLATE_DIM] the
     * tile's shape in a faint black, the logo over it (as the head unit's own dock draws them);
     * [PLATE_COLOR] the plate Aerial makes in the app's own color. A tile whose art is a picture —
     * a TV banner, a source with its name on it — is always drawn whole.
     */
    var iconPlate by mutableIntStateOf(PLATE_CLEAR); private set

    /**
     * The car's own switches (近光灯、示廓灯、关灯、油箱盖、后视镜) as tiles on Home, after the apps: the
     * head unit's panel in the launcher, one tap each (Apps.carEntries).
     */
    var carTilesOn by mutableStateOf(true); private set

    /** 车控快捷块的底板样式；[carTilesOn] 关掉时一起不显示。 */
    var carTileStyle by mutableStateOf(CarTileStyle.Light); private set

    // ---- 桌面显示的车控快捷块（以 CarDesk 车控快捷键为准） ----

    /** 勾选要显示在桌面的车控快捷键 id，顺序按 CarDesk 快捷键列表；默认保留原来的六块。 */
    var carDeskTiles by mutableStateOf(CarShortcuts.DEFAULT_DESKTOP); private set

    /** 下滑控制中心「车辆控制」里显示的车控快捷键 id；默认包含目前已有的全部车控。 */
    var carCenterControls by mutableStateOf(CarShortcuts.ALL.map { it.id }); private set

    /** 下滑控制中心每行显示几个车控（2–8，默认 4）。 */
    var carCenterColumns by mutableStateOf(4); private set

    /** 内存清理白名单（清理时不会关闭这些应用）。 */
    var memoryCleanWhitelist by mutableStateOf<Set<String>>(emptySet()); private set

    /** 下滑控制中心浮动面板的位置，0=靠左/上，0.5=居中，1=靠右/下。 */
    var carCenterPosX by mutableStateOf(0.5f); private set
    var carCenterPosY by mutableStateOf(0.5f); private set

    /** 桌面铺满整屏：图标从顶上往下排，整块屏幕都能放图标，不再只挤在最低一排。 */
    var fillHome by mutableStateOf(false); private set

    /** Where that gateway listens, "host:port"; the C11 answers on 192.168.1.1:30086. */
    var vehicleGateway by mutableStateOf("192.168.1.1:30086"); private set

    /**
     * The DIDs that answer with a tyre's pressure, front left first. Empty until one is known: the
     * probe that came with the car reads the battery and not the tyres, so they are filled in from
     * outside (ConfigReceiver's vehicle_tire_dids) once a read is seen to answer.
     */
    var vehicleTireDids by mutableStateOf<List<Int>>(emptyList()); private set

    /**
     * How often "My Photos, in turn" moves to the next photo, in minutes; a day (1440) unless the
     * owner chose shorter, for a home that wants Home to be a slideshow (issue #1314).
     */
    var photoMinutes by mutableIntStateOf(DAY_MINUTES); private set

    /** 24- or 12-hour time, or as the TV is set (issues #1324 #1044). */
    var clockHours by mutableStateOf(ClockHours.System); private set

    /**
     * The moving wallpaper (aerial films, the owner's own videos) plays on the top row whatever the
     * keys do, under a little shade, rather than only once Home has sat still (issues #360, #456).
     * The grid below and panels still stop it: they cover it.
     */
    var wallpaperAlwaysMoves by mutableStateOf(false); private set

    /** The weather beside the clock; off for those who want the time alone (issue #472). */
    var showWeather by mutableStateOf(true); private set

    /**
     * Drop the phone's Bluetooth audio link (music and calls) the moment the car brings it up, so
     * nothing has to be tapped on Home. Bluetooth itself stays on (BluetoothLinkGuard).
     */
    var autoDropBluetoothLink by mutableStateOf(true); private set

    /**
     * The car's volume wheel turns the navigation channel while navigation speaks, also when the
     * prompts come from CarPlay, which the head unit would otherwise leave on the media channel
     * (NavVolumeGuard; Leapmotor C11 only).
     */
    var navWheel by mutableStateOf(true); private set

    /**
     * The time over Aerial's aerial and photo screensavers (issue #240: TCL's firmware puts its own
     * clock over the system screensaver). The clock screensaver is the clock and keeps it.
     */
    var screensaverClock by mutableStateOf(true); private set

    /** The place name (or the daily picture's title) bottom left over the aerial and photo screensavers. */
    var screensaverCaption by mutableStateOf(true); private set

    /** Every app's name under its tile, not only the focused one's (issue #28), the top row's on the glass plate too. */
    private var chosenAllNames by mutableStateOf(false)

    /** As chosen; always every name in Elders mode (Restricted). */
    val showAllNames: Boolean get() = chosenAllNames || (Restricted.active && Restricted.kind == RestrictedKind.Elders)

    /** Back on Home's top row starts the screensaver, as on tvOS; off for homes where it gets pressed by accident (issue #94). */
    var backStartsScreensaver by mutableStateOf(true); private set

    /**
     * Parental PIN (issue #10): asked before TV settings open and before hidden apps come back.
     * Kept as a SHA-256 hash. One right entry holds for a while, until Home is pressed, Aerial
     * leaves the screen or the screensaver starts.
     */
    var pinSet by mutableStateOf(false); private set

    /**
     * The PIN is four presses of the arrow keys rather than four digits: quicker on a remote with
     * no number keys, and a child watching sees nothing on screen to copy (issue #368).
     */
    var pinArrows by mutableStateOf(false); private set
    private var pinHash: String? = null
    private var unlockedUntil = 0L
    private const val UNLOCK_MS = 10 * 60 * 1000L

    /**
     * Minutes of no input on Home before Aerial's screensaver starts (issue #66). The firmware's own
     * screensaver still caps it: Aerial starts just ahead of that one, see MainActivity.
     * [NEVER] starts none, and switches off the system's while that is Aerial's (issue #333).
     */
    var screensaverMinutes by mutableStateOf(DEFAULT_SCREENSAVER_MINUTES); private set

    const val NEVER = 0

    val screensaverChoices = listOf(2, 5, 10, 20, NEVER)

    /** Which of Apple's files the aerial screensaver plays; Auto is the best this TV decodes (issues #198, #217). */
    var aerialQuality by mutableStateOf(AerialQuality.Auto); private set

    var effects by mutableStateOf(Effects.Auto); private set

    /** This TV counts as low-end for [Effects.Auto]; see DeviceClass. */
    var lowEnd = false; private set

    /** Draw the lighter interface (see [Effects]). */
    val lite: Boolean get() = effects == Effects.Lite || (effects == Effects.Auto && lowEnd)
    private const val DEFAULT_SCREENSAVER_MINUTES = 5

    /**
     * Apps a row on Home. Four to six is what a TV wants; eight, ten and twelve for a car's 1920 px
     * panel watched from arm's length, where five icons across leave them oversized.
     */
    /** 档位都改成滑杆自选：每行 4~20 个，图标和名字 30%~120%。 */
    const val COLUMNS_MIN = 4
    const val COLUMNS_MAX = 20
    const val ICON_MIN = 30
    const val ICON_MAX = 120
    const val NAME_MIN = 30
    const val NAME_MAX = 120
    const val ICON_STEP = 5
    const val NAME_STEP = 5
    private const val DEFAULT_HOME_COLUMNS = 5

    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        chosenFocusStyle = FocusStyle.of(prefs.getString("focus_style", null))
        pinnedSources = prefs.getStringSet("pinned_sources", null)?.toSet() ?: emptySet()
        hiddenSources = prefs.getStringSet("hidden_sources", null)?.toSet() ?: emptySet()
        cecSwitch = prefs.getBoolean("cec_switch", false)
        bootSource = prefs.getString("boot_source", null)
        bootApp = prefs.getString("boot_app", null)
        pinHash = prefs.getString("pin_hash", null)
        pinSet = pinHash != null
        pinArrows = prefs.getBoolean("pin_arrows", false)
        oneRowHome = prefs.getBoolean("one_row_home", true)
        peekNextRow = prefs.getBoolean("peek_next_row", true)
        chosenColumns = prefs.getInt("home_columns", DEFAULT_HOME_COLUMNS).coerceIn(COLUMNS_MIN, COLUMNS_MAX)
        clockRight = prefs.getBoolean("clock_right", false)
        ccLeft = prefs.getBoolean("cc_left", false)
        homeBottomInset = prefs.getInt("home_bottom_inset", 0).coerceIn(BOTTOM_INSET_MIN, BOTTOM_INSET_MAX)
        iconScale = prefs.getInt("icon_scale", 100).coerceIn(ICON_MIN, ICON_MAX)
        nameScale = prefs.getInt("name_scale", 80).coerceIn(NAME_MIN, NAME_MAX)
        // 车机上不再选「图标背景」：默认就是彩色的底板（关掉旧设置里存的 clear/dim）。
        iconPlate = PLATE_COLOR
        carTilesOn = prefs.getBoolean("car_tiles", true)
        carTileStyle = CarTileStyle.of(prefs.getString("car_tile_style", null))
        carDeskTiles = prefs.getString("car_desk_tiles", null)?.split(',')?.map { it.trim() }?.filter {
            it.isNotEmpty() && CarShortcuts.byId(it) != null
        } ?: CarShortcuts.DEFAULT_DESKTOP
        val order = CarShortcuts.ALL.map { it.id }
        memoryCleanWhitelist = prefs.getStringSet("memory_clean_whitelist", emptySet())?.toSet() ?: emptySet()
        carCenterColumns = prefs.getInt("car_center_columns", 4).coerceIn(2, 8)
        carCenterPosX = prefs.getFloat("car_center_pos_x", 0.5f).coerceIn(0f, 1f)
        carCenterPosY = prefs.getFloat("car_center_pos_y", 0.5f).coerceIn(0f, 1f)
        val systemIds = listOf("wifi", "bluetooth", "hotspot").filter { it in order }
        val savedCenterV2 = prefs.getString("car_center_controls_v2", null)
        val savedCenterOld = prefs.getString("car_center_controls", null)
        carCenterControls = when {
            savedCenterV2 != null -> savedCenterV2.split(',').map { it.trim() }.filter { it in order }.distinct()
            // 旧版只有车控，升级后把新增的 WiFi / 蓝牙 / 热点默认也选中（之后可在编辑里取消）。
            savedCenterOld != null -> (savedCenterOld.split(',').map { it.trim() }.filter { it in order } + systemIds)
                .distinct().sortedBy { order.indexOf(it) }
            else -> order
        }
        fillHome = prefs.getBoolean("home_fill", false)
        vehicleGateway = prefs.getString("vehicle_gateway", null) ?: "192.168.1.1:30086"
        vehicleTireDids = didsOf(prefs.getString("vehicle_tire_dids", null))
        largeClock = prefs.getBoolean("large_clock", false)
        clockHours = ClockHours.of(prefs.getString("clock_hours", null))
        homeLocked = prefs.getBoolean("home_locked", false)
        photoMinutes = prefs.getInt("photo_minutes", DAY_MINUTES).takeIf { it in PHOTO_MINUTES } ?: DAY_MINUTES
        homePlate = prefs.getBoolean("home_plate", true)
        chosenAllNames = prefs.getBoolean("show_all_names", false)
        wallpaperAlwaysMoves = prefs.getBoolean("wallpaper_always_moves", false)
        showWeather = prefs.getBoolean("show_weather", true)
        autoDropBluetoothLink = prefs.getBoolean("bt_auto_drop", true)
        navWheel = prefs.getBoolean("nav_wheel", true)
        screensaverClock = prefs.getBoolean("screensaver_clock", true)
        screensaverCaption = prefs.getBoolean("screensaver_caption", true)
        // Before 1.28 this was on or off; on meant whichever sounds Aerial played.
        uiSounds = UiSounds.of(prefs.getString("ui_sounds_kind", null)) ?: when {
            !prefs.getBoolean("ui_sounds", true) -> UiSounds.Off
            Settings.System.getInt(app.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1 -> UiSounds.Tv
            else -> UiSounds.Aerial
        }
        backStartsScreensaver = prefs.getBoolean("back_starts_screensaver", true)
        screensaverMinutes = prefs.getInt("screensaver_minutes", DEFAULT_SCREENSAVER_MINUTES)
        aerialQuality = AerialQuality.of(prefs.getString("aerial_quality", null))
        effects = Effects.of(prefs.getString("effects", null))
        lowEnd = DeviceClass.lowEnd(app)
    }

    fun chooseBootSource(id: String?) {
        bootSource = id
        bootApp = null
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("boot_source", id).remove("boot_app") }
    }

    fun chooseBootApp(pkg: String?) {
        bootApp = pkg
        bootSource = null
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("boot_app", pkg).remove("boot_source") }
    }

    /** Something opens when the TV is switched on. */
    val hasBootTarget: Boolean get() = bootSource != null || bootApp != null

    val locked: Boolean get() = pinSet && SystemClock.elapsedRealtime() > unlockedUntil

    fun unlock(pin: String): Boolean {
        if (hash(pin) != pinHash) return false
        unlockedUntil = SystemClock.elapsedRealtime() + UNLOCK_MS
        return true
    }

    fun relock() { unlockedUntil = 0L }

    /** Whether [pin] is the PIN, without unlocking anything: for leaving Kids mode and its time limits. */
    fun pinMatches(pin: String): Boolean = pinHash != null && hash(pin) == pinHash

    /** Sets the PIN, digits or [arrows] (U, D, L, R), or turns it off with null. */
    fun choosePin(pin: String?, arrows: Boolean = false) {
        pinHash = pin?.let(::hash)
        pinSet = pinHash != null
        pinArrows = pin != null && arrows
        // Locked from the start: a parent who sets the PIN and hands the remote over expects it
        // to hold at once, not after the next Home press (issue #718).
        unlockedUntil = 0L
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("pin_hash", pinHash); putBoolean("pin_arrows", pinArrows) }
    }

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("aerial:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    fun chooseOneRowHome(on: Boolean) {
        oneRowHome = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("one_row_home", on) }
    }

    fun chooseHomeColumns(columns: Int) {
        val columnCount = columns.coerceIn(COLUMNS_MIN, COLUMNS_MAX)
        if (columnCount == chosenColumns) return
        chosenColumns = columnCount
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("home_columns", columnCount) }
    }

    fun choosePeekNextRow(on: Boolean) {
        peekNextRow = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("peek_next_row", on) }
    }

    fun chooseUiSounds(kind: UiSounds) {
        uiSounds = kind
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("ui_sounds_kind", kind.key) }
    }

    fun chooseHomePlate(on: Boolean) {
        homePlate = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("home_plate", on) }
    }

    fun chooseClockRight(on: Boolean) {
        clockRight = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("clock_right", on) }
    }

    fun chooseLargeClock(on: Boolean) {
        largeClock = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("large_clock", on) }
    }

    fun chooseCcLeft(on: Boolean) {
        ccLeft = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("cc_left", on) }
    }

    fun chooseHomeBottomInset(dp: Int) {
        val inset = dp.coerceIn(BOTTOM_INSET_MIN, BOTTOM_INSET_MAX)
        homeBottomInset = inset
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("home_bottom_inset", inset) }
    }

    fun chooseIconScale(percent: Int) {
        val scale = percent.coerceIn(ICON_MIN, ICON_MAX)
        iconScale = scale
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("icon_scale", scale) }
    }

    fun chooseNameScale(percent: Int) {
        val scale = percent.coerceIn(NAME_MIN, NAME_MAX)
        nameScale = scale
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("name_scale", scale) }
    }

    fun chooseIconPlate(style: Int) {
        if (style !in PLATE_STYLES) return
        iconPlate = style
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("icon_plate", style) }
    }

    fun chooseCarTiles(on: Boolean) {
        carTilesOn = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("car_tiles", on) }
    }

    fun chooseCarTileStyle(kind: CarTileStyle) {
        carTileStyle = kind
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("car_tile_style", kind.key) }
    }

    // ---- 桌面显示的车控快捷块 ----

    /** 选中/取消某个车控快捷键在桌面显示；再点一次取消，保持 CarDesk 快捷键顺序。 */
    fun toggleCarDeskTile(id: String) {
        val next = if (id in carDeskTiles) carDeskTiles - id else carDeskTiles + id
        carDeskTiles = next
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("car_desk_tiles", next.joinToString(",")) }
    }

    // ---- 下滑控制中心的车控编辑 ----

    fun toggleCarCenterControl(id: String) {
        if (CarShortcuts.byId(id) == null) return
        val current = carCenterControls
        // 新勾选的追加到末尾；取消的移除，保留用户自定义好的顺序。
        val next = if (id in current) current - id else current + id
        updateCarCenterControls(next)
    }

    /** 按传入顺序保存（支持拖动自定义位置），只过滤不存在的 id。 */
    fun updateCarCenterControls(ids: List<String>) {
        val valid = CarShortcuts.ALL.map { it.id }.toSet()
        val next = ids.filter { it in valid }.distinct()
        carCenterControls = next
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("car_center_controls_v2", next.joinToString(",")) }
    }

    fun toggleMemoryCleanWhitelist(pkg: String) {
        val next = if (pkg in memoryCleanWhitelist) memoryCleanWhitelist - pkg else memoryCleanWhitelist + pkg
        memoryCleanWhitelist = next
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet("memory_clean_whitelist", next) }
    }

    fun chooseCarCenterColumns(n: Int) {
        val cols = n.coerceIn(2, 8)
        carCenterColumns = cols
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("car_center_columns", cols) }
    }

    fun chooseCarCenterPos(x: Float, y: Float) {
        carCenterPosX = x.coerceIn(0f, 1f)
        carCenterPosY = y.coerceIn(0f, 1f)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putFloat("car_center_pos_x", carCenterPosX)
            putFloat("car_center_pos_y", carCenterPosY)
        }
    }

    fun chooseFillHome(on: Boolean) {
        fillHome = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("home_fill", on) }
    }

    /** Personalize's 布局: 0 双排, 1 单排, 2 铺满. */
    fun chooseHomeLayout(layout: Int) {
        chooseFillHome(layout == 2)
        chooseOneRowHome(layout != 0)
    }

    /** "host:port", or "host" for the default gateway port. */
    fun chooseVehicleGateway(endpoint: String) {
        val clean = endpoint.trim()
        if (clean.isEmpty()) return
        vehicleGateway = if (clean.contains(':')) clean else "$clean:30086"
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("vehicle_gateway", vehicleGateway) }
    }

    /** Up to four DIDs for the tyres, front left first; empty turns the readings off. */
    fun chooseVehicleTireDids(dids: List<Int>) {
        vehicleTireDids = dids.take(4)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("vehicle_tire_dids", vehicleTireDids.joinToString(",")) }
    }

    /** "0x01F0,0x01A0" (or decimal, comma separated) as DIDs; anything unreadable is dropped. */
    fun didsOf(text: String?): List<Int> = text.orEmpty().split(',', ';', ' ')
        .mapNotNull { part ->
            val t = part.trim().removePrefix("0x").removePrefix("0X")
            if (t.isEmpty()) null else t.toIntOrNull(16)?.takeIf { it in 0..0xFFFF }
        }

    fun choosePhotoMinutes(minutes: Int) {
        if (minutes !in PHOTO_MINUTES) return
        photoMinutes = minutes
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("photo_minutes", minutes) }
    }

    fun chooseHomeLocked(on: Boolean) {
        homeLocked = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("home_locked", on) }
    }

    fun chooseClockHours(hours: ClockHours) {
        clockHours = hours
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("clock_hours", hours.key) }
    }

    fun chooseShowAllNames(on: Boolean) {
        chosenAllNames = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_all_names", on) }
    }

    fun chooseWallpaperAlwaysMoves(on: Boolean) {
        wallpaperAlwaysMoves = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("wallpaper_always_moves", on) }
    }

    fun chooseShowWeather(on: Boolean) {
        showWeather = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("show_weather", on) }
    }

    fun chooseAutoDropBluetoothLink(on: Boolean) {
        autoDropBluetoothLink = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("bt_auto_drop", on) }
        BluetoothLinkGuard.sync(app)
    }

    fun chooseNavWheel(on: Boolean) {
        navWheel = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("nav_wheel", on) }
        NavVolumeGuard.sync(app)
    }

    fun chooseScreensaverClock(on: Boolean) {
        screensaverClock = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("screensaver_clock", on) }
    }

    fun chooseScreensaverCaption(on: Boolean) {
        screensaverCaption = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("screensaver_caption", on) }
    }

    fun chooseBackStartsScreensaver(on: Boolean) {
        backStartsScreensaver = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("back_starts_screensaver", on) }
    }

    fun chooseAerialQuality(quality: AerialQuality) {
        aerialQuality = quality
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("aerial_quality", quality.key) }
    }

    fun chooseScreensaverMinutes(minutes: Int) {
        screensaverMinutes = minutes
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt("screensaver_minutes", minutes) }
        GuardSetup.setSystemScreensaverOff(app, minutes == NEVER)
    }

    fun chooseCecSwitch(on: Boolean) {
        cecSwitch = on
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("cec_switch", on) }
    }

    fun setSourceHidden(inputId: String, hidden: Boolean) {
        hiddenSources = if (hidden) hiddenSources + inputId else hiddenSources - inputId
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet("hidden_sources", hiddenSources) }
    }

    fun setPinned(inputId: String, pinned: Boolean) {
        pinnedSources = if (pinned) pinnedSources + inputId else pinnedSources - inputId
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet("pinned_sources", pinnedSources) }
    }


    fun chooseEffects(choice: Effects) {
        effects = choice
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("effects", choice.key) }
    }

    fun chooseFocusStyle(style: FocusStyle) {
        chosenFocusStyle = style
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("focus_style", style.key) }
    }

}
