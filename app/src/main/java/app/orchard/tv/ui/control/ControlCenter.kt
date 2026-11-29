package app.orchard.tv.ui.control

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Image
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.orchard.tv.ui.components.smoothBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.CcPage
import app.orchard.tv.ControlCenterFocus
import app.orchard.tv.BuildConfig
import app.orchard.tv.HomeViewModel
import app.orchard.tv.Overlay
import app.orchard.tv.R
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.ui.home.kidsTimeLine
import app.orchard.tv.system.CarControl
import app.orchard.tv.system.HisenseLaserPanel
import app.orchard.tv.system.HomeStatus
import app.orchard.tv.system.LaunchFallback
import app.orchard.tv.system.NetKind
import app.orchard.tv.system.SourceKind
import app.orchard.tv.system.Sounds
import app.orchard.tv.system.OutputDevice
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.components.liquidGlass
import app.orchard.tv.ui.home.MenuRow
import app.orchard.tv.ui.home.VpnBadge
import app.orchard.tv.ui.home.dateText
import app.orchard.tv.ui.home.timeText
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.update.ReleaseNotes
import app.orchard.tv.update.SelfCompile
import app.orchard.tv.update.Updates
import app.orchard.tv.wallpaper.PhoneServer
import java.time.LocalDateTime

/**
 * tvOS Control Center: a glass panel that drops in from the top-right corner over a blurred Home.
 * Inputs open as a second page inside the same panel, the way tvOS shows audio routes.
 */
