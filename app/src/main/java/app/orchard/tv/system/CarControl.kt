package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONObject

/**
 * 零跑 C11 车机的车控快捷指令。
 *
 * 车控 App（com.rightware.kanzi.c11carcontrol202008）注册了一个动态广播接收者
 * com.leapmotor.speech.tocarcontrol，只读两个 extra：type = 指令码，state = 档位值。
 * 车机自带语音助手就是这么控车的（见 LeapmotorIflySpeech 的 SendBroadcastUtil.sendToIVI），
 * 所以普通应用发同一个广播即可，不需要 root，也不需要自己搭 SOME/IP 客户端。
 *
 * 指令码已在车机上实测：能源模式、近光灯、示廓灯、油箱盖解锁都会让车控下发对应的
 * SOME/IP 指令（1609 / 1003 / 1002 / 1224）。
 *
 * 注意：关灯走不了这条通道。车控的灯光指令是一次只置一位的模式值
 * （1001 全关 / 1002 示廓 / 1003 近光 / 1004 自动），语音通道只接受 CARLIGHT_JINGUANG
 * 和 CARLIGHT_SHEKUODENG 的 state=1，其余（CARLIGHT_CLOSE 等）发出去车控直接忽略。
 */
object CarControl {

    private const val ACTION = "com.leapmotor.speech.tocarcontrol"

    /** 车机上的写法，等同 FLAG_RECEIVER_INCLUDE_BACKGROUND。 */
    private const val FLAG_INCLUDE_BACKGROUND = 0x01000000

    // ---- 能源模式 ----
    // 面板下发的 1609 档位值：0 纯电优先、1 燃油优先、3 极限纯电。
    // 语音通道的 POWER_MODE 用的是另一套编号：1 极限纯电、2 燃油优先、3 纯电优先。
    const val ENERGY_EV_FIRST = 0
    const val ENERGY_FUEL_FIRST = 1
    const val ENERGY_EV_MAX = 3

    /** 车控把当前能源模式镜像到 Settings.Global，普通应用免权限可读。 */
    private const val KEY_ENERGY_MODE = "strCar1609"

    private const val CODE_POWER_MODE = "POWER_MODE"
    private const val CODE_LOW_BEAM = "CARLIGHT_JINGUANG"
    private const val CODE_POSITION_LIGHT = "CARLIGHT_SHEKUODENG"
    private const val CODE_FUEL_CAP = "FUEL_TANK_CAP"

    // 后视镜折叠：实测 state 不是「开关」，而是方向。state=0 折起（eventid 1308/1309 msg 1），
    // state=1 展开（msg 0）。所以得自己记住当前是折着还是展着，不然一直折、打不开。
    private const val CODE_MIRROR_FOLD = "REARVIEW_MIRROR"

