package app.orchard.tv.ui.cardesk

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.orchard.tv.cardesk.ScheduledTask
import app.orchard.tv.cardesk.ScheduledTasks
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type

@Composable
fun TasksPage() {
    val context = LocalContext.current
    val apps = remember { loadLaunchableApps(context) }
    var tasks by remember { mutableStateOf(ScheduledTasks.load(context)) }
    var editing by remember { mutableStateOf<ScheduledTask?>(null) }

    fun reload() { tasks = ScheduledTasks.load(context) }

    val current = editing
    if (current == null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CdkChip(text = "＋ 新建任务", active = true, onClick = { editing = ScheduledTask() })
            BasicText(
                "满足条件时自动执行动作：开机/进桌面按延迟触发，定时、昼夜、电量等每 10 秒检查一次。",
                style = Type.Callout,
            )
        }
        if (tasks.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            CdkNote("还没有自动任务，点「新建任务」添加一条。")
        }
        for (t in tasks) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Palette.Fill.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        "${taskSummaryCondition(t)}  →  ${ScheduledTasks.actionLabel(t.action)}" +
                            if (ScheduledTasks.needsApp(t.action)) " · ${appLabel(apps, t.target)}" else if (ScheduledTasks.needsUrl(t.action)) " · ${t.target.ifBlank { "未填网址" }}" else "",
                        style = Type.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        if (t.enabled) "已启用" else "已停用",
                        style = Type.Caption.copy(color = if (t.enabled) Palette.Green else Palette.SecondaryLabel),
                    )
                }
                CdkChip(
                    text = if (t.enabled) "停用" else "启用",
                    active = t.enabled,
                    onClick = {
                        ScheduledTasks.setEnabled(context, t.id, !t.enabled)
                        reload()
                    },
                )
                CdkChip(text = "编辑", onClick = { editing = t })
                CdkChip(text = "删除", onClick = {
                    ScheduledTasks.delete(context, t.id)
                    reload()
                    toast(context, "已删除任务")
                })
            }
        }
    } else {
        TaskEditor(
            task = current,
            apps = apps,
            onCancel = { editing = null },
            onSave = { updated ->
                ScheduledTasks.upsert(context, updated)
                editing = null
                reload()
                toast(context, "已保存任务")
            },
            onDelete = if (tasks.any { it.id == current.id }) {
                {
                    ScheduledTasks.delete(context, current.id)
                    editing = null
                    reload()
                    toast(context, "已删除任务")
                }
            } else null,
        )
    }
}