@Composable
fun ControlCenter(
    visible: Boolean,
    page: CcPage,
    vm: HomeViewModel,
    now: LocalDateTime,
    onOpen: (android.content.Intent) -> Unit,
    onClose: () -> Unit,
    /** Draw the closed panel once, nearly transparent, so that its first opening is not its first draw (HomeScreen). */
    warm: Boolean = false,
    /** Home is on its top row: no tiles under the panel, only the wallpaper (see liquidGlass). */
    onShelf: Boolean = false,
    focusInputSettings: Boolean = false,
    focus: ControlCenterFocus = ControlCenterFocus.Default,
    /** Home's screensaver, started from the panel: its picture is in Personalize, a few presses away. */
    onStartScreensaver: () -> Unit = {},
) {
    val context = LocalContext.current
    BackHandler(enabled = visible) {
        when (page) {
            CcPage.Main -> onClose()
            CcPage.Inputs -> vm.overlay = Overlay.ControlCenter(CcPage.Main)
            CcPage.InputSettings -> vm.overlay = Overlay.ControlCenter(CcPage.Inputs, focusInputSettings = true)
            CcPage.Update, CcPage.Setup -> vm.overlay = Overlay.ControlCenter(CcPage.Main)
        }
    }

    LaunchedEffect(visible) { if (visible) Updates.checkIfStale(maxAgeMs = Updates.CONTROL_CENTER_MAX_AGE_MS) }
    // Whether Aerial is the default home, read again each time the panel opens. Recreated after a
    // standby kill, Aerial kept the "not the default home screen" it read while the firmware was
    // still waking, and the activity's polling (MainActivity) never ran: Xiaomi MiTV-AZFP0,
    // Android 9, whose log showed onCreate but no onStart for that instance (issue #892).
    LaunchedEffect(visible) { if (visible) vm.refreshPanel() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = Motion.EaseOut)),
        exit = fadeOut(tween(180, easing = Motion.EaseOut)),
        modifier = Modifier.fillMaxSize(),
    ) {
        // A tap outside the panel closes Control Center.
        Box(Modifier.fillMaxSize().dismissOnTap(onClose).background(Color.Black.copy(alpha = 0.28f)))
    }

    // The panel drops from the corner chosen in Personalize (ccLeft): on a car head unit the keys
    // and the climate strip live along the right edge, and the panel opened over them.
    val ccLeft = AerialSettings.ccLeft
    Box(
        Modifier.fillMaxSize().padding(top = 24.dp, start = if (ccLeft) 32.dp else 0.dp, end = if (ccLeft) 0.dp else 32.dp),
        contentAlignment = if (ccLeft) Alignment.TopStart else Alignment.TopEnd,
    ) {
        // The first opening composed the panel and then, frame after frame, gave the GPU its
        // pictures, glyphs and shaders for the first time: 55-95 ms a frame for the whole drop-in,
        // against about 26 ms on the second opening (Xiaomi MiTV-MFTR0, release build). Drawn once
        // at 1% while Home is idle, without focus, the first opening is like the second.
        if (warm && !visible) {
            Column(Modifier.graphicsLayer { alpha = 0.01f }.width(CcWidth).liquidGlass(24.dp).padding(16.dp)) {
                MainPage(vm, now, takeFocus = false, poll = false, onOpen = onOpen, onStartScreensaver = onStartScreensaver)
            }
        }
        // 只断连、不关蓝牙的那个钮贴在面板外侧，不放面板里：面板里是九宫格，塞进去会破坏三列对齐。
        if (visible) {
            Box(
                Modifier.padding(top = 26.dp).let {
                    if (ccLeft) it.padding(start = CcWidth + 12.dp) else it.padding(end = CcWidth + 12.dp)
                },
            ) {
                RoundButton(Glyph.Bluetooth, stringResource(R.string.cc_bt_disconnect)) {
                    SystemProbe.disconnectBluetoothAudio(context) { }
                }
            }
        }
        AnimatedVisibility(
            visible = visible,
            // Grows out of the corner where the status pill lives; leaves faster than it came.
            enter = fadeIn(tween(200, easing = Motion.EaseOut)) + scaleIn(tween(280, easing = Motion.Drawer), initialScale = 0.9f, transformOrigin = TransformOrigin(if (ccLeft) 0f else 1f, 0f)),
            exit = fadeOut(tween(160, easing = Motion.EaseOut)) + scaleOut(tween(160, easing = Motion.EaseOut), targetScale = 0.95f, transformOrigin = TransformOrigin(if (ccLeft) 0f else 1f, 0f)),
        ) {
            Column(
                Modifier
                    .width(CcWidth)
                    .consumeTaps()
                    .liquidGlass(24.dp, seeThroughFilm = onShelf),
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        // Fade only, and snap the panel size. Animating the panel's height re-measures
                        // both pages (and their scrollables) every frame, and sliding the new page on
                        // top of the cross-fade makes its first frame land late; on low-end TV SoCs
                        // that is felt as a stutter when opening and leaving pages.
                        (fadeIn(tween(130, easing = Motion.EaseOut)) togetherWith fadeOut(tween(110, easing = Motion.EaseOut)))
                            .using(SizeTransform { _, _ -> tween(0) })
                    },
                    label = "cc-page",
                ) { p ->
                    // Keep room for focused rows inside the fade layer so their scaled edges are not clipped.
                    Box(Modifier.padding(16.dp)) {
                        // Closing sets the page back to Main while the panel fades out; that page must
                        // not take focus from the tile Home has just put it back on.
                        when (p) {
                            CcPage.Main -> if (Restricted.active) {
                                KidsPage(vm, now, visible)
                            } else {
                                MainPage(vm, now, takeFocus = visible, focus = focus, poll = visible, onOpen = onOpen, onStartScreensaver = onStartScreensaver)
                            }
                            CcPage.Inputs -> InputsPage(vm, visible && page == p, focusInputSettings, onOpen)
                            CcPage.InputSettings -> InputSettingsPage(vm, visible && page == p)
                            CcPage.Update -> UpdatePage(vm, visible)
                            CcPage.Setup -> SetupPage(vm, visible, onOpen)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Control Center in Kids and Elders mode (Restricted): the time, volume and brightness, the day's
 * time left, and leaving the mode with the PIN. No inputs, network, settings or Personalize.
 */
@Composable
private fun KidsPage(vm: HomeViewModel, now: LocalDateTime, takeFocus: Boolean) {
    val first = remember { FocusRequester() }
    val context = LocalContext.current
    val laser = remember { HisenseLaserPanel.usable(context) }
    val showsVolume = remember { OutputDevice.showsVolume(context) }
    val showsBrightness = remember { OutputDevice.showsBrightness() && !SystemProbe.hidesBrightness(context) }
    PollBrightness(vm, laser, enabled = takeFocus)
    LaunchedEffect(Unit) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column {
        BasicText(timeText(now), style = Type.SmallClock.copy(fontSize = Type.LargeTitle.fontSize * 1.05f))
        BasicText(dateText(now), style = Type.Callout)
        kidsTimeLine()?.let {
            Spacer(Modifier.height(6.dp))
            BasicText(it, style = Type.Callout.copy(color = Palette.SecondaryLabel))
        }
        Spacer(Modifier.height(12.dp))
        // A box or stick has neither a panel nor, with its volume fixed, a sound level of its own (#1307).
        if (showsVolume) {
            VolumeRow(vm, first)
            Spacer(Modifier.height(6.dp))
        }
        if (showsBrightness) BrightnessRow(vm, laser)
        Spacer(Modifier.height(6.dp))
        MenuRow(
            Glyph.Shield,
            stringResource(if (Restricted.kind == RestrictedKind.Kids) R.string.cc_kids_leave else R.string.cc_elders_leave),
            focusRequester = first,
            onClick = vm::leaveKidsMode,
        )
    }
}

@Composable
private fun MainPage(
    vm: HomeViewModel,
    now: LocalDateTime,
    takeFocus: Boolean,
    focus: ControlCenterFocus = ControlCenterFocus.Default,
    /** The row polls the picture service, so only the copy that is on screen may do it. */
    poll: Boolean,
    onOpen: (android.content.Intent) -> Unit,
    onStartScreensaver: () -> Unit,
) {
    // 开关点完要隔一会儿回读补一次，用协程做，别在主线程 sleep。
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // The laser level belongs to the laser sets only (HisenseLaserPanel); every other TV keeps
    // the brightness row it had.
    val laser = remember { HisenseLaserPanel.usable(context) }
    PollBrightness(vm, laser, poll)
    val first = remember { FocusRequester() }
    val personalizeFocus = remember { FocusRequester() }
    val networkFocus = remember { FocusRequester() }
    val hotspotFocus = remember { FocusRequester() }
    // A tablet (or an input-less box) has no source to switch to, and Android lists no input for it.
    // Its row carries Bluetooth and the hotspot instead, the radios such a device does have. Read
    // live from the state, so the row settles as soon as the input list has been read.
    val noSources = vm.loaded && vm.sources.isEmpty() && SystemProbe.looksLikeTablet(context)
    // The buttons share one row above a panel-wide slider, so focus searching up from it has three
    // equally near choices and takes the middle one, Network, whichever button Down came from
    // (75A7D). Remember that button and send Up back to it.
    var cameFrom by remember { mutableStateOf(first) }
    // Firmwares that list their inputs late (see HomeViewModel.refreshSources): look again while
    // the page is open and still empty. One provider or TvInputManager query every 3 s.
    LaunchedEffect(Unit) {
        // Once as it opens: what is plugged in may have changed since the list was read.
        vm.refreshSources(again = true)
        while (vm.sources.isEmpty() && !SystemProbe.looksLikeTablet(context)) {
            delay(3000)
            vm.refreshSources()
        }
    }
    LaunchedEffect(takeFocus, focus) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching {
            if (focus == ControlCenterFocus.Personalize) personalizeFocus.requestFocus()
            else first.requestFocus()
        }
    }

    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                BasicText(timeText(now), style = Type.SmallClock.copy(fontSize = Type.LargeTitle.fontSize * 1.05f))
                BasicText(dateText(now), style = Type.Callout)
            }
            val net = vm.network
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlyphIcon(
                    when (net.kind) { NetKind.Wifi -> Glyph.Wifi; NetKind.Ethernet -> Glyph.Ethernet; NetKind.Offline -> Glyph.Offline },
                    Palette.SecondaryLabel, 14.dp, level = net.level,
                )
                BasicText(
                    when (net.kind) {
                        NetKind.Wifi -> net.name ?: stringResource(R.string.net_wifi)
                        NetKind.Ethernet -> stringResource(R.string.net_ethernet)
                        NetKind.Offline -> stringResource(R.string.net_offline)
                    },
                    style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 110.dp),
                )
                if (net.vpn) VpnBadge(Palette.SecondaryLabel, fontSize = 9.sp)
                if (noSources) RadioBadges(poll)
            }
        }

        Spacer(Modifier.height(12.dp))
        // 能源模式开车时最常改，放在这一页最显眼的位置：三档并排，当前档高亮。
        EnergyModeRow(context)

        Spacer(Modifier.height(12.dp))
        // 蓝牙、网络、热点都是点一下开、再点一下关：车机上跳设置页太绕，而且盖住整屏。
        // 开着是实心白、关着是灰，同一屏可以同时亮好几个；下面一行小字带连接名称。
        // 一排四个、最多两排，再多就按住往左右滑。车机固件答不了才退回原来的设置页。
            var bluetooth by remember { mutableStateOf(SystemProbe.bluetoothOn(context)) }
            var bluetoothName by remember { mutableStateOf(SystemProbe.bluetoothDeviceName(context)) }
            var wifi by remember { mutableStateOf(SystemProbe.wifiOn(context)) }
            var hotspot by remember { mutableStateOf(SystemProbe.hotspotOn(context)) }
            var nightTheme by remember { mutableStateOf(SystemProbe.screenThemeDark(context)) }
            var mirrorsFolded by remember { mutableStateOf(CarControl.mirrorsFolded()) }
            // 每次打开这个面板都重读一遍，之后每 2.5 秒对一次：连上的手机、刚起来的热点、
            // 刚连上的 Wi-Fi，名字和状态都晚一两秒才出。
            LaunchedEffect(Unit) {
                while (true) {
                    delay(2500)
                    bluetooth = SystemProbe.bluetoothOn(context)
                    bluetoothName = SystemProbe.bluetoothDeviceName(context)
                    wifi = SystemProbe.wifiOn(context)
                    hotspot = SystemProbe.hotspotOn(context)
                    nightTheme = SystemProbe.screenThemeDark(context)
                }
            }
            val notConnected = stringResource(R.string.cc_not_connected)
            val bluetoothSub = if (bluetooth) bluetoothName ?: notConnected else null
            val networkSub = if (!wifi) null
            else vm.network.name?.takeIf { vm.network.kind == NetKind.Wifi } ?: notConnected
            // 一排四个、最多两排；再多（以后加别的车控开关）就把这一块按住往左右滑。
            val actions = buildList<@Composable () -> Unit> {
                if (noSources) {
                    add {
                        RoundButton(
                            Glyph.Bluetooth, stringResource(R.string.cc_bluetooth),
                            active = bluetooth,
                            subtitle = bluetoothSub,
                            focusRequester = first,
                            modifier = Modifier.onFocusChanged { if (it.isFocused) cameFrom = first },
                        ) {
                            vm.whenUnlocked {
                                // 别拿 2.5 秒前轮询到的值取反：刚关完紧接着点开，缓存还说「开着」，
                                // 又发一次「关」，看着就像要点两次。这里现读一次再取反。
                                val want = !SystemProbe.bluetoothOn(context)
                                if (SystemProbe.setBluetoothOn(context, want) == true) {
                                    // 射频开关是异步的，回读会晚一两秒还报旧值，先按目标亮起来，等轮询纠正；
                                    bluetooth = want
                                    // 车机还在「正在关」时收到的「开」会被丢掉，没到位就隔 1.5 秒再补一次。
                                    scope.launch { holdRadio(want, { SystemProbe.bluetoothOn(context) }) { SystemProbe.setBluetoothOn(context, want) } }
                                } else {
                                    val pages = SystemProbe.bluetoothSettingsIntents(context)
                                    LaunchFallback.arm(pages.drop(1))
                                    onOpen(pages.first())
                                }
                            }
                        }
                    }
                } else {
                    add {
                        RoundButton(
                            Glyph.Input, stringResource(R.string.cc_inputs),
                            focusRequester = first,
                            modifier = Modifier.onFocusChanged { if (it.isFocused) cameFrom = first },
                        ) {
                            // TCL lists no inputs to Android; its own input panel is the next best thing.
                            vm.overlay = if (vm.sources.isEmpty() && SystemProbe.openInputPicker(context)) Overlay.None
                            else Overlay.ControlCenter(CcPage.Inputs)
                        }
                    }
                }
                add {
                    RoundButton(
                        when (vm.network.kind) { NetKind.Ethernet -> Glyph.Ethernet; NetKind.Offline -> Glyph.Offline; else -> Glyph.Wifi },
                        stringResource(R.string.cc_network),
                        active = wifi,
                        subtitle = networkSub,
                        focusRequester = networkFocus,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) cameFrom = networkFocus },
                    ) {
                        vm.whenUnlocked {
                                val want = !SystemProbe.wifiOn(context)
                            if (SystemProbe.setWifiOn(context, want) == true) {
                                wifi = want
                            } else {
                                val pages = SystemProbe.networkSettingsIntents(context, ethernet = vm.network.kind == NetKind.Ethernet)
                                LaunchFallback.arm(pages.drop(1))
                                onOpen(pages.first())
                            }
                        }
                    }
                }
                if (noSources) {
                    add {
                        RoundButton(
                            Glyph.Hotspot, stringResource(R.string.cc_hotspot),
                            active = hotspot == true,
                            focusRequester = hotspotFocus,
                            modifier = Modifier.onFocusChanged { if (it.isFocused) cameFrom = hotspotFocus },
                        ) {
                            vm.whenUnlocked {
                                val want = hotspot != true
                                if (SystemProbe.setHotspotOn(context, want) == true) {
                                    hotspot = want
                                } else {
                                    val pages = SystemProbe.hotspotSettingsIntents(context)
                                    LaunchFallback.arm(pages.drop(1))
                                    onOpen(pages.first())
                                }
                            }
                        }
                    }
                }
                // 车控：车机面板上那几个常用开关，走车控 App 自己的语音广播通道（见 CarControl）。
                add { RoundButton(Glyph.Sun, stringResource(R.string.cc_car_low_beam)) { CarControl.lowBeam(context) } }
                add { RoundButton(Glyph.Antenna, stringResource(R.string.cc_car_position_light)) { CarControl.positionLight(context) } }
                add { RoundButton(Glyph.Power, stringResource(R.string.cc_lights_off)) { CarControl.lightsOff(context) } }
                add { RoundButton(Glyph.Bag, stringResource(R.string.cc_car_fuel_cap)) { CarControl.unlockFuelCap(context) } }
                add {
                    // 标题和亮不亮都跟状态走：折着写「后视镜折叠」并亮白圈，展开着写「后视镜展开」不亮。
                    RoundButton(
                        Glyph.Refresh,
                        stringResource(if (mirrorsFolded) R.string.cc_mirror_fold else R.string.cc_mirror_unfold),
                        active = mirrorsFolded,
                    ) {
                        CarControl.toggleMirrors(context)
                        mirrorsFolded = CarControl.mirrorsFolded()
                    }
                }
                add {
                    // 夜间亮月亮加白圈，白天亮太阳不亮；标题就是当下的模式。
                    RoundButton(
                        if (nightTheme) Glyph.Moon else Glyph.Sun,
                        stringResource(if (nightTheme) R.string.cc_night_dark else R.string.cc_night_light),
                        active = nightTheme,
                    ) {
                        val dark = !nightTheme
                        if (SystemProbe.setScreenThemeDark(context, dark)) nightTheme = dark
                    }
                }
            }
            // 和能源模式用同一套三列：整行铺满、8dp 间距、每格等权，圆钮在格里居中。
            // 这样上下两排的按钮正好落在三档药丸的中线上，看着是一套栅格。
            Column {
                val rows = (actions.size + 2) / 3
                for (row in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (i in row * 3 until minOf((row + 1) * 3, actions.size)) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { actions[i]() }
                        }
                        // 最后一行不满三个：补空格子，别把剩下的按钮抻开、错开中线。
                        repeat(3 - (minOf((row + 1) * 3, actions.size) - row * 3)) { Box(Modifier.weight(1f)) }
                    }
                    if (row < rows - 1) Spacer(Modifier.height(10.dp))
                }
            }

        Spacer(Modifier.height(12.dp))
        // The screensaver, one press from here: its picture and timing live in Personalize, and
        // reaching them took four presses on a car head unit. The sound and brightness sliders are
        // gone: the car has its own keys for both, and its firmware answers neither (#2150).
        MenuRow(
            Glyph.Moon,
            stringResource(R.string.cc_screensaver),
            onClick = {
                vm.overlay = Overlay.None
                onStartScreensaver()
            },
        )

        Spacer(Modifier.height(6.dp))
        // A parent left Kids and Elders mode: one press back into it, no PIN.
        if (Restricted.enabled && Restricted.suspended) {
            MenuRow(
                Glyph.Kids,
                stringResource(if (Restricted.kind == RestrictedKind.Kids) R.string.cc_kids_back else R.string.cc_elders_back),
                onClick = { Restricted.start(); vm.overlay = Overlay.None },
            )
        }
        // How Home looks (wallpaper, screensaver, focus style, hidden apps, weather) lives in one place.
        MenuRow(
            Glyph.Photo,
            stringResource(R.string.cc_personalize),
            focusRequester = personalizeFocus,
            onClick = { vm.overlay = Overlay.Wallpaper() },
        )
        // What the TV opens when switched on: easy to forget, and puzzling when it happens.
        vm.bootTargetLabel()?.let { name ->
            MenuRow(
                Glyph.Power,
                stringResource(R.string.cc_boot),
                onClick = { vm.overlay = Overlay.ControlCenter(CcPage.InputSettings) },
                trailing = "$name ›",
            )
        }

        // Android 9 to 11, Aerial running uncompiled: reinstalling itself has the system compile it,
        // which needs the owner's confirmation there (SelfCompile; 12+ does it by itself).
        LaunchedEffect(Unit) { SelfCompile.recheck(context) }
        if (SelfCompile.offered) {
            MenuRow(Glyph.Download, stringResource(R.string.cc_self_compile), onClick = { SelfCompile.run(context, auto = false) })
        }

        // Installed from the APK alone: how to finish, on the TV or with a computer.
        if (vm.homeStatus == HomeStatus.NotDefault) {
            MenuRow(Glyph.Shield, stringResource(R.string.cc_setup_title), onClick = { vm.overlay = Overlay.ControlCenter(CcPage.Setup) }, trailing = "›")
        }

        // Only when there is a new version (issue #1606): the version, the home status and the
        // update check live at the bottom of Personalize, so this page holds controls only.
        Updates.available?.let { latest ->
            MenuRow(
                Glyph.Download,
                stringResource(R.string.cc_update_to, latest),
                onClick = { vm.overlay = Overlay.ControlCenter(CcPage.Update) },
                dot = Palette.Blue,
                trailing = "›",
            )
        }
    }
}