    /** 当前能源模式的面板档位值（0 / 1 / 3），读不到时返回 -1。 */
    fun energyMode(context: Context): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, KEY_ENERGY_MODE, -1) }
            .getOrDefault(-1)

    /**
     * 点一下换一种能源模式：纯电优先 → 燃油优先 → 极限纯电 → 回到纯电优先。
     * 当前模式读 [energyMode]（读不到时从纯电优先开始）。返回切换后的面板档位值。
     */
    fun cycleEnergyMode(context: Context): Int {
        val next = when (energyMode(context)) {
            ENERGY_EV_FIRST -> ENERGY_FUEL_FIRST
            ENERGY_FUEL_FIRST -> ENERGY_EV_MAX
            ENERGY_EV_MAX -> ENERGY_EV_FIRST
            else -> ENERGY_EV_FIRST
        }
        setEnergyMode(context, next)
        return next
    }

    /** 按面板档位值切能源模式。 */
    fun setEnergyMode(context: Context, panelValue: Int) {
        val state = when (panelValue) {
            ENERGY_EV_MAX -> 1
            ENERGY_FUEL_FIRST -> 2
            else -> 3
        }
        send(context, CODE_POWER_MODE, state)
    }

    fun lowBeam(context: Context, on: Boolean = true) = send(context, CODE_LOW_BEAM, if (on) 1 else 0)

    fun positionLight(context: Context) = send(context, CODE_POSITION_LIGHT, 1)

    /**
     * 灯光全关。实测近光灯指令的 state=0 就是「全关」：车控收到后一次置四位
     * 1001=1（总开关关）+ 1002/1003=0（示廓、近光），跟面板上那个「灯光关闭」完全一样。
     */
    fun lightsOff(context: Context) = send(context, CODE_LOW_BEAM, 0)

    /**
     * 当前后视镜是不是折着。车机不镜像这个状态（Settings.Global 里没有对应键），
     * 只能按我们自己发出去的指令记：进程一起就是展开的（车子上电本来也会自动展开）。
     */
    @Volatile
    private var mirrorsFolded = false

    /** 后视镜现在是折着的吗（只记我们自己发过什么，见上）。 */
    fun mirrorsFolded(): Boolean = mirrorsFolded

    /** 折起/展开外后视镜，来回切。 */
    fun toggleMirrors(context: Context) {
        val folded = mirrorsFolded
        send(context, CODE_MIRROR_FOLD, if (folded) 1 else 0)
        mirrorsFolded = !folded
    }

    @Deprecated("用 toggleMirrors", ReplaceWith("toggleMirrors(context)"))
    fun foldMirrors(context: Context) = send(context, CODE_MIRROR_FOLD, 0)

    /** 明确折起或展开后视镜（state 0=折叠，1=展开）。 */
    fun setMirrorFolded(context: Context, folded: Boolean) {
        send(context, CODE_MIRROR_FOLD, if (folded) 0 else 1)
        mirrorsFolded = folded
    }

    /** 解锁油箱盖：车机上实测会下发 1224。 */
    fun unlockFuelCap(context: Context) = send(context, CODE_FUEL_CAP, 1)

    // ---- 灯光 / 场景（CarDesk 2.0.73 车控快捷键迁移） ----
    // 近光、示廓、关灯、能源模式、后视镜、油箱盖已在车机实测；其余沿用原厂语音同款指令码，
    // 与原车车控 App 走同一广播通道。

    private const val CODE_AUTO_LIGHT = "CARLIGHT_AURO"
    private const val CODE_HIGH_BEAM = "CARLIGHT_HIGHTCTRL"
    private const val CODE_FRONT_FOG = "CARLIGHT_FRONTFOGCTL"
    private const val CODE_REAR_FOG = "CARLIGHT_REARFOGCTL"

    fun autoLight(context: Context) = send(context, CODE_AUTO_LIGHT, 2)
    fun highBeam(context: Context, on: Boolean) = send(context, CODE_HIGH_BEAM, if (on) 1 else 0)
    fun frontFog(context: Context, on: Boolean) = send(context, CODE_FRONT_FOG, if (on) 1 else 0)
    fun rearFog(context: Context, on: Boolean) = send(context, CODE_REAR_FOG, if (on) 1 else 0)

    /** 场景模式：REST_MODE / CAMPING_MODE / GUARD_MODE / SENTINEL_MODE / POWER_SAVE_MODE / EXPERIENCE_MODE。 */
    fun scene(context: Context, type: String, on: Boolean) = send(context, type, if (on) 1 else 0)

    // ---- 语义注入（空调 / 座椅 / 车窗 / 儿童锁 / 氛围灯 / 行人警示 / 后视镜加热） ----
    // 与零跑原厂语音助手同一条通道：com.iflytek.autofly.handMessage，JSON 放在 value 里；
    // 发完按语音助手同款做法连发 STOP_SPEECH，压住「好的」播报。

    private const val ACTION_HAND = "com.iflytek.autofly.handMessage"
    private const val ACTION_SPEECH_STOP = "com.leapmotor.message.speech"
    private const val VOICE_PKG = "com.leapmotor.leapmotoriflyspeechservice"
    private const val FOCUS_AIR = "airControl"
    private const val FOCUS_CAR = "carControl"

    private val main = Handler(Looper.getMainLooper())
    private val stopBurst = Runnable {
        val c = appCtx ?: return@Runnable
        runCatching {
            val intent = Intent(ACTION_SPEECH_STOP)
            intent.setPackage(VOICE_PKG)
            intent.putExtra("messageType", "STOP_SPEECH")
            c.sendBroadcast(intent)
        }
    }

    @Volatile
    private var appCtx: Context? = null

    private fun hand(context: Context, focus: String, semantic: JSONObject): Boolean {
        val ctx = context.applicationContext
        appCtx = ctx
        return runCatching {
            semantic.put(
                "service",
                when (focus) {
                    FOCUS_CAR -> "CAR_CONTROL"
                    else -> "AIR_CONTROL"
                },
            )
            val root = JSONObject()
                .put("semantic", semantic)
                .put("focus", focus)
                .put("messageType", "REQUEST")
                .put("needResponse", "YES")
                .put("operationApp", "speech")
                .put("protocolId", 0)
                .put("requestCode", (System.currentTimeMillis() % 100000).toString())
                .put("statusCode", 0)
                .put("version", "v1.0")
            val intent = Intent(ACTION_HAND)
            intent.putExtra("value", root.toString())
            intent.addFlags(FLAG_INCLUDE_BACKGROUND)
            intent.setPackage(VOICE_PKG)
            ctx.sendBroadcast(intent)
            // STOP_SPEECH：立即一次，并补发几次。
            main.removeCallbacks(stopBurst)
            stopBurst.run()
            for (d in longArrayOf(60L, 120L, 200L, 300L, 400L)) main.postDelayed(stopBurst, d)
            true
        }.getOrDefault(false)
    }

    /** 空调总电源。 */
    fun acPower(context: Context, on: Boolean): Boolean = hand(
        context, FOCUS_AIR,
        JSONObject().put("operation", if (on) "OPEN" else "CLOSE").put("name", "空调"),
    )

    /** 最大制冷（原厂语音语义：空调 最大制冷 SET）。 */
    fun acMax(context: Context): Boolean = hand(
        context, FOCUS_AIR,
        JSONObject().put("operation", "SET").put("name", "最大制冷").put("mode", "最大制冷"),
    )

    /** 空调风量加/减一档：先读 Settings.Global 里的当前风量再设置。 */
    fun stepFan(context: Context, delta: Int): Boolean {
        val cur = runCatching {
            Settings.Global.getInt(context.contentResolver, "strCarAirWind", -1)
        }.getOrDefault(-1)
        val next = when {
            cur < 0 -> if (delta > 0) 2 else 1
            delta > 0 -> (cur + 1).coerceAtMost(7)
            else -> (cur - 1).coerceAtLeast(1)
        }
        return hand(
            context, FOCUS_AIR,
            JSONObject().put("operation", "SET").put("name", "空调").put("mode", "风量").put("fan_speed", next),
        )
    }

    /** 内循环 / 外循环。 */
    fun airCirculation(context: Context, inner: Boolean): Boolean = hand(
        context, FOCUS_AIR,
        JSONObject().put("name", if (inner) "内循环" else "外循环")
            .put("mode", if (inner) "内循环" else "外循环").put("operation", "SET"),
    )

    /** 座椅加热 / 通风：level 0 关闭，1..3 档。 */
    fun seat(context: Context, driver: Boolean, heat: Boolean, level: Int): Boolean {
        val semantic = JSONObject()
            .put("name", if (driver) "主驾座椅" else "副驾座椅")
            .put("mode", if (heat) "座椅加热" else "座椅通风")
        return if (level <= 0) {
            hand(context, FOCUS_CAR, semantic.put("operation", "CLOSE"))
        } else {
            hand(context, FOCUS_CAR, semantic.put("operation", "SET").put("nameValue", level.coerceIn(1, 3).toString()))
        }
    }

    fun childLock(context: Context, on: Boolean): Boolean = hand(
        context, FOCUS_CAR, JSONObject().put("name", "儿童锁").put("operation", if (on) "OPEN" else "CLOSE"),
    )

    fun ambientLight(context: Context, on: Boolean): Boolean = hand(
        context, FOCUS_CAR, JSONObject().put("name", "氛围灯").put("operation", if (on) "OPEN" else "CLOSE"),
    )

    fun pedestrianAlert(context: Context, on: Boolean): Boolean = hand(
        context, FOCUS_CAR, JSONObject().put("name", "行人警示").put("operation", if (on) "OPEN" else "CLOSE"),
    )

    fun mirrorHeat(context: Context, on: Boolean): Boolean = hand(
        context, FOCUS_CAR, JSONObject().put("name", "后视镜加热").put("operation", if (on) "OPEN" else "CLOSE"),
    )

    /** 所有车窗：0 全关，1..100 开到对应百分比（原厂语音「关闭所有车窗」/ 开窗到 N%）。 */
    fun windows(context: Context, percent: Int): Boolean {
        val value = percent.coerceIn(0, 100)
        val semantic = JSONObject().put("name", "所有窗户").put("mode", "所有窗户")
        return if (value <= 0) {
            hand(context, FOCUS_CAR, semantic.put("operation", "CLOSE"))
        } else {
            semantic.put("operation", "SET").put("nameValue", "$value%")
            hand(context, FOCUS_CAR, JSONObject().put("action", "OPEN").put("name", "所有窗户").put("operation", "SET").put("nameValue", "$value%"))
        }
    }

    /** 回到原车桌面：原厂语音通道的「回桌面」。 */
    fun backHome(context: Context): Boolean = runCatching {
        val intent = Intent("com.leapmotor.speech.backtohome")
        intent.addFlags(FLAG_INCLUDE_BACKGROUND)
        intent.setPackage("com.leapmotor.leapmotoriflyspeechservice")
        context.sendBroadcast(intent)
        true
    }.getOrDefault(false)

    private fun send(context: Context, type: String, state: Int): Boolean {
        val intent = Intent(ACTION).putExtra("type", type).putExtra("state", state)
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND or FLAG_INCLUDE_BACKGROUND)
        return runCatching { context.sendBroadcast(intent); true }.getOrDefault(false)
    }
}
