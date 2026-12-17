package app.orchard.tv.cardesk

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Handler
import android.util.Log

/**
 * 自动任务用的系统开关：Wi‑Fi、蓝牙、热点。
 * 热点沿用 CarDesk 2.0.73 的 HotspotController 思路：依次尝试 startSoftAp / stopSoftAp、
 * ConnectivityManager.startTethering / stopTethering、旧版 setWifiApEnabled，
 * 车机固件允许其中任意一条通道即可生效。
 */
object SystemToggles {
    private const val TAG = "CardeskToggles"

    fun isWifiOn(context: Context): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wm?.isWifiEnabled == true
    }.getOrDefault(false)

    fun isBluetoothOn(context: Context): Boolean = runCatching {
        BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
    }.getOrDefault(false)

    fun isHotspotOn(context: Context): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        val state = apState(wm)
        state == 13 || state == 12
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun setWifi(context: Context, enable: Boolean): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        return runCatching {
            if (wm.isWifiEnabled == enable) true else wm.setWifiEnabled(enable)
        }.onFailure { Log.w(TAG, "wifi toggle failed", it) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun setBluetooth(context: Context, enable: Boolean): Boolean {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return false
        return runCatching {
            @Suppress("DEPRECATION")
            if (enable) adapter.enable() else adapter.disable()
        }.onFailure { Log.w(TAG, "bluetooth toggle failed", it) }.getOrDefault(false)
    }

    /** 热点切换（同步）：依次尝试 startSoftAp / setWifiApEnabled，返回是否已下发。 */
    fun setHotspot(context: Context, enable: Boolean): Boolean = setHotspotNow(context, enable)

    fun setHotspotNow(context: Context, enable: Boolean): Boolean {
        val app = context.applicationContext
        val result = runCatching { hotspotNow(app, enable) }
            .getOrElse { "exception: ${it.javaClass.simpleName}: ${it.message}" }
        Log.i(TAG, "hotspot ${if (enable) "on" else "off"} -> $result")
        return !result.startsWith("failed") && !result.startsWith("exception")
    }

    /** 绕过 Android 9 隐藏 API 黑名单，否则 setWifiApEnabled / startSoftAp 反射会被拦截。 */
    @Suppress("PrivateApi")
    private var hiddenApiExempted = false
    private fun exemptHiddenApis() {
        if (hiddenApiExempted) return
        hiddenApiExempted = true
        runCatching {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val classArrayClass = java.lang.reflect.Array.newInstance(Class::class.java, 0).javaClass
            val getDeclaredMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod", String::class.java, classArrayClass,
            )
            val vmRuntimeClass = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val noParams = java.lang.reflect.Array.newInstance(Class::class.java, 0) as Array<Class<*>>
            val getRuntime = getDeclaredMethod.invoke(vmRuntimeClass, "getRuntime", noParams) as java.lang.reflect.Method
            val stringArrayClass = java.lang.reflect.Array.newInstance(String::class.java, 0).javaClass
            val setExemptions = getDeclaredMethod.invoke(
                vmRuntimeClass, "setHiddenApiExemptions", arrayOf<Class<*>>(stringArrayClass),
            ) as java.lang.reflect.Method
            val runtime = getRuntime.invoke(null)
            val args: Any = arrayOf("L")
            setExemptions.invoke(runtime, args)
        }.onFailure { Log.w(TAG, "hidden api exemption failed: ${it.message}") }
    }

    private fun hotspotNow(context: Context, enable: Boolean): String {
        exemptHiddenApis()
        val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return "failed (no WifiManager)"
        val state = apState(wm)
        if (enable && (state == 13 || state == 12)) return "already on"
        if (!enable && (state == 11 || state == 10)) return "already off"

        val errors = ArrayList<String>()
        val apConfig = runCatching {
            WifiManager::class.java.getMethod("getWifiApConfiguration").apply { isAccessible = true }.invoke(wm) as? WifiConfiguration
        }.getOrNull()

        // 1) Android 9 的 startSoftAp / stopSoftAp（比 setWifiApEnabled 更容易放行）
        try {
            if (enable) {
                val m = WifiManager::class.java.getMethod("startSoftAp", WifiConfiguration::class.java)
                m.isAccessible = true
                val withCfg = runCatching {
                    if (apConfig != null) (m.invoke(wm, apConfig) as? Boolean) ?: false else false
                }.getOrDefault(false)
                val withNull = if (withCfg) true else runCatching { (m.invoke(wm, null) as? Boolean) ?: false }.getOrDefault(false)
                if (withCfg || withNull) return "startSoftAp"
            } else {
                val m = WifiManager::class.java.getMethod("stopSoftAp")
                m.isAccessible = true
                if ((m.invoke(wm) as? Boolean) == true) return "stopSoftAp"
            }
            errors.add("softAp: false")
        } catch (t: Throwable) {
            val c = t.cause ?: t
            errors.add("softAp: ${c.javaClass.simpleName}: ${c.message}")
        }

        // 2) 旧版 setWifiApEnabled（带真实配置再试空配置）
        try {
            val m = WifiManager::class.java.getMethod(
                "setWifiApEnabled", WifiConfiguration::class.java, Boolean::class.javaPrimitiveType,
            )
            m.isAccessible = true
            fun attempt(cfg: WifiConfiguration?): Boolean = runCatching {
                (m.invoke(wm, cfg, enable) as? Boolean) ?: false
            }.getOrDefault(false)
            if ((apConfig != null && attempt(apConfig)) || attempt(null)) return "setWifiApEnabled"
            errors.add("legacy: false")
        } catch (t: Throwable) {
            val c = t.cause ?: t
            errors.add("legacy: ${c.javaClass.simpleName}: ${c.message}")
        }
        return "failed (${errors.joinToString("; ")})"
    }

    private fun apState(wm: WifiManager): Int = runCatching {
        (wm.javaClass.getMethod("getWifiApState").invoke(wm) as? Int) ?: -1
    }.getOrElse {
        runCatching {
            if (wm.javaClass.getMethod("isWifiApEnabled").invoke(wm) as? Boolean == true) 13 else 11
        }.getOrDefault(-1)
    }
}