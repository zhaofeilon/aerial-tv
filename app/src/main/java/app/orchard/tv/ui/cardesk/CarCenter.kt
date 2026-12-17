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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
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
import java.util.Locale

private val TileW = 140.dp
private val GlassPanel = Color(0x14FFFFFF)
private val PanelStroke = Color(0x24FFFFFF)
private val SoftText = Color(0xB3FFFFFF)
private val AccentBlue = Color(0xFF4FA3FF)

/**
 * 主屏幕单指下滑打开的 CarDesk 风格控制中心：
 * - 左侧「车辆控制」：点按执行车控；「编辑」里可勾选显示全部 CarShortcuts（默认全选）。
 * - 右侧「胎压」：2×2 显示左前/右前/左后/右后胎压与温度（来自车机 logcat TPMSBean）。
 * - 整屏为深色半透明玻璃，不是纯白面板。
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

    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            return@LaunchedEffect
        }
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220, easing = Motion.EaseOut)) +
            slideInVertically(tween(260, easing = Motion.EaseOut)) { -it / 5 },
        exit = fadeOut(tween(160, easing = Motion.EaseOut)) +
            slideOutVertically(tween(180, easing = Motion.EaseOut)) { -it / 5 },
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .consumeTaps()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xC4141A24), Color(0xD6090C12), Color(0xE006090D)),
                    ),
                ),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                // 顶栏
                Row(
                    Modifier.fillMaxWidth(),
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
                    BasicText("车辆控制 · 胎压", style = Type.Callout.copy(color = SoftText))
                    Spacer(Modifier.weight(1f))
                    CenterPill(
                        text = if (editing) "完成" else "编辑",
                        glyph = if (editing) Glyph.Check else Glyph.Pencil,
                        active = editing,
                        requester = firstFocus,
                        onClick = {
                            editing = !editing
                            if (!editing) tick++
                        },
                    )
                    CenterPill(
                        text = "桌面设置",
                        glyph = Glyph.Gear,
                        onClick = onSettings,
                    )
                    CenterPill(
                        text = "关闭",
                        glyph = Glyph.ChevronLeft,
                        onClick = onDismiss,
                    )
                }
                Spacer(Modifier.height(12.dp))

                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 左：车辆控制
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .background(GlassPanel)
                            .border(1.dp, PanelStroke, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText("车辆控制", style = Type.Title)
                            val shown = AerialSettings.carCenterControls.size
                            BasicText(
                                if (editing) "已显示 $shown / ${CarShortcuts.ALL.size}" else "$shown 项",
                                style = Type.Caption.copy(color = SoftText),
                            )
                            Spacer(Modifier.weight(1f))
                            if (editing) {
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
                        if (editing) {
                            BasicText(
                                "点按卡片勾选/取消；勾选的会显示在控制中心，顺序与 CarDesk 车控快捷键一致。",
                                Modifier.padding(top = 4.dp),
                                style = Type.Caption.copy(color = SoftText),
                            )
                        }
                        Spacer(Modifier.height(8.dp))

                        // 读一下 tick，点击车控/编辑后触发重组刷新高亮。
                        val refresh = tick
                        val shownIds = AerialSettings.carCenterControls
                        val groups = if (editing) {
                            CarShortcuts.GROUPS
                        } else {
                            CarShortcuts.GROUPS.map { (g, items) -> g to items.filter { it.id in shownIds } }
                                .filter { it.second.isNotEmpty() }
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(scroll),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (groups.isEmpty()) {
                                BasicText(
                                    "还没有显示任何车控。点顶部「编辑」勾选要显示的控制。",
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
                                for (row in items.chunked(4)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        for (s in row) {
                                            val on = s.toggle && CarShortcuts.isOn(context, s.id)
                                            val picked = s.id in shownIds
                                            CenterTile(
                                                shortcut = s,
                                                on = on,
                                                editing = editing,
                                                picked = picked,
                                                modifier = Modifier.width(TileW).height(68.dp),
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

                    // 右：胎压
                    TirePanel(
                        Modifier
                            .width(274.dp)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterPill(
    text: String,
    glyph: Glyph? = null,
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
        val shape = RoundedCornerShape(14.dp)
        val bg = when {
            state.focused -> Color(0x3DFFFFFF)
            active -> Color(0x554FA3FF)
            else -> Color(0x1FFFFFFF)
        }
        val stroke = when {
            state.focused -> Color(0xB3FFFFFF)
            active -> AccentBlue
            else -> Color(0x26FFFFFF)
        }
        Row(
            Modifier
                .clip(shape)
                .background(bg)
                .border(1.dp, stroke, shape)
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (glyph != null) GlyphIcon(glyph, Color.White, 16.dp)
            BasicText(text, style = Type.Body.copy(color = Color.White))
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
                .padding(horizontal = 10.dp, vertical = 5.dp),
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            GlyphIcon(shortcut.glyph, if (active) Color.White else SoftText, 19.dp)
            BasicText(
                shortcut.label,
                Modifier.weight(1f),
                style = Type.Body.copy(color = Color.White, fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (editing) {
                GlyphIcon(
                    if (picked) Glyph.Check else Glyph.EyeSlash,
                    if (picked) AccentBlue else SoftText,
                    14.dp,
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TireCard("左前", 0, reading, Modifier.weight(1f))
            TireCard("右前", 1, reading, Modifier.weight(1f))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(34.dp).height(1.dp).background(Color(0x26FFFFFF)))
                BasicText("▲ 车头", style = Type.Caption.copy(color = SoftText))
                Box(Modifier.width(34.dp).height(1.dp).background(Color(0x26FFFFFF)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            BasicText("漏气警告：${leakNames.joinToString("、")}", style = Type.Callout.copy(color = Palette.Red))
        } else if (lowNames.isNotEmpty()) {
            BasicText("胎压偏低：${lowNames.joinToString("、")}", style = Type.Callout.copy(color = Palette.Orange))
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
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                Modifier
                    .size(14.dp)
                    .border(3.dp, if (leak || low) accent else SoftText, CircleShape),
            )
            BasicText(label, style = Type.Caption.copy(color = SoftText))
            Spacer(Modifier.weight(1f))
            if (leak || low) {
                BasicText(
                    if (leak) "漏气" else "偏低",
                    style = Type.Caption.copy(color = accent),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(
                kpa?.let { String.format(Locale.US, "%.1f", it / 100f) } ?: "--",
                style = Type.LargeTitle.copy(color = if (leak || low) accent else Color.White),
            )
            Spacer(Modifier.width(3.dp))
            BasicText(
                "bar",
                Modifier.padding(bottom = 3.dp),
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
            Modifier.padding(top = 2.dp),
            style = Type.Caption.copy(color = SoftText),
        )
    }
}