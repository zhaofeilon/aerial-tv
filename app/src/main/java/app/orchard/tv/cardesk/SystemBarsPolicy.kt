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
 * 系统里的 policy_control 会被别的应用（如仪表接管、CarDesk）修改，所以这里：
 *  - 读取和界面显示都以系统 policy_control 为准，不拿本地旧偏好冒充当前状态；
 *  - 写入时保留别的应用写的非沉浸段，只更新 immersive.status / immersive.navigation；
 *  - 本地偏好只作为系统被清空时的备份。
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

    private fun globalOf(st: Parsed): ImmersiveMode =
        ImmersiveMode.of(st.statusAll, st.navAll)

    private fun appOverrideOf(st: Parsed, pkg: String): ImmersiveMode =
        ImmersiveMode.of(pkg in st.statusPkgs, pkg in st.navPkgs)

    private fun effectiveAppMode(st: Parsed, pkg: String): ImmersiveMode =
        ImmersiveMode.of(st.statusAll || pkg in st.statusPkgs, st.navAll || pkg in st.navPkgs)

    fun currentPolicy(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, KEY) }.getOrNull().orEmpty()

    /** 当前系统实际生效的全局模式（以 policy_control 为准）。 */
    fun globalMode(context: Context): ImmersiveMode = globalOf(parse(currentPolicy(context)))

    /** 当前系统实际生效的某应用沉浸覆盖（仅看该应用的独立段，不含全局）。 */
    fun appMode(context: Context, pkg: String): ImmersiveMode = appOverrideOf(parse(currentPolicy(context)), pkg)

    /** 当前设置了非默认沉浸模式的应用（来自实际 policy_control，包含别的应用写入的设置）。 */
    fun overriddenApps(context: Context): List<Pair<String, ImmersiveMode>> {
        val st = parse(currentPolicy(context))
        val pkgs = LinkedHashSet<String>().apply {
            addAll(st.statusPkgs)
            addAll(st.navPkgs)
        }
        return pkgs.map { it to effectiveAppMode(st, it) }
            .filter { it.second != ImmersiveMode.Default }
            .sortedBy { it.first }
    }

    /** 把系统实际的 policy_control 同步回本地偏好（只读系统，不修改系统）。 */
    fun syncFromSystem(context: Context) {
        val st = parse(currentPolicy(context))
        val g = globalOf(st)
        val apps = LinkedHashSet<String>().apply {
            addAll(st.statusPkgs)
            addAll(st.navPkgs)
        }.associateWith { effectiveAppMode(st, it) }.filterValues { it != ImmersiveMode.Default }
        CardeskPrefs.edit(context) {
            if (g == ImmersiveMode.Default) remove(PREF_GLOBAL) else putString(PREF_GLOBAL, g.key)
            val keys = CardeskPrefs.of(context).all.keys.filter { it.startsWith(PREF_APP_PREFIX) }
            keys.forEach { remove(it) }
            for ((pkg, mode) in apps) putString(PREF_APP_PREFIX + pkg, mode.key)
        }
    }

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

    private fun writeState(context: Context, st: Parsed): Boolean {
        val cr = context.applicationContext.contentResolver
        val want = buildPolicy(st)
        val ok = runCatching {
            val now = currentPolicy(context)
            if (now != want) Settings.Global.putString(cr, KEY, want)
            currentPolicy(context) == want
        }.onFailure { Log.w(TAG, "policy_control write failed", it) }.getOrDefault(false)
        if (!ok) {
            Log.w(TAG, "policy_control not applied (need WRITE_SECURE_SETTINGS via adb): want=$want now=${currentPolicy(context)}")
        } else {
            syncFromSystem(context)
        }
        return ok
    }

    /** 按系统当前 policy_control 合并写入全局模式，保留别的应用写的段。 */
    fun setGlobalMode(context: Context, mode: ImmersiveMode): Boolean {
        val st = parse(currentPolicy(context))
        st.statusAll = mode.hideStatus
        st.navAll = mode.hideNav
        return writeState(context, st)
    }

    /** 单个应用的沉浸模式；Default 表示清除该应用的覆盖、跟随全局。 */
    fun setAppMode(context: Context, pkg: String, mode: ImmersiveMode): Boolean {
        if (pkg.isBlank()) return false
        val st = parse(currentPolicy(context))
        st.statusPkgs.remove(pkg)
        st.navPkgs.remove(pkg)
        if (mode.hideStatus) st.statusPkgs.add(pkg)
        if (mode.hideNav) st.navPkgs.add(pkg)
        return writeState(context, st)
    }

    /** 兼容旧调用：以系统实际状态为准同步显示，不做覆盖写入。 */
    fun apply(context: Context): Boolean {
        syncFromSystem(context)
        return true
    }

    /**
     * 启动时同步：系统里已有沉浸段（可能是别的应用写的）时采纳系统状态；
     * 只有 policy_control 完全为空（例如系统重置）才用本地偏好恢复一次。
     */
    fun reapply(context: Context) {
        val raw = currentPolicy(context).trim()
        if (raw.isEmpty()) {
            val prefs = CardeskPrefs.of(context)
            val g = ImmersiveMode.of(prefs.getString(PREF_GLOBAL, null))
            val appModes = overriddenAppsFromPrefs(context)
            if (g != ImmersiveMode.Default || appModes.isNotEmpty()) {
                val st = Parsed(
                    statusAll = g.hideStatus,
                    navAll = g.hideNav,
                )
                for ((pkg, mode) in appModes) {
                    if (mode.hideStatus) st.statusPkgs.add(pkg)
                    if (mode.hideNav) st.navPkgs.add(pkg)
                }
                if (writeState(context, st)) return
            }
        }
        syncFromSystem(context)
    }

    private fun overriddenAppsFromPrefs(context: Context): List<Pair<String, ImmersiveMode>> =
        CardeskPrefs.of(context).all.mapNotNull { (k, v) ->
            if (!k.startsWith(PREF_APP_PREFIX)) return@mapNotNull null
            val mode = ImmersiveMode.of(v as? String)
            if (mode == ImmersiveMode.Default) null else k.removePrefix(PREF_APP_PREFIX) to mode
        }.sortedBy { it.first }

    /** 清除全部沉浸设置（包括别的应用写在 policy_control 里的沉浸段），并恢复系统栏。 */
    fun restoreAll(context: Context): Boolean {
        CardeskPrefs.edit(context) {
            remove(PREF_GLOBAL)
            val keys = CardeskPrefs.of(context).all.keys.filter { it.startsWith(PREF_APP_PREFIX) }
            keys.forEach { remove(it) }
        }
        val st = parse(currentPolicy(context))
        return writeState(
            context,
            Parsed(foreign = st.foreign.toMutableList()),
        )
    }
}