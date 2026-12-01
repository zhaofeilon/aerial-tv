package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.provider.Settings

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

    /** 解锁油箱盖：车机上实测会下发 1224。 */
    fun unlockFuelCap(context: Context) = send(context, CODE_FUEL_CAP, 1)

    private fun send(context: Context, type: String, state: Int) {
        val intent = Intent(ACTION).putExtra("type", type).putExtra("state", state)
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND or FLAG_INCLUDE_BACKGROUND)
        runCatching { context.sendBroadcast(intent) }
    }
}
