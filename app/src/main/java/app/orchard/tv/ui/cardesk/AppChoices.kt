package app.orchard.tv.ui.cardesk

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** 设置页里可选的应用（自动任务的目标应用、Dock 快捷应用）。 */
data class AppChoice(val pkg: String, val label: String, val icon: ImageBitmap?)

/** 列出车机上可启动的应用（普通 Launcher 与车机 Leanback 两种入口都查）。 */
fun loadLaunchableApps(context: Context): List<AppChoice> {
    val pm = context.applicationContext.packageManager
    val seen = LinkedHashMap<String, AppChoice>()
    for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == context.packageName || pkg in seen) continue
            val label = runCatching { ai.loadLabel(pm).toString().trim() }.getOrNull().orEmpty().ifBlank { pkg }
            val icon = runCatching { ai.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            seen[pkg] = AppChoice(pkg, label, icon)
        }
    }
    // 一些车机应用只有 getLaunchIntentForPackage 能启动（没写 LAUNCHER category），补上已安装的普通应用。
    if (seen.isEmpty()) {
        val installed = runCatching {
            pm.getInstalledApplications(0)
        }.getOrDefault(emptyList())
        for (app in installed) {
            val pkg = app.packageName ?: continue
            if (pkg == context.packageName || pkg in seen) continue
            if (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() == null) continue
            val label = runCatching { app.loadLabel(pm).toString().trim() }.getOrNull().orEmpty().ifBlank { pkg }
            val icon = runCatching { app.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            seen[pkg] = AppChoice(pkg, label, icon)
        }
    }
    return seen.values.sortedBy { it.label.lowercase() }
}