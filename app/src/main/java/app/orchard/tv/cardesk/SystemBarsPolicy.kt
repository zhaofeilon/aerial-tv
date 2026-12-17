package app.orchard.tv.cardesk

import android.content.Context
import android.provider.Settings
import android.util.Log

/** 沉浸模式：默认 / 隐藏状态栏 / 隐藏导航栏 / 全屏（两条都隐）。 */
enum class ImmersiveMode(val key: String, val label: String, val hideStatus: Boolean, val hideNav: Boolean) {
    Default("default", "默认", false, false),
    Status("status", "隐藏状态栏", true, false),
    Nav("nav", "隐藏导航栏", false, true),
    Full("full", "全屏", true, true);

    companion object {
        fun of(key: String?): ImmersiveMode = entries.firstOrNull { it.key == key } ?: Default
    }
}

/**
 * 沉浸设置：改写 Settings.Global 的 policy_control。
 *
 *   immersive.status=*         隐藏顶部状态栏
 *   immersive.navigation=*     隐藏底部导航栏
 *   immersive.status=包名,...   只对指定应用隐藏状态栏（逗号分隔）
 *   immersive.navigation=包名,... 只对指定应用隐藏导航栏
 *
 * 全局模式和每个应用自己的沉浸模式合并写入；只增删我们管理的 immersive.* 段，
 * 其它应用/系统写入的段原样保留。需要 WRITE_SECURE_SETTINGS（可用 adb 授权）。
 */
object SystemBarsPolicy {
    private const val TAG = "CardeskBars"
    private const val KEY = "policy_control"
    private const val SEG_NAV_PREFIX = "immersive.navigation"
    private const val SEG_STATUS_PREFIX = "immersive.status"
    private const val SEG_FULL_PREFIX = "immersive.full"
    private const val PREF_GLOBAL = "imm_global_mode"
    private const val PREF_APP_PREFIX = "imm_app_"

    fun currentPolicy(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, KEY) }.getOrNull().orEmpty()

    fun globalMode(context: Context): ImmersiveMode =
        ImmersiveMode.of(CardeskPrefs.of(context).getString(PREF_GLOBAL, null))

    fun appMode(context: Context, pkg: String): ImmersiveMode =
        ImmersiveMode.of(CardeskPrefs.of(context).getString(PREF_APP_PREFIX + pkg, null))

    /** 当前设置了非默认沉浸模式的应用（包名 → 模式），按包名排序。 */
    fun overriddenApps(context: Context): List<Pair<String, ImmersiveMode>> =
        CardeskPrefs.of(context).all.mapNotNull { (k, v) ->
            if (!k.startsWith(PREF_APP_PREFIX)) return@mapNotNull null
            val mode = ImmersiveMode.of(v as? String)
            if (mode == ImmersiveMode.Default) null else k.removePrefix(PREF_APP_PREFIX) to mode
        }.sortedBy { it.first }

    private fun packagesWith(context: Context, wantStatus: Boolean): List<String> =
        overriddenApps(context).mapNotNull { (pkg, mode) ->
            val hit = if (wantStatus) mode.hideStatus else mode.hideNav
            if (hit) pkg else null
        }

    /** 当前 policy_control 里的原始段（去掉我们管理的 immersive.* 段）。 */
    private fun foreignSegments(value: String): List<String> =
        value.split(':').map { it.trim() }.filter {
            it.isNotEmpty() &&
                !it.startsWith(SEG_NAV_PREFIX) &&
                !it.startsWith(SEG_STATUS_PREFIX) &&
                !it.startsWith(SEG_FULL_PREFIX)
        }

    private fun desiredPolicy(context: Context): String {
        val segs = foreignSegments(currentPolicy(context)).toMutableList()
        val global = globalMode(context)
        val status = if (global.hideStatus) "*" else packagesWith(context, true).joinToString(",")
        val nav = if (global.hideNav) "*" else packagesWith(context, false).joinToString(",")
        if (status.isNotEmpty()) segs.add("$SEG_STATUS_PREFIX=$status")
        if (nav.isNotEmpty()) segs.add("$SEG_NAV_PREFIX=$nav")
        return segs.joinToString(":")
    }

    /** 把全局与单应用沉浸模式写进 policy_control，并读回校验是否真的写进去了。 */
    fun apply(context: Context): Boolean {
        val cr = context.applicationContext.contentResolver
        val want = desiredPolicy(context)
        val ok = runCatching {
            val now = currentPolicy(context)
            if (now != want) Settings.Global.putString(cr, KEY, want)
            currentPolicy(context) == want
        }.onFailure { Log.w(TAG, "policy_control write failed", it) }.getOrDefault(false)
        if (!ok) Log.w(TAG, "policy_control not applied (need WRITE_SECURE_SETTINGS via adb): want=$want now=${currentPolicy(context)}")
        return ok
    }

    fun setGlobalMode(context: Context, mode: ImmersiveMode): Boolean {
        CardeskPrefs.edit(context) { putString(PREF_GLOBAL, mode.key) }
        return apply(context)
    }

    /** 单个应用的沉浸模式；Default 表示清除覆盖、跟随全局。 */
    fun setAppMode(context: Context, pkg: String, mode: ImmersiveMode): Boolean {
        if (pkg.isBlank()) return false
        CardeskPrefs.edit(context) {
            if (mode == ImmersiveMode.Default) remove(PREF_APP_PREFIX + pkg)
            else putString(PREF_APP_PREFIX + pkg, mode.key)
        }
        return apply(context)
    }

    /** 启动时按保存的模式重新应用（系统可能重置过 policy_control）。 */
    fun reapply(context: Context) {
        apply(context)
    }

    /** 清除全部沉浸设置（全局与单应用），并恢复系统栏。 */
    fun restoreAll(context: Context): Boolean {
        CardeskPrefs.edit(context) {
            remove(PREF_GLOBAL)
            val keys = CardeskPrefs.of(context).all.keys.filter { it.startsWith(PREF_APP_PREFIX) }
            keys.forEach { remove(it) }
        }
        return apply(context)
    }
}