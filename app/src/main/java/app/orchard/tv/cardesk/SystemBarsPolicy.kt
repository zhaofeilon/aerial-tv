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
        fun of(hideStatus: Boolean, hideNav: Boolean): ImmersiveMode = when {
            hideStatus && hideNav -> Full
            hideStatus -> Status
            hideNav -> Nav
            else -> Default
        }
    }
}

/**
 * 沉浸设置：读写 Settings.Global 的 policy_control。
 *
 *   immersive.status=*         隐藏顶部状态栏
 *   immersive.navigation=*     隐藏底部导航栏
 *   immersive.full=* / 包名     两条都隐
 *   immersive.status=包名,...   只对指定应用隐藏状态栏（逗号分隔）
 *   immersive.navigation=包名,... 只对指定应用隐藏导航栏（逗号分隔）
 *
 * 以 Aerial 自己的设置为唯一来源（CardeskPrefs）：
 *  - 界面显示直接读本地设置，不再从系统 policy_control 反向同步；
 *  - 每次修改或回到桌面主页时，用本地设置重建 immersive 段写回系统（保留非沉浸段）；
 *  - 别的应用改掉 immersive 设置不会反向影响 Aerial，回到桌面会被 Aerial 的设置覆盖回来。
 */
object SystemBarsPolicy {
    private const val TAG = "CardeskBars"
    private const val KEY = "policy_control"
    private const val SEG_NAV = "immersive.navigation"
    private const val SEG_STATUS = "immersive.status"
    private const val SEG_FULL = "immersive.full"
    private const val PREF_GLOBAL = "imm_global_mode"
    private const val PREF_APP_PREFIX = "imm_app_"

    private data class Parsed(
        var statusAll: Boolean = false,
        var navAll: Boolean = false,
        val statusPkgs: LinkedHashSet<String> = LinkedHashSet(),
        val navPkgs: LinkedHashSet<String> = LinkedHashSet(),
        val foreign: MutableList<String> = ArrayList(),
    )

    private fun parse(raw: String): Parsed {
        val st = Parsed()
        for (seg in raw.split(':')) {
            val s = seg.trim()
            if (s.isEmpty()) continue
            val eq = s.indexOf('=')
            if (eq <= 0) {
                st.foreign.add(s)
                continue
            }
            val key = s.substring(0, eq).trim()
            val value = s.substring(eq + 1).trim()
            when (key) {
                SEG_STATUS -> {
                    if (value == "*") st.statusAll = true else addPkgs(value, st.statusPkgs)
                }
                SEG_NAV -> {
                    if (value == "*") st.navAll = true else addPkgs(value, st.navPkgs)
                }
                SEG_FULL -> {
                    if (value == "*") {
                        st.statusAll = true
                        st.navAll = true
                    } else {
                        addPkgs(value, st.statusPkgs)
                        addPkgs(value, st.navPkgs)
                    }
                }
                else -> st.foreign.add(s)
            }
        }
        return st
    }

    private fun addPkgs(value: String, out: LinkedHashSet<String>) {
        for (p in value.split(',')) {
            val v = p.trim()
            if (v.isNotEmpty() && v != "*") out.add(v)
        }
    }

