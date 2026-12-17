package app.orchard.tv.ui.cardesk

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.cardesk.CarToolsPage
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.liquidGlass
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.wallpaper.latestBringIntoView

/**
 * 「车机扩展」全屏设置面板：自动任务 / 车控快捷键 / 沉浸设置。
 * 从「个性化 → 车机扩展」进入，Back 或右上角「完成」返回个性化。
 */
@Composable
fun CarToolsOverlay(
    visible: Boolean,
    page: CarToolsPage,
    onPage: (CarToolsPage) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val firstFocus = remember { FocusRequester() }
    RequestFocusOnShow(visible, page, firstFocus)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200, easing = Motion.EaseOut)),
        exit = fadeOut(tween(160, easing = Motion.EaseOut)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            Modifier.fillMaxSize().consumeTaps().background(Color.Black.copy(alpha = 0.42f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(18.dp)
                    .consumeTaps()
                    .liquidGlass(26.dp)
                    .padding(horizontal = 22.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText("车机扩展", style = Type.LargeTitle)
                    Spacer(Modifier.width(10.dp))
                    for (p in CarToolsPage.entries) {
                        CdkChip(
                            text = p.title,
                            active = p == page,
                            requester = if (p == page) firstFocus else null,
                            onClick = { onPage(p) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    CdkChip(text = "完成", onClick = onDismiss)
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
                Spacer(Modifier.height(10.dp))
                val scroll = rememberScrollState()
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).latestBringIntoView(scroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (page) {
                        CarToolsPage.Tasks -> TasksPage()
                        CarToolsPage.Controls -> CarControlsPage()
                        CarToolsPage.Immersive -> ImmersivePage()
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
internal fun CdkChip(
    text: String,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    width: Dp? = null,
    requester: FocusRequester? = null,
) {
    Pressable(
        onClick = onClick,
        enabled = enabled,
        focusRequester = requester,
        focusedScale = 1.05f,
        label = text,
    ) { state ->
        val shape = RoundedCornerShape(12.dp)
        val bg = when {
            state.focused -> Palette.Focus
            active -> Palette.Blue.copy(alpha = 0.55f)
            else -> Palette.Fill
        }
        val fg = if (state.focused) Palette.OnFocus else if (enabled) Palette.Label else Palette.TertiaryLabel
        Box(
            Modifier
                .then(if (width != null) Modifier.width(width) else Modifier)
                .clip(shape)
                .background(bg)
                .then(if (active && !state.focused) Modifier.border(1.dp, Palette.Blue, shape) else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(text, style = Type.Body.copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun CdkTitle(text: String) {
    BasicText(text, style = Type.Title, modifier = Modifier.padding(top = 6.dp))
}

@Composable
internal fun CdkNote(text: String) {
    BasicText(text, style = Type.Callout, modifier = Modifier.padding(vertical = 2.dp))
}

@Composable
internal fun CdkSection(text: String) {
    BasicText(text, style = Type.Headline.copy(color = Palette.SecondaryLabel), modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

/** 一组可选标签，按 [columns] 列一行排开（列数固定，避免依赖 FlowRow 实验 API）。 */
@Composable
internal fun <T> ChoiceGrid(
    items: List<T>,
    columns: Int,
    label: (T) -> String,
    active: (T) -> Boolean,
    enabled: (T) -> Boolean = { true },
    onPick: (T) -> Unit,
) {
    for (row in items.chunked(columns)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (item in row) {
                CdkChip(
                    text = label(item),
                    active = active(item),
                    enabled = enabled(item),
                    onClick = { onPick(item) },
                )
            }
        }
    }
}

@Composable
internal fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusText: String = "−",
    plusText: String = "＋",
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(label, style = Type.Body, modifier = Modifier.width(120.dp))
        CdkChip(text = minusText, onClick = onMinus)
        BasicText(value, style = Type.Body.copy(color = Palette.Label), modifier = Modifier.width(64.dp))
        CdkChip(text = plusText, onClick = onPlus)
    }
}

/** 面板开启时把焦点放到第一个标签，避免焦点还留在被盖住的 Home 上。 */
@Composable
internal fun RequestFocusOnShow(visible: Boolean, key: Any, requester: FocusRequester) {
    LaunchedEffect(visible, key) {
        if (!visible) return@LaunchedEffect
        kotlinx.coroutines.delay(60)
        runCatching { requester.requestFocus() }
    }
}