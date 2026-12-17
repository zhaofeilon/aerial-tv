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

    /** 热点切换放到后台线程，避免校验时阻塞主线程；返回是否已下发。 */
    fun setHotspot(context: Context, enable: Boolean): Boolean {
        val app = context.applicationContext
        Thread({
            val result = runCatching { hotspotNow(app, enable) }
                .getOrElse { "exception: ${it.javaClass.simpleName}: ${it.message}" }
            Log.i(TAG, "hotspot ${if (enable) "on" else "off"} -> $result")
        }, "cardesk-hotspot").start()
        return true
    }

    private fun hotspotNow(context: Context, enable: Boolean): String {
        val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return "no WifiManager"
        val state = apState(wm)
        if (enable && (state == 13 || state == 12)) return "already on"
        if (!enable && (state == 11 || state == 10)) return "already off"

        val errors = ArrayList<String>()
        try {
            val ok = if (enable) {
                val m = wm.javaClass.getMethod("startSoftAp", WifiConfiguration::class.java)
                m.invoke(wm, null) as? Boolean ?: false
            } else {
                val m = wm.javaClass.getMethod("stopSoftAp")
                m.invoke(wm) as? Boolean ?: false
            }
            if (ok) return "startSoftAp/stopSoftAp"
            errors.add("softAp: false")
        } catch (t: Throwable) {
            errors.add("softAp: ${(t.cause ?: t).javaClass.simpleName}: ${(t.cause ?: t).message}")
        }

        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                if (!enable) {
                    cm.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType).invoke(cm, 0)
                    return "stopTethering"
                }
                val cbClass = Class.forName("android.net.ConnectivityManager\$OnStartTetheringCallback")
                val m4 = runCatching {
                    cm.javaClass.getMethod("startTethering", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, cbClass, Handler::class.java)
                }.getOrNull()
                if (m4 != null) {
                    m4.invoke(cm, 0, false, null, null)
                    return "startTethering4"
                }
                val m3 = cm.javaClass.getMethod("startTethering", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, cbClass)
                m3.invoke(cm, 0, false, null)
                return "startTethering3"
            }
            errors.add("tethering: no ConnectivityManager")
        } catch (t: Throwable) {
            errors.add("tethering: ${(t.cause ?: t).javaClass.simpleName}: ${(t.cause ?: t).message}")
        }

        try {
            val m = wm.javaClass.getMethod("setWifiApEnabled", WifiConfiguration::class.java, Boolean::class.javaPrimitiveType)
            val ok = m.invoke(wm, null, enable) as? Boolean ?: false
            if (ok) return "setWifiApEnabled"
            errors.add("legacy: false")
        } catch (t: Throwable) {
            errors.add("legacy: ${(t.cause ?: t).javaClass.simpleName}: ${(t.cause ?: t).message}")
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