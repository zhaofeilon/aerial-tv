package app.orchard.tv.ui.cardesk

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.orchard.tv.cardesk.ImmersiveMode
import app.orchard.tv.cardesk.SystemBarsPolicy
import kotlinx.coroutines.delay

/**
 * 沉浸设置：全局四种模式（默认 / 隐藏状态栏 / 隐藏导航栏 / 全屏），
 * 单个应用的沉浸模式在桌面长按该应用 →「沉浸模式」里设置。
 */
@Composable
fun ImmersivePage() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // 别的应用可能随时修改 policy_control：页面打开期间每秒重新读取系统实际状态刷新显示。
    LaunchedEffect(Unit) {
        SystemBarsPolicy.syncFromSystem(context)
        while (true) {
            delay(1000)
            tick++
        }
    }
    val current = remember(tick) { SystemBarsPolicy.globalMode(context) }
    CdkNote("全局沉浸模式会写入系统 policy_control；单应用沉浸请在桌面长按应用图标，在应用菜单里选择「沉浸模式」。需要 WRITE_SECURE_SETTINGS 权限（可用 adb 授予）。")

    CdkSection("全局沉浸模式")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (mode in ImmersiveMode.entries) {
            CdkChip(
                text = mode.label,
                active = mode == current,
                width = 180.dp,
                onClick = {
                    val ok = SystemBarsPolicy.setGlobalMode(context, mode)
                    tick++
                    runCatching {
                        Toast.makeText(
                            context,
                            if (ok) "已切换：${mode.label}" else "写入失败：请用 adb 授予 WRITE_SECURE_SETTINGS",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }
    }
    CdkNote("当前全局模式：${current.label}")

    val apps = remember(tick) { SystemBarsPolicy.overriddenApps(context) }
    CdkSection("单应用沉浸（${apps.size}）")
    if (apps.isEmpty()) {
        CdkNote("还没有单独设置沉浸模式的应用。长按桌面上的应用图标 →「沉浸模式」，可选默认 / 隐藏状态栏 / 隐藏导航栏 / 全屏。")
    } else {
        for (row in apps.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((pkg, mode) in row) {
                    CdkChip(
                        text = "$pkg · ${mode.label}",
                        active = true,
                        width = 460.dp,
                        onClick = {
                            val ok = SystemBarsPolicy.setAppMode(context, pkg, ImmersiveMode.Default)
                            tick++
                            runCatching {
                                Toast.makeText(
                                    context,
                                    if (ok) "已恢复默认：$pkg" else "写入失败：请用 adb 授予 WRITE_SECURE_SETTINGS",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                }
            }
        }
        CdkNote("点上方的应用标签可以把它恢复为「默认」（跟随全局）。")
    }

    CdkSection("当前系统策略")
    val policy = remember(tick) { SystemBarsPolicy.currentPolicy(context) }
    CdkNote("policy_control = ${policy.ifEmpty { "（空）" }}")
}