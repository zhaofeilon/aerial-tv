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

    // 后视镜折叠：车机上实测 state 固定 0，点一次折、再点一次展开（车自己知道当前状态）。
    // 车控收到后下发 eventid 1308 / 1309。
    private const val CODE_MIRROR_FOLD = "REARVIEW_MIRROR"

    /** 当前能源模式的面板档位值（0 / 1 / 3），读不到时返回 -1。 */
    fun energyMode(context: Context): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, KEY_ENERGY_MODE, -1) }
            .getOrDefault(-1)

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

    /** 折起/展开外后视镜，来回切。 */
    fun foldMirrors(context: Context) = send(context, CODE_MIRROR_FOLD, 0)

    /** 解锁油箱盖：车机上实测会下发 1224。 */
    fun unlockFuelCap(context: Context) = send(context, CODE_FUEL_CAP, 1)

    private fun send(context: Context, type: String, state: Int) {
        val intent = Intent(ACTION).putExtra("type", type).putExtra("state", state)
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND or FLAG_INCLUDE_BACKGROUND)
        runCatching { context.sendBroadcast(intent) }
    }
}
