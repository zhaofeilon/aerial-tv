package app.orchard.tv.ui.cardesk

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.orchard.tv.cardesk.CarShortcuts
import app.orchard.tv.settings.AerialSettings

/**
 * 车控快捷键：从 CarDesk 2.0.73 的 CarControlPanel 迁移，分组和按钮一一对应。
 * 可开关的项目会记住上次状态（高亮），再点一次是关闭。
 * 选中（勾选）的快捷键会以桌面快捷块的形式显示在 Aerial 桌面。
 */
@Composable
fun CarControlsPage() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var pickingDesk by remember { mutableStateOf(false) }

    CdkNote("点一下执行；可开关的项目再点一下关闭（高亮表示已开）。灯光/能源/后视镜/油箱盖走车控广播，空调/座椅/车窗/童锁等走原厂语音语义通道。")

    val deskCount = AerialSettings.carDeskTiles.size
    CdkChip(
        text = if (pickingDesk) "完成桌面显示设置（已选 $deskCount）" else "设置桌面显示（已选 $deskCount）",
        active = pickingDesk,
        width = 320.dp,
        onClick = { pickingDesk = !pickingDesk },
    )

    if (pickingDesk) {
        CdkNote("点选要显示在桌面的车控快捷块（再点取消）；桌面按下方顺序显示，和桌面「车控快捷」开关与底板样式一起生效。")
        for ((group, items) in CarShortcuts.GROUPS) {
            CdkSection(group)
            for (row in items.chunked(5)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in row) {
                        val picked = s.id in AerialSettings.carDeskTiles
                        CdkChip(
                            text = if (picked) "✓ ${s.label}" else s.label,
                            active = picked,
                            width = 166.dp,
                            onClick = {
                                AerialSettings.toggleCarDeskTile(s.id)
                                tick++
                            },
                        )
                    }
                }
            }
        }
    } else {
        for ((group, items) in CarShortcuts.GROUPS) {
            CdkSection(group)
            for (row in items.chunked(5)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in row) {
                        val on = s.toggle && CarShortcuts.isOn(context, s.id)
                        CdkChip(
                            text = s.label,
                            active = on,
                            width = 166.dp,
                            onClick = {
                                // 触发重组以刷新高亮（读 tick 让状态失效）
                                tick++
                                val ok = CarShortcuts.execute(context, s.id)
                                tick++
                                val showOn = s.toggle && CarShortcuts.isOn(context, s.id)
                                val label = if (s.toggle) "${s.label} ${if (showOn) "已开" else "已关"}" else s.label
                                runCatching {
                                    Toast.makeText(context, if (ok) "已发送：$label" else "发送失败：$label", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    // 读取 tick，保证点击后重组刷新高亮。
    if (tick < 0) CdkNote("")
}