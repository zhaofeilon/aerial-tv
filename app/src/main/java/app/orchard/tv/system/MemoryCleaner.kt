package app.orchard.tv.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import kotlin.math.roundToInt

/**
 * 参考「应用管家」的内存清理（车机模式）：
 *  - 保留桌面、Aerial 自己、系统关键进程（android.* / com.android.* 等）
 *  - 清理其它正在运行的应用（地图/导航类系统应用也算可清理项，可在白名单里保护）
 *  - 有 root 时用 `am force-stop` + `am kill-all`（和管家一致）
 *  - 没有 root 时退回普通应用可用的 `killBackgroundProcesses`（只清后台，不需要 root）
 *  - 不走本机 adbd，避免每次开机后第一次清内存弹出「允许 USB 调试吗？」
 */
object MemoryCleaner {
    data class Result(
        val freedMb: Long,
        val percent: Int,
        val killed: Int,
        val usedShell: Boolean,
        val message: String,
    )

    data class AppItem(val packageName: String, val label: String)

    fun memoryPercent(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        if (mi.totalMem <= 0L) return 0
        return (((mi.totalMem - mi.availMem) * 100.0) / mi.totalMem).roundToInt().coerceIn(0, 100)
    }

    private fun availMem(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.availMem
    }

    /** 白名单可选应用：非系统应用 + 地图/导航类（系统地图默认会被清理，值得放进白名单）。 */
    fun whitelistCandidates(context: Context): List<AppItem> {
        val pm = context.packageManager
        val self = context.packageName
        val out = ArrayList<AppItem>()
        for (ai in runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())) {
            val pkg = ai.packageName ?: continue
            if (pkg == self) continue
            if (pkg.startsWith("com.android.") || pkg.startsWith("android.")) continue
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem && !isMapLike(pkg, label)) continue
            out.add(AppItem(pkg, label))
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    private fun isMapLike(pkg: String, label: String): Boolean {
        val l = label.lowercase()
        val p = pkg.lowercase()
        return l.contains("地图") || l.contains("高德") || l.contains("百度") ||
            l.contains("导航") || p.contains(".autonavi.") || p.contains("amap") ||
            p.contains("baidu") || p.contains("navi")
    }

    private fun homePackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName
    }

    private fun shouldClean(
        context: Context,
        pkg: String,
        self: String,
        home: String?,
        whitelist: Set<String>,
    ): Boolean {
        if (pkg.isEmpty() || !pkg.contains(".")) return false
        if (pkg == self || pkg == home || pkg in whitelist) return false
        if (pkg.startsWith("android.") || pkg.startsWith("android.process.") ||
            pkg.startsWith("android.hardware.") || pkg.startsWith("android.hidl.") ||
            pkg.startsWith("com.android.") || pkg.startsWith("com.google.android") ||
            pkg.startsWith("media.")
        ) return false
        val pm = context.packageManager
        val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return false
        val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (!isSystem) return true
        // 管家车机模式：系统应用保留，但地图/导航类系统应用也清理（白名单可保护）。
        val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault("")
        return isMapLike(pkg, label)
    }

    private fun parsePsPackages(output: String): Set<String> {
        val out = LinkedHashSet<String>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("USER") || line.contains("__RC=")) continue
            if (line.endsWith("]")) continue
            var name = line.split(Regex("\\s+")).lastOrNull() ?: continue
            val colon = name.indexOf(':')
            if (colon > 0) name = name.substring(0, colon)
            val at = name.indexOf('@')
            if (at > 0) name = name.substring(0, at)
            name = name.trim()
            if (name.contains(".") && !name.startsWith("android.process.")) out.add(name)
        }
        return out
    }

    /** 阻塞调用，需在 IO 线程执行。 */
    fun clean(context: Context, whitelist: Set<String>): Result {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val before = availMem(context)
        val self = context.packageName
        val home = homePackage(context)

        var usedShell = false
        var killed = 0
        var shellRan = false

        val ps = AppFreezer.rootShellOnce("ps -A")
        val running = ps.getOrNull()?.let { parsePsPackages(it) }.orEmpty()
        if (ps.isSuccess) {
            val targets = running.filter { shouldClean(context, it, self, home, whitelist) }
            val cmd = buildString {
                for (pkg in targets) {
                    append("am force-stop '").append(pkg).append("'; ")
                }
                append("am kill-all")
            }
            val res = AppFreezer.rootShellOnce(cmd)
            if (res.isSuccess) {
                usedShell = true
                shellRan = true
                killed = targets.size
                if (targets.isEmpty()) killed = 0
            } else {
                // ps 能跑但 force-stop 失败，尽量用 shell 再试 am kill-all
                usedShell = AppFreezer.rootShellOnce("am kill-all").isSuccess
            }
        }

        if (!shellRan && !usedShell) {
            // 无 root / 无 adb：退回普通应用权限，清理后台进程。
            val pm = context.packageManager
            val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
            val targets = installed.mapNotNull { it.packageName }
                .filter { shouldClean(context, it, self, home, whitelist) }
            var count = 0
            if (am != null) {
                for (pkg in targets) {
                    if (runCatching { am.killBackgroundProcesses(pkg) }.isSuccess) count++
                }
            }
            killed = 0
            runCatching { System.gc() }
            val freed = ((availMem(context) - before) / (1024 * 1024)).coerceAtLeast(0L)
            val pct = memoryPercent(context)
            return Result(
                freed, pct, killed, false,
                if (count > 0) "已清理后台缓存" else "没有可清理的后台进程",
            )
        }

        runCatching { Runtime.getRuntime().gc() }
        Thread.sleep(350)
        val freed = ((availMem(context) - before) / (1024 * 1024)).coerceAtLeast(0L)
        val pct = memoryPercent(context)
        val msg = when {
            killed > 0 && freed > 0 -> "已清理 $killed 个应用，释放 ${freed}MB"
            killed > 0 -> "已清理 $killed 个应用"
            freed > 0 -> "已释放 ${freed}MB"
            else -> "没有可清理的后台应用"
        }
        return Result(freed, pct, killed, true, msg)
    }
}