    fun currentPolicy(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, KEY) }.getOrNull().orEmpty()

    /** Aerial 设置的全局沉浸模式（以本地设置为准）。 */
    fun globalMode(context: Context): ImmersiveMode =
        ImmersiveMode.of(CardeskPrefs.of(context).getString(PREF_GLOBAL, null))

    /** Aerial 设置的某应用沉浸模式（以本地设置为准，不含全局）。 */
    fun appMode(context: Context, pkg: String): ImmersiveMode =
        ImmersiveMode.of(CardeskPrefs.of(context).getString(PREF_APP_PREFIX + pkg, null))

    /** Aerial 设置过非默认沉浸模式的应用（以本地设置为准）。 */
    fun overriddenApps(context: Context): List<Pair<String, ImmersiveMode>> =
        overriddenAppsFromPrefs(context)

    private fun overriddenAppsFromPrefs(context: Context): List<Pair<String, ImmersiveMode>> =
        CardeskPrefs.of(context).all.mapNotNull { (k, v) ->
            if (!k.startsWith(PREF_APP_PREFIX)) return@mapNotNull null
            val mode = ImmersiveMode.of(v as? String)
            if (mode == ImmersiveMode.Default) null else k.removePrefix(PREF_APP_PREFIX) to mode
        }.sortedBy { it.first }

    private fun buildPolicy(st: Parsed): String {
        val segs = st.foreign.toMutableList()
        if (st.statusAll) {
            segs.add("$SEG_STATUS=*")
        } else if (st.statusPkgs.isNotEmpty()) {
            segs.add("$SEG_STATUS=${st.statusPkgs.joinToString(",")}")
        }
        if (st.navAll) {
            segs.add("$SEG_NAV=*")
        } else if (st.navPkgs.isNotEmpty()) {
            segs.add("$SEG_NAV=${st.navPkgs.joinToString(",")}")
        }
        return segs.joinToString(":")
    }

    /** 用 Aerial 本地设置重建沉浸段并写回系统；保留系统里其他非 immersive 段。 */
    fun applyPrefs(context: Context): Boolean {
        val prefs = CardeskPrefs.of(context)
        val g = ImmersiveMode.of(prefs.getString(PREF_GLOBAL, null))
        val apps = overriddenAppsFromPrefs(context)
        val st = Parsed(
            statusAll = g.hideStatus,
            navAll = g.hideNav,
            foreign = parse(currentPolicy(context)).foreign,
        )
        for ((pkg, mode) in apps) {
            if (mode.hideStatus) st.statusPkgs.add(pkg)
            if (mode.hideNav) st.navPkgs.add(pkg)
        }
        val cr = context.applicationContext.contentResolver
        val want = buildPolicy(st)
        return runCatching {
            val now = currentPolicy(context)
            if (now != want) Settings.Global.putString(cr, KEY, want)
            currentPolicy(context) == want
        }.onFailure { Log.w(TAG, "policy_control write failed", it) }
            .getOrDefault(false)
            .also { ok ->
                if (!ok) Log.w(TAG, "policy_control not applied (need WRITE_SECURE_SETTINGS via adb): want=$want now=${currentPolicy(context)}")
            }
    }

    /** 写入 Aerial 全局模式并立即应用到系统。 */
    fun setGlobalMode(context: Context, mode: ImmersiveMode): Boolean {
        CardeskPrefs.edit(context) {
            if (mode == ImmersiveMode.Default) remove(PREF_GLOBAL) else putString(PREF_GLOBAL, mode.key)
        }
        return applyPrefs(context)
    }

    /** 单个应用的沉浸模式；Default 表示清除该应用的覆盖、跟随全局。 */
    fun setAppMode(context: Context, pkg: String, mode: ImmersiveMode): Boolean {
        if (pkg.isBlank()) return false
        CardeskPrefs.edit(context) {
            if (mode == ImmersiveMode.Default) remove(PREF_APP_PREFIX + pkg) else putString(PREF_APP_PREFIX + pkg, mode.key)
        }
        return applyPrefs(context)
    }

    /** 兼容旧调用。 */
    fun apply(context: Context): Boolean = applyPrefs(context)

    /** 回到桌面主页时调用：始终以 Aerial 自己的沉浸设置为准写回系统。 */
    fun reapply(context: Context) {
        applyPrefs(context)
    }

    /** 清除 Aerial 的全部沉浸设置，并恢复系统栏（保留非沉浸段）。 */
    fun restoreAll(context: Context): Boolean {
        CardeskPrefs.edit(context) {
            remove(PREF_GLOBAL)
            val keys = CardeskPrefs.of(context).all.keys.filter { it.startsWith(PREF_APP_PREFIX) }
            keys.forEach { remove(it) }
        }
        val st = parse(currentPolicy(context))
        val want = buildPolicy(Parsed(foreign = st.foreign.toMutableList()))
        val cr = context.applicationContext.contentResolver
        return runCatching {
            Settings.Global.putString(cr, KEY, want)
            currentPolicy(context) == want
        }.getOrDefault(false)
    }
}