/**
 * Bluetooth and hotspot beside the Wi-Fi name, for the devices whose row carries those buttons.
 * Bluetooth on is always on screen, dimmed while it is off; the hotspot only while it shares the
 * link (see [SystemProbe.hotspotOn], null where the firmware does not answer). [poll] gates the
 * read, as for brightness: the warm-up copy of the panel must not query the radios.
 */
@Composable
private fun RadioBadges(poll: Boolean) {
    val context = LocalContext.current
    var bluetooth by remember { mutableStateOf(SystemProbe.bluetoothOn(context)) }
    var hotspot by remember { mutableStateOf(SystemProbe.hotspotOn(context)) }
    LaunchedEffect(poll) {
        if (!poll) return@LaunchedEffect
        while (true) {
            bluetooth = SystemProbe.bluetoothOn(context)
            hotspot = SystemProbe.hotspotOn(context)
            delay(3000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlyphIcon(Glyph.Bluetooth, if (bluetooth) Palette.Label else Palette.SecondaryLabel, 14.dp)
        if (hotspot == true) GlyphIcon(Glyph.Hotspot, Palette.Label, 14.dp)
    }
}

/**
 * How to move to the new version: "Download and Install" fetches the APK and opens the system
 * installer (Updates.install). For TVs whose firmware lets no app install another (see
 * Updates.Failure), and for copies older than the button, a QR code opens the website's update
 * page on a phone, with the install command for this TV to copy: typing it off the screen was
 * too much. The TV's address rides in the fragment, which the browser does not send.
 */
@Composable
private fun UpdatePage(vm: HomeViewModel, takeFocus: Boolean) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    DisposableEffect(Unit) { onDispose { Updates.resetInstall() } }
    val canInstall = remember { Updates.canInstall(context) }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        val ip = PhoneServer.lanAddress(context)
        val url = "https://aerial.qust.me/update/#v=${Updates.current}&f=${BuildConfig.FLAVOR}" + (ip?.let { "&tv=$it" } ?: "")
        qr = withContext(Dispatchers.Default) { PhoneServer.qr(url).asImageBitmap() }
    }
    Column {
        MenuRow(
            Glyph.ChevronLeft, stringResource(R.string.cc_update_title, Updates.available ?: Updates.current),
            focusRequester = if (canInstall) null else first,
            onClick = { vm.overlay = Overlay.ControlCenter(CcPage.Main) },
        )
        if (canInstall) {
            val state = Updates.install
            MenuRow(
                Glyph.Download,
                when (state) {
                    is Updates.Install.Downloading -> stringResource(R.string.cc_update_downloading, (state.fraction * 100).toInt())
                    Updates.Install.Waiting -> stringResource(R.string.cc_update_waiting)
                    else -> stringResource(R.string.cc_update_install)
                },
                focusRequester = first,
                onClick = { Updates.install(context) },
            )
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(10.dp))
            val status = when (val state = Updates.install) {
                Updates.Install.Waiting -> stringResource(R.string.cc_update_waiting)
                Updates.Install.Opened -> stringResource(R.string.cc_update_opened)
                Updates.Install.NeedsPermission -> stringResource(R.string.cc_update_permission)
                Updates.Install.NeedsStoragePermission -> stringResource(R.string.cc_update_storage_permission)
                is Updates.Install.Failed -> stringResource(
                    when (state.reason) {
                        Updates.Failure.Download -> R.string.cc_update_failed_download
                        Updates.Failure.Blocked -> R.string.cc_update_failed_blocked
                        Updates.Failure.NotOfficial -> R.string.cc_update_failed_signature
                        Updates.Failure.NotNewer -> R.string.cc_update_failed_older
                    },
                )
                else -> stringResource(R.string.cc_update_current, Updates.current)
            }
            BasicText(status, style = Type.Caption)
        }
        // Read when the page opens too: the check that found the version may have missed them.
        LaunchedEffect(Unit) { if (Updates.notes.isEmpty()) Updates.loadNotes() }
        Updates.notes.takeIf { it.isNotEmpty() }?.let { notes ->
            Spacer(Modifier.height(10.dp))
            UpdateNotes(notes)
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(104.dp).smoothBackground(Color.White, 12.dp).padding(8.dp)) {
                    qr?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize()) }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(stringResource(if (canInstall) R.string.cc_update_scan_else else R.string.cc_update_scan), style = Type.Body)
                    Spacer(Modifier.height(6.dp))
                    BasicText(stringResource(R.string.cc_update_keeps), style = Type.Caption)
                }
            }
        }
    }
}

