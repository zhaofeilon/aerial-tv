package app.orchard.tv.ui.cardesk

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.cardesk.CarShortcut
import app.orchard.tv.cardesk.CarShortcuts
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.TirePressure
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private val GlassPanel = Color(0x14FFFFFF)
private val PanelStroke = Color(0x24FFFFFF)
private val SoftText = Color(0xB3FFFFFF)
private val AccentBlue = Color(0xFF4FA3FF)

/**
 * 主屏幕单指下滑打开的 CarDesk 风格控制中心：
 * - 左侧「车辆控制」只显示编辑里勾选的车控；「每行 − N +」可调每行数量（2–8 列）。
 * - 右侧 2×2 胎压卡片（左前/右前/左后/右后，来自车机 logcat TPMSBean）。
 * - 最右侧竖排按钮：编辑/完成、桌面设置、居中、返回。
 * - 按住顶部标题栏拖动可移动整个控制中心，位置会记住；整屏为深色半透明玻璃。
 */
@Composable
fun CarCenter(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val firstFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var posX by remember { mutableStateOf(AerialSettings.carCenterPosX) }
    var posY by remember { mutableStateOf(AerialSettings.carCenterPosY) }

    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            return@LaunchedEffect
        }
        posX = AerialSettings.carCenterPosX
        posY = AerialSettings.carCenterPosY
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
        // 定时刷新 WiFi / 蓝牙 / 热点等系统开关状态（热点异步生效）。
        while (true) {
            delay(1500)
            tick++
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = Motion.EaseOut)) +
            slideInVertically(tween(260, easing = Motion.EaseOut)) { -it / 5 },
        exit = fadeOut(tween(160, easing = Motion.EaseOut)) +
            slideOutVertically(tween(180, easing = Motion.EaseOut)) { -it / 5 },
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .consumeTaps()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x8A101722), Color(0x99070A0F)),
                    ),
                ),
        ) {
            val density = LocalDensity.current
            // 浮动面板：留出可拖动空间，位置按屏幕可用余量归一化保存（0.5 = 居中）。
            val panelW = maxWidth * 0.88f
            val panelH = maxHeight * 0.82f
            val slackPx = with(density) { (maxWidth - panelW).toPx() }.coerceAtLeast(1f)
            val slackYPx = with(density) { (maxHeight - panelH).toPx() }.coerceAtLeast(1f)

            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            ((posX - 0.5f) * slackPx).roundToInt(),
                            ((posY - 0.5f) * slackYPx).roundToInt(),
                        )
                    }
                    .width(panelW)
                    .height(panelH)
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xBA141A24), Color(0xD6090C12)),
                        ),
                    )
                    .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(26.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    // 顶栏：按住空白处拖动整个控制中心。
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(slackPx, slackYPx) {
                                detectDragGestures(
                                    onDragEnd = { AerialSettings.chooseCarCenterPos(posX, posY) },
                                    onDragCancel = { AerialSettings.chooseCarCenterPos(posX, posY) },
                                ) { change, drag ->
                                    change.consume()
                                    posX = (posX + drag.x / slackPx).coerceIn(0f, 1f)
                                    posY = (posY + drag.y / slackYPx).coerceIn(0f, 1f)
                                }
                            }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(AccentBlue),
                        )
                        BasicText("控制中心", style = Type.LargeTitle)
                        Spacer(Modifier.width(4.dp))
                        BasicText("按住顶栏拖动位置", style = Type.Caption.copy(color = SoftText))
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 左：车辆控制
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(20.dp))
                                .background(GlassPanel)
                                .border(1.dp, PanelStroke, RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            val columns = AerialSettings.carCenterColumns
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                BasicText("车辆控制", style = Type.Title)
                                BasicText(
                                    "${AerialSettings.carCenterControls.size} 项",
                                    style = Type.Caption.copy(color = SoftText),
                                )
                                Spacer(Modifier.weight(1f))
                                BasicText("每行", style = Type.Caption.copy(color = SoftText))
                                CenterMiniPill("−") {
                                    AerialSettings.chooseCarCenterColumns(columns - 1)
                                    tick++
                                }
                                BasicText(
                                    "$columns",
                                    style = Type.Body.copy(color = Color.White),
                                )
                                CenterMiniPill("+") {
                                    AerialSettings.chooseCarCenterColumns(columns + 1)
                                    tick++
                                }
                            }
                            if (editing) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    BasicText(
                                        "点按卡片勾选，勾选的才显示",
                                        Modifier.weight(1f),
                                        style = Type.Caption.copy(color = SoftText),
                                    )
                                    CenterMiniPill("全选") {
                                        AerialSettings.updateCarCenterControls(CarShortcuts.ALL.map { it.id })
                                        tick++
                                    }
                                    CenterMiniPill("清空") {
                                        AerialSettings.updateCarCenterControls(emptyList())
                                        tick++
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))

                            // 读一下 tick，点击车控/编辑后触发重组刷新高亮。
                            val refresh = tick
                            val shownIds = AerialSettings.carCenterControls
                            val cols = AerialSettings.carCenterColumns
                            val groups = if (editing) {
                                CarShortcuts.GROUPS
                            } else {
                                CarShortcuts.GROUPS.map { (g, items) -> g to items.filter { it.id in shownIds } }
                                    .filter { it.second.isNotEmpty() }
                            }
                            BoxWithConstraints(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) {
                                val gap = 8.dp
                                val tileW = ((maxWidth - gap * (cols - 1)) / cols).coerceAtLeast(56.dp)
                                val compact = cols >= 5
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(scroll),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (groups.isEmpty()) {
                                        BasicText(
                                            "还没有勾选任何车控。点右侧「编辑」勾选要显示的控制。",
                                            Modifier.padding(top = 16.dp),
                                            style = Type.Body.copy(color = SoftText),
                                        )
                                    }
                                    for ((group, items) in groups) {
                                        BasicText(
                                            group,
                                            Modifier.padding(top = 4.dp, bottom = 1.dp),
                                            style = Type.Caption.copy(color = SoftText, letterSpacing = 1.sp),
                                        )
                                        for (row in items.chunked(cols)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                                for (s in row) {
                                                    val on = s.toggle && CarShortcuts.isOn(context, s.id)
                                                    val picked = s.id in shownIds
                                                    CenterTile(
                                                        shortcut = s,
                                                        on = on,
                                                        editing = editing,
                                                        picked = picked,
                                                        compact = compact,
                                                        modifier = Modifier.width(tileW).height(62.dp),
                                                        onClick = {
                                                            if (editing) {
                                                                AerialSettings.toggleCarCenterControl(s.id)
                                                                tick++
                                                            } else {
                                                                val ok = CarShortcuts.execute(context, s.id)
                                                                tick++
                                                                val nowOn = s.toggle && CarShortcuts.isOn(context, s.id)
                                                                val label = if (s.toggle) "${s.label} ${if (nowOn) "已开" else "已关"}" else s.label
                                                                runCatching {
                                                                    Toast.makeText(
                                                                        context,
                                                                        if (ok) "已发送：$label" else "发送失败：$label",
                                                                        Toast.LENGTH_SHORT,
                                                                    ).show()
                                                                }
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (refresh < 0) Spacer(Modifier.height(1.dp))
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                        }

                        // 右：胎压
                        TirePanel(
                            Modifier
                                .width(230.dp)
                                .fillMaxHeight(),
                        )

                        // 最右侧：编辑 / 设置 / 居中 / 返回
                        Column(
                            Modifier
                                .width(58.dp)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            RailButton(
                                text = if (editing) "完成" else "编辑",
                                glyph = if (editing) Glyph.Check else Glyph.Pencil,
                                active = editing,
                                requester = firstFocus,
                                onClick = {
                                    editing = !editing
                                    if (!editing) tick++
                                },
                            )
                            RailButton(
                                text = "设置",
                                glyph = Glyph.Gear,
                                onClick = onSettings,
                            )
                            RailButton(
                                text = "居中",
                                glyph = Glyph.Move,
                                onClick = {
                                    posX = 0.5f
                                    posY = 0.5f
                                    AerialSettings.chooseCarCenterPos(0.5f, 0.5f)
                                },
                            )
                            RailButton(
                                text = "返回",
                                glyph = Glyph.ChevronLeft,
                                onClick = onDismiss,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailButton(
    text: String,
    glyph: Glyph,
    active: Boolean = false,
    requester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    Pressable(
        onClick = onClick,
        focusRequester = requester,
        focusedScale = 1.05f,
        label = text,
    ) { state ->
        val shape = RoundedCornerShape(16.dp)
        val bg = when {
            state.focused -> Color(0x3DFFFFFF)
            active -> Color(0x554FA3FF)
            else -> Color(0x1FFFFFFF)
        }
        val stroke = when {
            state.focused -> Color(0xB3FFFFFF)
            active -> AccentBlue
            else -> Color(0x24FFFFFF)
        }
        Column(
            Modifier
                .width(58.dp)
                .height(60.dp)
                .clip(shape)
                .background(bg)
                .border(1.dp, stroke, shape),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            GlyphIcon(glyph, Color.White, 20.dp)
            Spacer(Modifier.height(4.dp))
            BasicText(text, style = Type.Caption.copy(color = Color.White), maxLines = 1)
        }
    }
}

@Composable
private fun CenterMiniPill(text: String, onClick: () -> Unit) {
    Pressable(onClick = onClick, focusedScale = 1.05f, label = text) { state ->
        val shape = RoundedCornerShape(10.dp)
        Box(
            Modifier
                .clip(shape)
                .background(if (state.focused) Color(0x3DFFFFFF) else Color(0x1FFFFFFF))
                .border(1.dp, if (state.focused) Color(0xB3FFFFFF) else Color(0x22FFFFFF), shape)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(text, style = Type.Caption.copy(color = Color.White))
        }
    }
}

@Composable
private fun CenterTile(
    shortcut: CarShortcut,
    on: Boolean,
    editing: Boolean,
    picked: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Pressable(
        onClick = onClick,
        modifier = modifier,
        focusedScale = 1.045f,
        label = shortcut.label,
    ) { state ->
        val shape = RoundedCornerShape(14.dp)
        val active = if (editing) picked else on
        val bg = when {
            state.focused -> Color(0x38FFFFFF)
            active -> Color(0x4D2F7BFF)
            else -> Color(0x1AFFFFFF)
        }
        val stroke = when {
            state.focused -> Color(0xCCFFFFFF)
            active -> AccentBlue
            else -> Color(0x20FFFFFF)
        }
        Row(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(bg)
                .border(1.dp, stroke, shape)
                .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = if (compact) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp),
        ) {
            GlyphIcon(
                shortcut.glyph,
                if (active) Color.White else SoftText,
                if (compact) 16.dp else 19.dp,
            )
            BasicText(
                shortcut.label,
                Modifier.weight(1f),
                style = Type.Body.copy(color = Color.White, fontSize = if (compact) 11.5.sp else 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (editing) {
                GlyphIcon(
                    if (picked) Glyph.Check else Glyph.EyeSlash,
                    if (picked) AccentBlue else SoftText,
                    if (compact) 12.dp else 14.dp,
                )
            }
        }
    }
}

@Composable
private fun TirePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reading = TirePressure.reading
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText("胎压", style = Type.Title)
            Spacer(Modifier.weight(1f))
            BasicText("实时", style = Type.Caption.copy(color = SoftText))
        }
        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TireCard("左前", 0, reading, Modifier.weight(1f))
            TireCard("右前", 1, reading, Modifier.weight(1f))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(24.dp).height(1.dp).background(Color(0x26FFFFFF)))
                BasicText("▲ 车头", style = Type.Caption.copy(color = SoftText))
                Box(Modifier.width(24.dp).height(1.dp).background(Color(0x26FFFFFF)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TireCard("左后", 2, reading, Modifier.weight(1f))
            TireCard("右后", 3, reading, Modifier.weight(1f))
        }

        Spacer(Modifier.weight(1f))
        val leakNames = buildList {
            if (reading.leak.getOrNull(0) == true) add("左前")
            if (reading.leak.getOrNull(1) == true) add("右前")
            if (reading.leak.getOrNull(2) == true) add("左后")
            if (reading.leak.getOrNull(3) == true) add("右后")
        }
        val lowNames = buildList {
            if (reading.isLow(0)) add("左前")
            if (reading.isLow(1)) add("右前")
            if (reading.isLow(2)) add("左后")
            if (reading.isLow(3)) add("右后")
        }
        if (leakNames.isNotEmpty()) {
            BasicText("漏气警告：${leakNames.joinToString("、")}", style = Type.Caption.copy(color = Palette.Red))
        } else if (lowNames.isNotEmpty()) {
            BasicText("胎压偏低：${lowNames.joinToString("、")}", style = Type.Caption.copy(color = Palette.Orange))
        }
        if (!reading.hasData) {
            if (!TirePressure.canRead(context)) {
                BasicText("未读取到胎压", style = Type.Callout.copy(color = SoftText))
                BasicText(
                    "需要日志读取权限：adb shell pm grant app.orchard.tv android.permission.READ_LOGS",
                    Modifier.padding(top = 2.dp),
                    style = Type.Caption.copy(color = SoftText),
                )
            } else {
                BasicText("等待车机胎压数据…", style = Type.Callout.copy(color = SoftText))
            }
        } else {
            BasicText(
                "单位 bar · 来自车机 TPMS",
                style = Type.Caption.copy(color = SoftText),
            )
        }
    }
}

@Composable
private fun TireCard(label: String, pos: Int, reading: TirePressure.Reading, modifier: Modifier = Modifier) {
    val kpa = reading.pressKpa.getOrNull(pos)
    val temp = reading.tempC.getOrNull(pos)
    val leak = reading.leak.getOrNull(pos) == true
    val low = reading.isLow(pos)
    val accent = when {
        leak -> Palette.Red
        low -> Palette.Orange
        else -> AccentBlue
    }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (leak || low) Color(0x26FF453A) else Color(0x12FFFFFF))
            .border(1.dp, if (leak || low) accent.copy(alpha = 0.75f) else Color(0x1FFFFFFF), shape)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                Modifier
                    .size(12.dp)
                    .border(2.5.dp, if (leak || low) accent else SoftText, CircleShape),
            )
            BasicText(label, style = Type.Caption.copy(color = SoftText), maxLines = 1)
            Spacer(Modifier.weight(1f))
            if (leak || low) {
                BasicText(
                    if (leak) "漏气" else "偏低",
                    style = Type.Caption.copy(color = accent),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(
                kpa?.let { String.format(Locale.US, "%.1f", it / 100f) } ?: "--",
                style = Type.Title.copy(color = if (leak || low) accent else Color.White, fontSize = 21.sp),
            )
            Spacer(Modifier.width(2.dp))
            BasicText(
                "bar",
                Modifier.padding(bottom = 2.dp),
                style = Type.Caption.copy(color = SoftText),
            )
        }
        BasicText(
            when {
                kpa != null && temp != null -> "$kpa kPa · $temp°C"
                kpa != null -> "$kpa kPa"
                temp != null -> "$temp°C"
                else -> "暂无数据"
            },
            Modifier.padding(top = 1.dp),
            style = Type.Caption.copy(color = SoftText),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}