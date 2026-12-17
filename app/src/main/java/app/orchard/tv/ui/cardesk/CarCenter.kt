package app.orchard.tv.ui.cardesk

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.cardesk.CarShortcut
import app.orchard.tv.cardesk.CarShortcuts
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.AppFreezer
import app.orchard.tv.system.CarControl
import app.orchard.tv.system.LaunchFallback
import app.orchard.tv.system.MemoryCleaner
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.system.TirePressure
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val TileH = 62.dp
private val RowGap = 8.dp
private val VGap = 6.dp
private val GlassPanel = Color(0x14FFFFFF)
private val PanelStroke = Color(0x24FFFFFF)
private val SoftText = Color(0xB3FFFFFF)
private val AccentBlue = Color(0xFF4FA3FF)

/**
 * 主屏幕单指下滑打开的全屏 CarDesk 风格控制中心：
 * - 顶栏左上角一排：编辑/完成、桌面设置、返回；右侧跟「控制中心」标题。
 * - 左侧「车辆控制」平铺全部快捷按钮（无分类）；只显示编辑里勾选的，可调每行数量 2–8 列。
 * - 编辑模式下：点卡片勾选/取消，拖动已选卡片调整顺序（自定义位置）。
 * - 右侧「胎压」：2×2 显示左前/右前/左后/右后胎压与温度。
 * - 整屏为深色半透明玻璃，半透明背景 + 满屏布局。
 */