/**
 * What the update brings, release by release. The lines are not controls: focused (Down from the
 * install button), Up and Down scroll it a few lines at a time, and past either end focus moves on
 * as from any row. The panel has room for about ten lines under the install button and above the
 * QR code; a bar on the right shows how much more there is.
 */
@Composable
private fun UpdateNotes(notes: List<ReleaseNotes>) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val step = with(LocalDensity.current) { 64.dp.toPx() }
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(140, easing = Motion.EaseOut), label = "notes-focus")
    val scrollable = scroll.maxValue > 0
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = glow }.smoothBackground(Palette.Fill, 12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 164.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val down = when (e.nativeKeyEvent.keyCode) {
                        NativeKeyEvent.KEYCODE_DPAD_DOWN -> true
                        NativeKeyEvent.KEYCODE_DPAD_UP -> false
                        else -> return@onKeyEvent false
                    }
                    if (if (down) scroll.value >= scroll.maxValue else scroll.value <= 0) return@onKeyEvent false
                    if (e.type == KeyEventType.KeyDown) {
                        Sounds.step()
                        scope.launch { scroll.animateScrollBy(if (down) step else -step, spring(dampingRatio = 1f, stiffness = 500f)) }
                    }
                    true
                }
                .focusProperties { canFocus = scrollable }
                .focusable()
                .drawWithContent {
                    drawContent()
                    if (scroll.maxValue <= 0) return@drawWithContent
                    // The scroll bar, inside the right padding.
                    val track = size.height - 16.dp.toPx()
                    val thumb = (track * size.height / (size.height + scroll.maxValue)).coerceAtLeast(12.dp.toPx())
                    val top = 8.dp.toPx() + (track - thumb) * scroll.value / scroll.maxValue
                    drawRoundRect(
                        if (focused) Palette.SecondaryLabel else Palette.TertiaryLabel,
                        topLeft = Offset(size.width - 6.dp.toPx(), top),
                        size = Size(2.5.dp.toPx(), thumb),
                        cornerRadius = CornerRadius(1.25.dp.toPx()),
                    )
                }
                .verticalScroll(scroll)
                .padding(start = 14.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            notes.forEachIndexed { i, release ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                BasicText(stringResource(R.string.cc_update_notes, release.version), style = Type.Callout.copy(color = Palette.Label))
                release.changes.forEach { line ->
                    Row(Modifier.padding(top = 4.dp)) {
                        BasicText("•", style = Type.Caption, modifier = Modifier.width(10.dp))
                        BasicText(line, style = Type.Caption, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * For a TV where Aerial was installed from the APK alone (a USB stick, an app store): it opens, but
 * Home, power-on and wake still go to the stock launcher (issue #213). The settings pages that can
 * fix that on the TV itself, where the TV has them, and a QR code to the website's page with this
 * TV's install command, which does all of it.
 */
@Composable
private fun SetupPage(vm: HomeViewModel, takeFocus: Boolean, onOpen: (android.content.Intent) -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    val guard = remember { SystemProbe.guardSettingsIntent(context) }
    val home = remember { SystemProbe.homeSettingsIntent(context) }
    val revival = remember { SystemProbe.revivalSettingsIntent(context) }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        val ip = PhoneServer.lanAddress(context)
        val url = "https://aerial.qust.me/update/#setup=1&v=${Updates.current}&f=${BuildConfig.FLAVOR}" + (ip?.let { "&tv=$it" } ?: "")
        qr = withContext(Dispatchers.Default) { PhoneServer.qr(url).asImageBitmap() }
    }
    Column {
        MenuRow(Glyph.ChevronLeft, stringResource(R.string.cc_setup_title), focusRequester = first, onClick = { vm.overlay = Overlay.ControlCenter(CcPage.Main) })
        BasicText(stringResource(R.string.cc_setup_body), style = Type.Caption, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        guard?.let { MenuRow(Glyph.Shield, stringResource(R.string.cc_setup_guard), onClick = { vm.whenUnlocked { onOpen(it) } }, trailing = stringResource(R.string.cc_setup_guard_where) + " ›") }
        home?.let { MenuRow(Glyph.Check, stringResource(R.string.cc_setup_home), onClick = { vm.whenUnlocked { onOpen(it) } }, trailing = "›") }
        revival?.let { MenuRow(Glyph.Moon, stringResource(R.string.cc_setup_revival), onClick = { vm.whenUnlocked { onOpen(it) } }, trailing = stringResource(R.string.cc_setup_revival_where) + " ›") }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp)) {
            Box(Modifier.size(104.dp).smoothBackground(Color.White, 12.dp).padding(8.dp)) {
                qr?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                BasicText(stringResource(R.string.cc_setup_scan), style = Type.Body)
                Spacer(Modifier.height(6.dp))
                BasicText(stringResource(R.string.cc_setup_scan_hint), style = Type.Caption)
            }
        }
    }
}

/**
 * 能源模式三档。车控把当前档位镜像到 Settings.Global（strCar1609），读完高亮；
 * 点一下就走 CarControl 的语音广播通道下发，车控收到后回写这个键。
 * 顺序照车里那排实体顺序：极限纯电、纯电优先、燃油优先（开车时最常用的在最左边）。
 * 三档平分整行宽度，原来挤在一行里"极限纯电"会被截成"极限纯"。
 */
@Composable
private fun EnergyModeRow(context: android.content.Context) {
    var mode by remember { mutableStateOf(CarControl.energyMode(context)) }
    LaunchedEffect(Unit) { mode = CarControl.energyMode(context) }
    Column {
        BasicText(
            stringResource(R.string.cc_energy_mode),
            style = Type.Caption.copy(color = Palette.SecondaryLabel),
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModePill(stringResource(R.string.cc_energy_ev_max), mode == CarControl.ENERGY_EV_MAX, Modifier.weight(1f)) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_EV_MAX); mode = CarControl.ENERGY_EV_MAX
            }
            ModePill(stringResource(R.string.cc_energy_ev_first), mode == CarControl.ENERGY_EV_FIRST, Modifier.weight(1f)) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_EV_FIRST); mode = CarControl.ENERGY_EV_FIRST
            }
            ModePill(stringResource(R.string.cc_energy_fuel_first), mode == CarControl.ENERGY_FUEL_FIRST, Modifier.weight(1f)) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_FUEL_FIRST); mode = CarControl.ENERGY_FUEL_FIRST
            }
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, modifier = modifier, focusedScale = 1.04f) { state ->
        // 选中原来用 Palette.Fill（约 18% 白），亮壁纸上几乎看不出选中哪档，改成接近实白 + 深色字。
        val bg by animateColorAsState(
            when {
                state.focused -> Palette.Focus
                selected -> Palette.Focus.copy(alpha = 0.85f)
                else -> Color.Transparent
            },
            tween(140, easing = Motion.EaseOut),
            label = "mode-pill-bg",
        )
        val fg = when {
            state.focused -> Palette.OnFocus
            selected -> Palette.OnFocus
            else -> Palette.SecondaryLabel
        }
        Box(
            Modifier.fillMaxWidth().height(38.dp).smoothBackground({ bg }, 19.dp)
                .then(if (state.focused) Modifier.border(2.dp, Color(0x33000000), RoundedCornerShape(19.dp)) else Modifier)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                label,
                modifier = Modifier.fillMaxWidth(),
                style = Type.Body.copy(color = fg, textAlign = TextAlign.Center),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 开关类按钮「关」时的颜色：实实在在的灰，别拿 60% 白去糊，糊在亮壁纸上还是像开着。 */
private val OffTint = Color(0xFF9A9AA2)

/** 控制中心面板宽度。一排三个按钮（3×70 + 2×10 间距）在 300dp 里放得下，也不占太多壁纸。 */
private val CcWidth = 300.dp

/** A round Control Center button: frosted at rest, white when focused. */
@Composable
private fun RoundButton(
    glyph: Glyph,
    label: String,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    /** 开关类按钮（蓝牙、网络、热点）现在开没开：true 亮成白色，false 灰下去；null 非开关，照原来画。 */
    active: Boolean? = null,
    /** 开着时按钮下面那行小字：连着的蓝牙设备名、连着的 Wi-Fi 名。 */
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, modifier = modifier, focusRequester = focusRequester, focusedScale = 1.1f) { state ->
        // 开着（或者正被选中）就画成实心白圆，跟选中态一样亮：几个开关同时开着，就同时亮几个。
        val lit = state.focused || active == true
        val bg by animateColorAsState(if (lit) Palette.Focus else Palette.Fill, tween(140, easing = Motion.EaseOut), label = "round-bg")
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp)) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).drawBehind { drawRect(bg) }
                    .then(if (state.focused) Modifier.border(2.dp, Palette.OnFocus.copy(alpha = 0.28f), CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                val tint = when {
                    lit -> Palette.OnFocus
                    active == false -> OffTint
                    else -> Palette.Label
                }
                GlyphIcon(glyph, tint, 20.dp)
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = Type.Caption.copy(
                    color = when {
                        state.focused -> Palette.Label
                        active == true -> Palette.Label
                        active == false -> OffTint
                        else -> Palette.SecondaryLabel
                    },
                    textAlign = TextAlign.Center,
                ),
            )
            subtitle?.let {
                BasicText(
                    it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = Type.Caption.copy(
                        color = Palette.SecondaryLabel, fontSize = 10.sp, textAlign = TextAlign.Center,
                    ),
                )
            }
        }
    }
}