@Composable
private fun TaskEditor(
    task: ScheduledTask,
    apps: List<AppChoice>,
    onCancel: () -> Unit,
    onSave: (ScheduledTask) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    var t by remember(task.id) { mutableStateOf(task) }
    var pickingApp by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CdkChip(text = "‹ 返回列表", onClick = onCancel)
        BasicText(if (onDelete != null) "编辑自动任务" else "新建自动任务", style = Type.Title)
        Spacer(Modifier.weight(1f))
        CdkChip(
            text = "保存", active = true,
            onClick = {
                if (ScheduledTasks.needsApp(t.action) && t.target.isBlank()) {
                    toast(context, "请先选择要打开的应用")
                } else if (ScheduledTasks.needsUrl(t.action) && t.target.isBlank()) {
                    toast(context, "请填写网页地址")
                } else {
                    onSave(t)
                }
            },
        )
        if (onDelete != null) CdkChip(text = "删除", onClick = onDelete)
    }

    CdkSection("执行条件")
    ChoiceGrid(
        items = ScheduledTasks.CONDITIONS, columns = 4,
        label = { it.second }, active = { it.first == t.condition },
        onPick = { c ->
            val cond = c.first
            t = t.copy(
                condition = cond,
                // 阈值/时间字段的默认值合理即可
                threshold = if (ScheduledTasks.usesThreshold(cond)) t.threshold else t.threshold,
            )
        },
    )
    if (ScheduledTasks.usesDelay(t.condition)) {
        StepperRow(
            "延迟（秒）", "${t.delaySeconds}",
            onMinus = { t = t.copy(delaySeconds = (t.delaySeconds - 1).coerceIn(0, 30)) },
            onPlus = { t = t.copy(delaySeconds = (t.delaySeconds + 1).coerceIn(0, 30)) },
        )
    }
    if (ScheduledTasks.usesThreshold(t.condition)) {
        StepperRow(
            "电量阈值", "${t.threshold}%",
            onMinus = { t = t.copy(threshold = (t.threshold - 5).coerceIn(0, 100)) },
            onPlus = { t = t.copy(threshold = (t.threshold + 5).coerceIn(0, 100)) },
        )
    }
    if (ScheduledTasks.usesTime(t.condition)) {
        TimeRow(
            label = if (t.condition == ScheduledTasks.COND_TIME_RANGE) "开始时间" else "每天时间",
            value = t.time,
            onChange = { t = t.copy(time = ScheduledTasks.formatMinutes(it)) },
        )
    }
    if (ScheduledTasks.usesEndTime(t.condition)) {
        TimeRow(
            label = "结束时间", value = t.endTime,
            onChange = { t = t.copy(endTime = ScheduledTasks.formatMinutes(it)) },
        )
    }
    if (ScheduledTasks.usesWeekdays(t.condition)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText("星期", style = Type.Body, modifier = Modifier.width(64.dp))
            CdkChip(text = "每天", active = t.weekdays.isBlank(), onClick = { t = t.copy(weekdays = "") })
            val names = listOf("一", "二", "三", "四", "五", "六", "日")
            for (d in 1..7) {
                val on = t.weekdays.split(',').any { it.trim() == d.toString() }
                CdkChip(text = "周${names[d - 1]}", active = on, onClick = { t = ScheduledTasks.toggleWeekday(t, d) })
            }
        }
    }
    StepperRow(
        "冷却（秒）", "${t.cooldownSeconds}",
        onMinus = { t = t.copy(cooldownSeconds = (t.cooldownSeconds - 30).coerceIn(0, 600)) },
        onPlus = { t = t.copy(cooldownSeconds = (t.cooldownSeconds + 30).coerceIn(0, 600)) },
        minusText = "−30", plusText = "＋30",
    )

    CdkSection("执行动作")
    for (row in ScheduledTasks.ACTIONS.chunked(2)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (a in row) {
                CdkChip(
                    text = a.second,
                    active = a.first == t.action,
                    width = 330.dp,
                    onClick = { t = t.copy(action = a.first) },
                )
            }
        }
    }

    if (ScheduledTasks.needsApp(t.action)) {
        CdkSection("目标应用")
        val selectedLabel = appLabel(apps, t.target)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText("已选：$selectedLabel", style = Type.Body)
            CdkChip(text = if (pickingApp) "收起应用列表" else "选择应用", active = pickingApp, onClick = { pickingApp = !pickingApp })
        }
        if (pickingApp) {
            for (row in apps.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (a in row) {
                        CdkChip(
                            text = if (a.pkg == t.target) "✓ ${a.label}" else a.label,
                            active = a.pkg == t.target,
                            width = 268.dp,
                            onClick = {
                                t = t.copy(target = a.pkg)
                                pickingApp = false
                            },
                        )
                    }
                }
            }
        }
    }

    if (ScheduledTasks.needsUrl(t.action)) {
        CdkSection("网页地址")
        Box(
            Modifier
                .fillMaxWidth(0.62f)
                .background(Palette.Fill, RoundedCornerShape(10.dp))
                .border(1.dp, Palette.Hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (t.target.isEmpty()) {
                BasicText("例如 https://www.baidu.com", style = Type.Body.copy(color = Palette.TertiaryLabel))
            }
            BasicTextField(
                value = t.target,
                onValueChange = { t = t.copy(target = it) },
                singleLine = true,
                textStyle = Type.Body.copy(color = Palette.Label),
                cursorBrush = SolidColor(Palette.Blue),
            )
        }
    }

    CdkNote(
        if (ScheduledTasks.needsApp(t.action) || ScheduledTasks.needsUrl(t.action)) {
            "保存后生效；动作执行结果见 logcat 的 CardeskTasks 标签。"
        } else if (t.action == ScheduledTasks.ACTION_LIGHT_HIGH_ON || t.action == ScheduledTasks.ACTION_LIGHT_HIGH_OFF ||
            t.action.startsWith("light_front_fog") || t.action.startsWith("light_rear_fog") ||
            t.action.startsWith("scene_")
        ) {
            "灯光/场景/语义类指令与原厂语音助手同通道，个别车型年款可能不响应；近光、示廓、能源模式、后视镜、油箱盖已实测。"
        } else {
            "保存后生效；动作执行结果见 logcat 的 CardeskTasks 标签。"
        },
    )
}

@Composable
private fun TimeRow(label: String, value: String, onChange: (Int) -> Unit) {
    val minutes = ScheduledTasks.parseMinutes(value)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(label, style = Type.Body, modifier = Modifier.width(120.dp))
        BasicText(value, style = Type.Body.copy(color = Palette.Label), modifier = Modifier.width(56.dp))
        CdkChip(text = "−1时", onClick = { onChange(minutes - 60) })
        CdkChip(text = "＋1时", onClick = { onChange(minutes + 60) })
        CdkChip(text = "−5分", onClick = { onChange(minutes - 5) })
        CdkChip(text = "＋5分", onClick = { onChange(minutes + 5) })
    }
}

private fun taskSummaryCondition(t: ScheduledTask): String = when {
    ScheduledTasks.usesDelay(t.condition) -> "${ScheduledTasks.conditionLabel(t.condition)}（延迟 ${t.delaySeconds} 秒）"
    t.condition == ScheduledTasks.COND_TIME_EQ -> "每天 ${t.time}（${ScheduledTasks.weekdayLabel(t.weekdays)}）"
    t.condition == ScheduledTasks.COND_TIME_RANGE -> "${t.time}–${t.endTime}（${ScheduledTasks.weekdayLabel(t.weekdays)}）"
    ScheduledTasks.usesThreshold(t.condition) -> "${ScheduledTasks.conditionLabel(t.condition)} ${t.threshold}%"
    else -> ScheduledTasks.conditionLabel(t.condition)
}

private fun appLabel(apps: List<AppChoice>, pkg: String): String =
    apps.firstOrNull { it.pkg == pkg }?.label ?: pkg.ifBlank { "未选择应用" }

private fun toast(context: Context, text: String) {
    runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
}