@Composable
fun CarCenter(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var showWhitelist by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var adbRunning by remember { mutableStateOf(false) }
    var adbMessage by remember { mutableStateOf<String?>(null) }
    val actionScope = rememberCoroutineScope()
    BackHandler(enabled = visible) {
        if (showWhitelist) showWhitelist = false else onDismiss()
    }
    val firstFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragTarget by remember { mutableStateOf<Int?>(null) }
    var gridCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(visible) {
        if (!visible) {
            editing = false
            draggingId = null
            dragTarget = null
            return@LaunchedEffect
        }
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
        Box(
            Modifier
                .fillMaxSize()
                .consumeTaps()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xDE121821), Color(0xF2080B11)),
                    ),
                ),
        ) {
            // 空白处上划返回桌面；放在内容下层，只接管没被按钮/网格吃掉的空白区域触摸。
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(visible) {
                        if (!visible) return@pointerInput
                        var totalDy = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDy = 0f },
                            onDragCancel = { totalDy = 0f },
                            onVerticalDrag = { change, dy ->
                                totalDy += dy
                                change.consume()
                            },
                            onDragEnd = {
                                if (totalDy <= -90.dp.toPx()) onDismiss()
                                totalDy = 0f
                            },
                        )
                    },
            )
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 左侧竖排：编辑/完成、桌面设置、返回、一键ADB，以及编辑模式下的每行/全选/清空。
                Column(
                    Modifier
                        .width(104.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CenterSideButton(
                        text = if (editing) "完成" else "编辑",
                        glyph = if (editing) Glyph.Check else Glyph.Pencil,
                        active = editing,
                        requester = firstFocus,
                        onClick = {
                            editing = !editing
                            draggingId = null
                            dragTarget = null
                            if (!editing) tick++
                        },
                    )
                    CenterSideButton(
                        text = "桌面设置",
                        glyph = Glyph.Gear,
                        onClick = onSettings,
                    )
                    CenterSideButton(
                        text = "返回",
                        glyph = Glyph.ChevronLeft,
                        onClick = onDismiss,
                    )
                    CenterSideButton(
                        text = if (adbRunning) "ADB中…" else "一键ADB",
                        glyph = Glyph.Power,
                        enabled = !adbRunning,
                        onClick = {
                            if (!adbRunning) {
                                adbRunning = true
                                adbMessage = null
                                actionScope.launch {
                                    val res = withContext(Dispatchers.IO) { AppFreezer.oneClickAdb(context) }
                                    adbRunning = false
                                    if (res.isSuccess) {
                                        TirePressure.stop()
                                        TirePressure.start()
                                        adbMessage = "胎压/冻结授权完成"
                                        runCatching { Toast.makeText(context, "ADB 授权成功：胎压可读，冻结可用", Toast.LENGTH_SHORT).show() }
                                    } else {
                                        adbMessage = res.exceptionOrNull()?.message ?: "ADB 执行失败"
                                        runCatching { Toast.makeText(context, "ADB 执行失败：${adbMessage?.take(80)}", Toast.LENGTH_LONG).show() }
                                    }
                                    tick++
                                }
                            }
                        },
                    )
                    if (adbMessage != null) {
                        BasicText(
                            adbMessage ?: "",
                            style = Type.Caption.copy(color = SoftText, textAlign = TextAlign.Center),
                            maxLines = 3,
                        )
                    }
                    if (editing) {
                        Spacer(Modifier.height(2.dp))
                        BasicText("每行数量", style = Type.Caption.copy(color = SoftText))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CenterMiniPill("−") {
                                AerialSettings.chooseCarCenterColumns(AerialSettings.carCenterColumns - 1)
                                tick++
                            }
                            BasicText(
                                "${AerialSettings.carCenterColumns}",
                                style = Type.Body.copy(color = Color.White),
                            )
                            CenterMiniPill("+") {
                                AerialSettings.chooseCarCenterColumns(AerialSettings.carCenterColumns + 1)
                                tick++
                            }
                        }
                        CenterSideButton(
                            text = "全选",
                            glyph = Glyph.Check,
                            onClick = {
                                AerialSettings.updateCarCenterControls(CarShortcuts.ALL.map { it.id })
                                tick++
                            },
                        )
                        CenterSideButton(
                            text = "清空",
                            glyph = Glyph.Trash,
                            onClick = {
                                AerialSettings.updateCarCenterControls(emptyList())
                                tick++
                            },
                        )
                    }
                }

                // 右侧主区域：标题 + 系统/内存/胎压 + 车辆控制网格。
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(AccentBlue),
                        )
                        BasicText("控制中心", style = Type.LargeTitle)
                        Spacer(Modifier.weight(1f))
                        BasicText(
                            if (editing) "点选显示项，拖动已选卡片调整位置" else "下滑打开 · 左下胎压实时显示",
                            style = Type.Caption.copy(color = SoftText),
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                    // 左：系统开关 + 内存清理 + 胎压（三块竖排，胎压自适应剩余高度）
                    Column(
                        Modifier
                            .width(274.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SystemPanel()
                        MemoryPanel(onWhitelist = { showWhitelist = true })
                        TirePanel(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }

                    // 右：车辆控制（扁平网格，无分类）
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
                        val gridAll = CarShortcuts.ALL
                        val shownIds = AerialSettings.carCenterControls
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicText("车辆控制", style = Type.Title)
                            BasicText(
                                "${shownIds.size} 项",
                                style = Type.Caption.copy(color = SoftText),
                            )
                            Spacer(Modifier.weight(1f))
                            if (editing) {
                                BasicText(
                                    "点按勾选/取消 · 拖动已选卡片排序",
                                    style = Type.Caption.copy(color = SoftText),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))

                        // 读一下 tick，点击车控/编辑后触发重组刷新高亮。
                        val refresh = tick
                        val cols = AerialSettings.carCenterColumns
                        // 扁平顺序：已选按自定义顺序在前，未选（仅编辑时）按默认顺序排在后面。
                        val selected = shownIds.mapNotNull { CarShortcuts.byId(it) }
                        val unselected = if (editing) {
                            gridAll.filter { it.id !in shownIds }
                        } else emptyList()
                        val itemsFlat = selected + unselected

                        BoxWithConstraints(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            val density = LocalDensity.current
                            val tileW = ((maxWidth - RowGap * (cols - 1)) / cols).coerceAtLeast(56.dp)
                            val compact = cols >= 5
                            val pitchX = with(density) { (tileW + RowGap).toPx() }.coerceAtLeast(1f)
                            val pitchY = with(density) { (TileH + VGap).toPx() }.coerceAtLeast(1f)
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .onGloballyPositioned { gridCoords = it }
                                    .verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(VGap),
                            ) {
                                if (itemsFlat.isEmpty()) {
                                    BasicText(
                                        "还没有勾选任何车控。点左上角「编辑」勾选要显示的控制。",
                                        Modifier.padding(top = 16.dp),
                                        style = Type.Body.copy(color = SoftText),
                                    )
                                }
                                itemsFlat.chunked(cols).forEachIndexed { rowIdx, row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(RowGap)) {
                                        row.forEachIndexed { colIdx, s ->
                                            val flatIdx = rowIdx * cols + colIdx
                                            val on = s.toggle && CarShortcuts.isOn(context, s.id)
                                            val picked = s.id in shownIds
                                            key(s.id) {
                                                CenterTile(
                                                    shortcut = s,
                                                    on = on,
                                                    editing = editing,
                                                    picked = picked,
                                                    compact = compact,
                                                    dragging = draggingId == s.id,
                                                    dropTarget = draggingId != null && picked && dragTarget == flatIdx,
                                                    modifier = Modifier.width(tileW).height(TileH),
                                                    gridCoords = gridCoords,
                                                    onDragStart = {
                                                        if (editing && picked) {
                                                            draggingId = s.id
                                                            dragTarget = AerialSettings.carCenterControls.indexOf(s.id).takeIf { it >= 0 }
                                                        }
                                                    },
                                                    onDrag = { local ->
                                                        if (draggingId == s.id) {
                                                            val count = AerialSettings.carCenterControls.size
                                                            if (count > 0) {
                                                                val col = (local.x / pitchX).toInt().coerceIn(0, cols - 1)
                                                                val r = (local.y / pitchY).toInt().coerceAtLeast(0)
                                                                dragTarget = (r * cols + col).coerceIn(0, count - 1)
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val id = draggingId
                                                        val target = dragTarget
                                                        if (id != null && target != null) {
                                                            val current = AerialSettings.carCenterControls
                                                            val from = current.indexOf(id)
                                                            if (from >= 0 && current.isNotEmpty()) {
                                                                val next = current.toMutableList()
                                                                val moved = next.removeAt(from)
                                                                next.add(target.coerceIn(0, next.size), moved)
                                                                AerialSettings.updateCarCenterControls(next)
                                                            }
                                                        }
                                                        draggingId = null
                                                        dragTarget = null
                                                        tick++
                                                    },
                                                    onClick = {
                                                        if (editing) {
                                                            AerialSettings.toggleCarCenterControl(s.id)
                                                            tick++
                                                        } else {
                                                            CarShortcuts.execute(context, s.id)
                                                            tick++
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
                }
            }
            }
            if (showWhitelist) {
                WhitelistDialog(onDismiss = { showWhitelist = false })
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
        val shape = RoundedCornerShape(13.dp)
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
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (glyph != null) GlyphIcon(glyph, Color.White, 15.dp)
            BasicText(text, style = Type.Body.copy(color = Color.White))
        }
    }
}

@Composable
private fun CenterSideButton(
    text: String,
    glyph: Glyph? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    requester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    Pressable(
        onClick = { if (enabled) onClick() },
        modifier = Modifier.width(104.dp),
        enabled = enabled,
        focusRequester = requester,
        focusedScale = 1.04f,
        label = text,
    ) { state ->
        val shape = RoundedCornerShape(12.dp)
        val bg = when {
            !enabled -> Color(0x14FFFFFF)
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
                .fillMaxWidth()
                .height(34.dp)
                .clip(shape)
                .background(bg)
                .border(1.dp, stroke, shape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (glyph != null) {
                GlyphIcon(glyph, if (enabled) Color.White else SoftText, 14.dp)
                Spacer(Modifier.width(4.dp))
            }
            BasicText(
                text,
                style = Type.Caption.copy(color = if (enabled) Color.White else SoftText, fontSize = 12.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
    dragging: Boolean,
    dropTarget: Boolean,
    gridCoords: LayoutCoordinates?,
    onDragStart: () -> Unit,
    onDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val gridState = rememberUpdatedState(gridCoords)
    val dragStartState = rememberUpdatedState(onDragStart)
    val dragState = rememberUpdatedState(onDrag)
    val dragEndState = rememberUpdatedState(onDragEnd)
    var tileCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val canDrag = editing && picked
    val dragModifier = if (canDrag) {
        Modifier
            .onGloballyPositioned { tileCoords = it }
            .pointerInput(shortcut.id, canDrag) {
                detectDragGestures(
                    onDragStart = { dragStartState.value() },
                    onDragCancel = { dragEndState.value() },
                    onDragEnd = { dragEndState.value() },
                ) { change, _ ->
                    change.consume()
                    val c = tileCoords
                    val g = gridState.value
                    if (c != null && g != null) {
                        val local = g.localPositionOf(c, change.position)
                        dragState.value(local)
                    }
                }
            }
    } else Modifier

    Pressable(
        onClick = onClick,
        modifier = modifier.then(dragModifier),
        focusedScale = 1.045f,
        label = shortcut.label,
    ) { state ->
        val shape = RoundedCornerShape(14.dp)
        val active = if (editing) picked else on
        val bg = when {
            dragging -> Color(0x66358BFF)
            dropTarget -> Color(0x38FFFFFF)
            state.focused -> Color(0x38FFFFFF)
            active -> Color(0x4D2F7BFF)
            else -> Color(0x1AFFFFFF)
        }
        val stroke = when {
            dragging || dropTarget -> Color.White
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

/**
 * 右侧内存清理面板：显示内存占用 + 一键清理（应用管家·车机模式）+ 清理白名单设置。
 */
@Composable
private fun MemoryPanel(onWhitelist: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var percent by remember { mutableStateOf(MemoryCleaner.memoryPercent(context)) }
    var cleaning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val whitelistCount = AerialSettings.memoryCleanWhitelist.size

    LaunchedEffect(Unit) {
        while (true) {
            percent = MemoryCleaner.memoryPercent(context)
            delay(2000)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                "内存 ${percent}%",
                style = Type.Callout.copy(color = if (percent >= 80) Color(0xFFFF6B6B) else Color.White),
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            PanelAction(
                text = if (cleaning) "清理中…" else "清理",
                primary = true,
                enabled = !cleaning,
                modifier = Modifier.width(64.dp),
            ) {
                if (!cleaning) {
                    cleaning = true
                    message = null
                    val snapshot = AerialSettings.memoryCleanWhitelist
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { MemoryCleaner.clean(context, snapshot) }
                        cleaning = false
                        percent = res.percent
                        message = res.message
                    }
                }
            }
            PanelAction(
                text = "白名单 $whitelistCount",
                primary = false,
                modifier = Modifier.width(88.dp),
                onClick = onWhitelist,
            )
        }
        if (message != null) {
            Spacer(Modifier.height(3.dp))
            BasicText(
                message ?: "",
                style = Type.Caption.copy(color = SoftText),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PanelAction(
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Pressable(
        onClick = { if (enabled) onClick() },
        modifier = modifier,
        focusedScale = 1.03f,
        label = text,
    ) { state ->
        val shape = RoundedCornerShape(16.dp)
        val bg = when {
            !enabled -> Color(0x14FFFFFF)
            state.focused -> Palette.Focus
            primary -> AccentBlue.copy(alpha = 0.85f)
            else -> Color(0x1FFFFFFF)
        }
        val fg = if (state.focused) Palette.OnFocus else Color.White
        Box(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(shape)
                .background(bg)
                .border(
                    1.dp,
                    if (state.focused) Color(0xB3FFFFFF) else Color(0x22FFFFFF),
                    shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(text, style = Type.Caption.copy(color = fg), maxLines = 1)
        }
    }
}

@Composable
private fun WhitelistDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<MemoryCleaner.AppItem>>(emptyList()) }
    val selected = AerialSettings.memoryCleanWhitelist
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { MemoryCleaner.whitelistCandidates(context) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .consumeTaps(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(620.dp)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xF01A202B))
                .border(1.dp, PanelStroke, RoundedCornerShape(24.dp))
                .padding(20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText("清理白名单", style = Type.LargeTitle)
                    BasicText(
                        "勾选的应用在内存清理时不会被关闭（已选 ${selected.size} 个）",
                        style = Type.Caption.copy(color = SoftText),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                CenterPill("完成", Glyph.Check, onClick = onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            if (apps.isEmpty()) {
                BasicText(
                    "正在读取应用列表…",
                    style = Type.Callout.copy(color = SoftText),
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        val checked = app.packageName in selected
                        Pressable(
                            onClick = { AerialSettings.toggleMemoryCleanWhitelist(app.packageName) },
                            focusedScale = 1.02f,
                            label = app.label,
                        ) { state ->
                            val rowBg = when {
                                state.focused -> Palette.Focus
                                checked -> Color(0x224FA3FF)
                                else -> Color(0x0FFFFFFF)
                            }
                            val fg = if (state.focused) Palette.OnFocus else Color.White
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(rowBg)
                                    .border(
                                        1.dp,
                                        if (checked) AccentBlue.copy(alpha = 0.7f) else Color(0x14FFFFFF),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (checked) AccentBlue else Color.Transparent)
                                        .border(
                                            1.5.dp,
                                            if (checked) AccentBlue else Color(0x66FFFFFF),
                                            RoundedCornerShape(6.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (checked) GlyphIcon(Glyph.Check, Color.White, 14.dp)
                                }
                                BasicText(
                                    app.label,
                                    Modifier.weight(1f),
                                    style = Type.Body.copy(color = fg),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(
                                    app.packageName,
                                    style = Type.Caption.copy(color = if (state.focused) Palette.OnFocus.copy(alpha = 0.6f) else SoftText),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(190.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 右侧上方系统面板：和原来的 ControlCenter 一样，能源模式三档 + WiFi / 蓝牙 / 热点直接开关。
 * 开关失败（固件答不了）时退回系统对应设置页。
 */
@Composable
private fun SystemPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var wifi by remember { mutableStateOf(SystemProbe.wifiOn(context)) }
    var bluetooth by remember { mutableStateOf(SystemProbe.bluetoothOn(context)) }
    var hotspot by remember { mutableStateOf(SystemProbe.hotspotOn(context)) }
    var energyMode by remember { mutableStateOf(CarControl.energyMode(context)) }

    LaunchedEffect(Unit) {
        wifi = SystemProbe.wifiOn(context)
        bluetooth = SystemProbe.bluetoothOn(context)
        hotspot = SystemProbe.hotspotOn(context)
        energyMode = CarControl.energyMode(context)
        while (true) {
            delay(2000)
            wifi = SystemProbe.wifiOn(context)
            bluetooth = SystemProbe.bluetoothOn(context)
            hotspot = SystemProbe.hotspotOn(context)
            energyMode = CarControl.energyMode(context)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BasicText("能源模式", style = Type.Caption.copy(color = SoftText))
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EnergyPill(
                "极限纯电",
                energyMode == CarControl.ENERGY_EV_MAX,
                Modifier.weight(1f),
            ) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_EV_MAX)
                energyMode = CarControl.ENERGY_EV_MAX
            }
            EnergyPill(
                "纯电优先",
                energyMode == CarControl.ENERGY_EV_FIRST,
                Modifier.weight(1f),
            ) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_EV_FIRST)
                energyMode = CarControl.ENERGY_EV_FIRST
            }
            EnergyPill(
                "燃油优先",
                energyMode == CarControl.ENERGY_FUEL_FIRST,
                Modifier.weight(1f),
            ) {
                CarControl.setEnergyMode(context, CarControl.ENERGY_FUEL_FIRST)
                energyMode = CarControl.ENERGY_FUEL_FIRST
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            SystemRoundButton(Glyph.Wifi, "WiFi", wifi) {
                val want = !SystemProbe.wifiOn(context)
                if (SystemProbe.setWifiOn(context, want) == true) {
                    wifi = want
                } else {
                    openSettingsPages(context, SystemProbe.networkSettingsIntents(context))
                }
            }
            SystemRoundButton(Glyph.Bluetooth, "蓝牙", bluetooth) {
                // 现读一次再取反，避免刚关完又用缓存旧值重复发关闭。
                val want = !SystemProbe.bluetoothOn(context)
                if (SystemProbe.setBluetoothOn(context, want) == true) {
                    bluetooth = want
                    scope.launch {
                        holdRadio(want, { SystemProbe.bluetoothOn(context) }) {
                            SystemProbe.setBluetoothOn(context, want)
                        }
                    }
                } else {
                    openSettingsPages(context, SystemProbe.bluetoothSettingsIntents(context))
                }
            }
            SystemRoundButton(Glyph.Hotspot, "热点", hotspot == true) {
                val want = hotspot != true
                if (SystemProbe.setHotspotOn(context, want) == true) {
                    hotspot = want
                } else {
                    openSettingsPages(context, SystemProbe.hotspotSettingsIntents(context))
                }
            }
        }
    }
}

@Composable
private fun EnergyPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, modifier = modifier, focusedScale = 1.04f, label = label) { state ->
        val bg by animateColorAsState(
            when {
                state.focused -> Palette.Focus
                selected -> Palette.Focus.copy(alpha = 0.85f)
                else -> Color(0x14FFFFFF)
            },
            tween(140, easing = Motion.EaseOut),
            label = "cc-energy-bg",
        )
        val fg = if (state.focused || selected) Palette.OnFocus else SoftText
        Box(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .then(
                    when {
                        state.focused -> Modifier.border(2.dp, Color(0x66FFFFFF), RoundedCornerShape(16.dp))
                        selected -> Modifier
                        else -> Modifier.border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
                    },
                )
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                label,
                modifier = Modifier.fillMaxWidth(),
                style = Type.Caption.copy(color = fg, textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SystemRoundButton(
    glyph: Glyph,
    label: String,
    active: Boolean?,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, focusedScale = 1.06f, label = label) { state ->
        val on = active == true
        val bg by animateColorAsState(
            when {
                on -> Palette.Focus
                state.focused -> Color(0x3DFFFFFF)
                else -> Color(0x1AFFFFFF)
            },
            tween(140, easing = Motion.EaseOut),
            label = "cc-round-bg",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(
                        1.dp,
                        when {
                            on -> Color.Transparent
                            state.focused -> Color(0xCCFFFFFF)
                            else -> Color(0x24FFFFFF)
                        },
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(
                    glyph,
                    if (on) Palette.OnFocus else Color(0xFFB8B8C0),
                    19.dp,
                )
            }
            Spacer(Modifier.height(2.dp))
            BasicText(
                label,
                maxLines = 1,
                style = Type.Caption.copy(
                    color = if (on || state.focused) Color.White else SoftText,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

private fun openSettingsPages(context: Context, pages: List<Intent>) {
    if (pages.isEmpty()) return
    LaunchFallback.arm(pages.drop(1))
    runCatching { context.startActivity(pages.first().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** 射频开关异步生效：点完隔 1.5 秒回读，没到位就补发一次，最多补三次。 */
private suspend fun holdRadio(want: Boolean, read: () -> Boolean, write: () -> Unit) {
    repeat(3) {
        delay(1500)
        if (read() == want) return
        write()
    }
}

@Composable
private fun TirePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reading = TirePressure.reading
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(GlassPanel)
            .border(1.dp, PanelStroke, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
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
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TireCard("左前", 0, reading, Modifier.weight(1f))
            TireCard("右前", 1, reading, Modifier.weight(1f))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(30.dp).height(1.dp).background(Color(0x26FFFFFF)))
                BasicText("▲ 车头", style = Type.Caption.copy(color = SoftText))
                Box(Modifier.width(30.dp).height(1.dp).background(Color(0x26FFFFFF)))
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
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (leak || low) Color(0x26FF453A) else Color(0x12FFFFFF))
            .border(1.dp, if (leak || low) accent.copy(alpha = 0.75f) else Color(0x1FFFFFFF), shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                Modifier
                    .size(12.dp)
                    .border(2.5.dp, if (leak || low) accent else SoftText, CircleShape),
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
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(
                kpa?.let { String.format(Locale.US, "%.1f", it / 100f) } ?: "--",
                style = Type.Title.copy(fontSize = 22.sp, color = if (leak || low) accent else Color.White),
            )
            Spacer(Modifier.width(3.dp))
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
        )
    }
}