/**
 * A Control Center slider: focus it, then Left and Right change the level, OK does [onClick].
 * Shared by volume and brightness so both feel identical. On a touch screen a tap does [onClick]
 * and a sideways drag steps the level, [steps] steps across the width of the row.
 */
@Composable
private fun SliderRow(
    glyph: Glyph,
    /** For a screen reader, which shows no glyph: "Volume", "Brightness". */
    label: String,
    level: Float,
    value: String,
    steps: Int,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    // Each step ticks, as focus does; a step past either end bumps instead. Read through state:
    // the drag handler below is made once and outlives this composition's values.
    val atLevel by rememberUpdatedState(level)
    val doStep by rememberUpdatedState(onStep)
    val step = { by: Int ->
        if ((by > 0 && atLevel >= 0.999f) || (by < 0 && atLevel <= 0.001f)) Sounds.limit() else Sounds.step()
        doStep(by)
    }
    val stepCount by rememberUpdatedState(steps.coerceAtLeast(1))
    Pressable(
        onClick = onClick,
        focusedScale = 1.03f,
        modifier = modifier.fillMaxWidth(),
        label = label,
        onKey = { e ->
            val code = e.nativeKeyEvent.keyCode
            if (code != NativeKeyEvent.KEYCODE_DPAD_LEFT && code != NativeKeyEvent.KEYCODE_DPAD_RIGHT) return@Pressable false
            if (e.type == KeyEventType.KeyDown) step(if (code == NativeKeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
            true
        },
    ) { state ->
        val bg by animateColorAsState(if (state.focused) Palette.Focus else Palette.Fill, tween(140, easing = Motion.EaseOut), label = "slider-bg")
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        val fraction by animateFloatAsState(level, spring(dampingRatio = 1f, stiffness = 700f), label = "slider-level")
        Row(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    // The level only moves in the steps the system takes, so the drag is counted
                    // out in steps rather than set to an exact point.
                    var travelled = 0f
                    detectHorizontalDragGestures(onDragStart = { travelled = 0f }) { change, dx ->
                        change.consume()
                        travelled += dx
                        val pitch = size.width.toFloat() / stepCount
                        while (travelled >= pitch) { step(1); travelled -= pitch }
                        while (travelled <= -pitch) { step(-1); travelled += pitch }
                    }
                }
                .smoothBackground({ bg }, 14.dp).height(40.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlyphIcon(glyph, fg, 18.dp, level = level)
            Canvas(Modifier.weight(1f).height(6.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(fg.copy(alpha = 0.2f), cornerRadius = r)
                drawRoundRect(fg, size = Size(size.width * fraction, size.height), cornerRadius = r)
            }
            BasicText(
                value,
                style = Type.Headline.copy(color = fg, textAlign = TextAlign.End),
                modifier = Modifier.widthIn(min = 28.dp),
            )
        }
    }
}

@Composable
private fun VolumeRow(vm: HomeViewModel, returnTo: FocusRequester) {
    val volume = vm.volume
    // A sound system over HDMI-CEC holds the volume; the TV's own level stands still, so neither
    // it nor its mute is shown, and the steps still go to the sound system (issue #1562).
    SliderRow(
        label = stringResource(R.string.cc_volume),
        glyph = if (volume.muted && !volume.external) Glyph.SpeakerMuted else Glyph.Speaker,
        level = if (volume.muted || volume.external) 0f else volume.fraction,
        value = when {
            volume.external -> stringResource(R.string.cc_volume_external)
            volume.muted -> stringResource(R.string.cc_muted)
            else -> volume.level.toString()
        },
        steps = volume.max,
        onStep = vm::adjustVolume,
        modifier = Modifier.focusProperties { up = returnTo },
        onClick = vm::toggleMute,
    )
}

/** Reads the level every 700 ms while the brightness row is on screen. Neither the DLP light
 * engine nor the picture service announces a change, and the TV's own slider can be moved with the
 * panel still up, so nothing else would refresh either.
 *
 * Only the on-screen copy polls: the closed panel draws this page once at 1 %, so that its first
 * opening is not its first draw (ControlCenter's warm path), and a LaunchedEffect runs from there
 * too — that copy would read the picture service for a panel nobody can see.
 */
@Composable
private fun PollBrightness(vm: HomeViewModel, laser: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val xgimi = remember { SystemProbe.xgimiBrightnessLevel() != null }
    LaunchedEffect(xgimi, laser, enabled) {
        if (!enabled || (!xgimi && !laser)) return@LaunchedEffect
        // XGIMI's Boost is discovered once, before the first poll; it has no saying on a laser set.
        if (xgimi) vm.discoverBrightnessBoost()
        while (isActive) {
            delay(700)
            vm.refreshBrightness()
        }
    }
}

/**
 * Brightness where Aerial may change it; otherwise a row that opens the TV's picture settings, and
 * says so: a bare "Brightness" with no slider read as broken (Vidda 85V1F-S, FFalcon, issue #130).
 */
@Composable
private fun BrightnessRow(vm: HomeViewModel, laser: Boolean) {
    val context = LocalContext.current
    // XGIMI (GMUI): the real brightness is the DLP light-engine level. It reads through the HAL
    // class (SystemProbe.xgimiBrightnessLevel) and, on this firmware, writes through it too, so the
    // row is a slider of the light engine's own levels (1..10) rather than a percentage of the
    // system setting that moves nothing. [laser] comes from the page: it is the light source's own
    // 0..10 level, which the system setting does not move either.
    val xgimi = remember { SystemProbe.xgimiBrightnessLevel() != null }
    val level = vm.brightness
    if (level == null) {
        MenuRow(Glyph.Sun, stringResource(R.string.cc_brightness), onClick = {
            vm.overlay = Overlay.None
            SystemProbe.openPictureSettings(context)
        }, trailing = stringResource(R.string.cc_brightness_in_settings) + " ›")
    } else {
        SliderRow(
            label = stringResource(R.string.cc_brightness),
            glyph = Glyph.Sun,
            level = level,
            // A laser set's level is 11 notches of its own, not a percentage of anything: show the
            // notch, the number the TV's own slider shows (4, not 40).
            value = when {
                vm.brightnessBoost == true -> "10+"
                laser -> Math.round(level * HisenseLaserPanel.LEVEL_MAX).toString()
                else -> Math.round(level * 100).toString()
            },
            // Brightness.adjust moves 5% a step, and stops at 1%; XGIMI steps its own levels and a
            // Hisense laser set its own 11 notches. Only the drag pitch follows this; a key is one
            // step either way.
            steps = when {
                laser -> HisenseLaserPanel.LEVEL_MAX
                xgimi -> SystemProbe.xgimiBrightnessMax
                else -> 20
            },
            onStep = vm::adjustBrightness,
            onClick = {},
        )
    }
}

@Composable
private fun InputsPage(
    vm: HomeViewModel,
    takeFocus: Boolean,
    focusInputSettings: Boolean,
    onOpen: (android.content.Intent) -> Unit,
) {
    val first = remember { FocusRequester() }
    val settings = remember { FocusRequester() }
    val shown = vm.shownSources
    LaunchedEffect(takeFocus, focusInputSettings) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        val target = if ((focusInputSettings || shown.isEmpty()) && vm.sources.isNotEmpty()) settings else first
        runCatching { target.requestFocus() }
    }
    Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
        MenuRow(Glyph.ChevronLeft, stringResource(R.string.cc_inputs), onClick = { vm.overlay = Overlay.ControlCenter(CcPage.Main) })
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            BasicText(stringResource(R.string.cc_no_inputs), style = Type.Callout, modifier = Modifier.padding(14.dp))
        }
        val connected = stringResource(R.string.input_connected)
        shown.forEachIndexed { i, source ->
            MenuRow(
                glyph = when (source.kind) {
                    SourceKind.Hdmi, SourceKind.DisplayPort -> Glyph.Hdmi
                    SourceKind.Tuner -> Glyph.Antenna
                    SourceKind.Av -> Glyph.Av
                    SourceKind.Usb -> Glyph.Usb
                    SourceKind.Other -> Glyph.Input
                },
                text = source.label,
                // What the owner named the input on its tile, else what HDMI-CEC reports.
                trailing = SourceLooks.of(source.id)?.let { it.name ?: it.device?.let { d -> stringResource(d.label) } }
                    ?: source.deviceName ?: if (source.connected) connected else null,
                focusRequester = if (i == 0) first else null,
                onClick = { onOpen(source.intent) },
            )
        }
        // Switching is this page's one job; what Aerial does with the inputs is a page further in.
        if (vm.sources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            MenuRow(
                Glyph.Gear, stringResource(R.string.cc_inputs_settings),
                onClick = { vm.overlay = Overlay.ControlCenter(CcPage.InputSettings) },
                focusRequester = settings,
            )
        }
    }
}

/**
 * What Aerial does with the inputs: which ones are tiles on Home (any number) and which one the
 * TV starts on (one, or none). Kept apart from the list that switches inputs.
 */
@Composable
private fun InputSettingsPage(vm: HomeViewModel, takeFocus: Boolean) {
    val first = remember { FocusRequester() }
    LaunchedEffect(takeFocus) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    fun name(source: app.orchard.tv.system.TvSource) = source.deviceName?.let { "${source.label} · $it" } ?: source.label
    Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
        MenuRow(Glyph.ChevronLeft, stringResource(R.string.cc_inputs_settings), onClick = {
            vm.overlay = Overlay.ControlCenter(CcPage.Inputs, focusInputSettings = true)
        })

        val shown = vm.shownSources
        // Which inputs the list has: firmwares list ports the TV does not have (issue #279).
        Spacer(Modifier.height(10.dp))
        BasicText(stringResource(R.string.cc_inputs_list), style = Type.Callout, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
        vm.sources.forEachIndexed { i, source ->
            val listed = source.id !in AerialSettings.hiddenSources
            ChoiceRow(
                text = name(source),
                selected = listed,
                focusRequester = if (i == 0) first else null,
                onClick = { vm.setSourceHidden(source, listed) },
            )
        }
        BasicText(
            stringResource(R.string.cc_inputs_list_hint),
            style = Type.Caption,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
        )

        Spacer(Modifier.height(18.dp))
        BasicText(stringResource(R.string.cc_inputs_pin), style = Type.Callout, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
        shown.forEach { source ->
            val pinned = source.id in AerialSettings.pinnedSources
            ChoiceRow(
                text = name(source),
                selected = pinned,
                focusRequester = null,
                onClick = { vm.setSourcePinned(source, !pinned) },
            )
        }
        BasicText(
            stringResource(R.string.cc_inputs_pin_hint),
            style = Type.Caption,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
        )

        Spacer(Modifier.height(18.dp))
        BasicText(stringResource(R.string.cc_inputs_boot), style = Type.Callout, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
        ChoiceRow(
            text = stringResource(R.string.cc_inputs_boot_none),
            selected = !AerialSettings.hasBootTarget,
            focusRequester = null,
            onClick = { vm.chooseBootTarget() },
        )
        // An app is chosen from its tile's menu; here it only shows, and "nothing" clears it.
        AerialSettings.bootApp?.let { pkg ->
            ChoiceRow(
                text = vm.entry(pkg)?.label ?: pkg,
                selected = true,
                focusRequester = null,
                onClick = {},
            )
        }
        shown.forEach { source ->
            ChoiceRow(
                text = name(source),
                selected = source.id == AerialSettings.bootSource,
                focusRequester = null,
                onClick = { vm.chooseBootTarget(sourceId = source.id) },
            )
        }
        BasicText(
            stringResource(R.string.cc_inputs_boot_hint),
            style = Type.Caption,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
        )

        // A device switching itself on over HDMI-CEC takes the TV (issue #1020); off unless chosen.
        Spacer(Modifier.height(18.dp))
        BasicText(stringResource(R.string.cc_inputs_cec), style = Type.Callout, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
        ChoiceRow(stringResource(R.string.st_on), AerialSettings.cecSwitch, null) { AerialSettings.chooseCecSwitch(true) }
        ChoiceRow(stringResource(R.string.st_off), !AerialSettings.cecSwitch, null) { AerialSettings.chooseCecSwitch(false) }
        BasicText(
            stringResource(R.string.cc_inputs_cec_hint),
            style = Type.Caption,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
        )
    }
}

/** A row in a list of choices: the chosen one carries a check, as in tvOS settings. */
@Composable
private fun ChoiceRow(text: String, selected: Boolean, focusRequester: FocusRequester?, onClick: () -> Unit) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1.03f, modifier = Modifier.fillMaxWidth()) { state ->
        val bg by animateColorAsState(if (state.focused) Palette.Focus else Color.Transparent, tween(140, easing = Motion.EaseOut), label = "choice-bg")
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.fillMaxWidth().smoothBackground({ bg }, 12.dp).height(44.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(text, style = Type.Body.copy(color = fg), modifier = Modifier.weight(1f))
            if (selected) GlyphIcon(Glyph.Check, fg, 16.dp)
        }
    }
}

/**
 * 射频开关是异步的：车机收到「关」还没走完时收到的「开」会被直接丢掉，于是要点第二次才生效。
 * 点完隔 1.5 秒回读，没到位就再补一次，最多补三次。
 */
private suspend fun holdRadio(want: Boolean, read: () -> Boolean, write: () -> Unit) {
    repeat(3) {
        kotlinx.coroutines.delay(1500)
        if (read() == want) return
        write()
    }
}
