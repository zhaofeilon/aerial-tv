package app.orchard.tv.cardesk

import android.content.Context
import app.orchard.tv.system.CarControl
import app.orchard.tv.ui.theme.Glyph

/** 一条车控快捷键（来自 CarDesk 2.0.73 车控面板，桌面快捷块共用同一套动作）。 */
data class CarShortcut(
    val id: String,
    val label: String,
    val toggle: Boolean,
    val glyph: Glyph,
)

/**
 * 车控快捷键总表：车控快捷键页、桌面快捷块、自动任务都以这里为准。
 * 可开关的项目记录自己的开关状态（CardeskPrefs 的 ctl_<id>），再点一次关闭。
 */
object CarShortcuts {
    const val ENERGY_CYCLE = "energy_cycle"

    val GROUPS: List<Pair<String, List<CarShortcut>>> = listOf(
        "系统开关" to listOf(
            CarShortcut("wifi", "WiFi", true, Glyph.Wifi),
            CarShortcut("bluetooth", "蓝牙", true, Glyph.Bluetooth),
            CarShortcut("hotspot", "热点", true, Glyph.Hotspot),
        ),
        "空调" to listOf(
            CarShortcut("ac_power", "空调电源", true, Glyph.Power),
            CarShortcut("ac_max", "最大制冷", false, Glyph.CloudSnow),
            CarShortcut("inner_loop", "内循环", true, Glyph.Refresh),
            CarShortcut("fan_down", "风量 −", false, Glyph.Switches),
            CarShortcut("fan_up", "风量 ＋", false, Glyph.Switches),
        ),
        "座椅" to listOf(
            CarShortcut("seat_d_heat", "主驾加热", true, Glyph.Sun),
            CarShortcut("seat_d_vent", "主驾通风", true, Glyph.Cloud),
            CarShortcut("seat_p_heat", "副驾加热", true, Glyph.Sun),
            CarShortcut("seat_p_vent", "副驾通风", true, Glyph.Cloud),
        ),
        "灯光" to listOf(
            CarShortcut("low_beam", "近光", true, Glyph.Sun),
            CarShortcut("high_beam", "远光", true, Glyph.Sun),
            CarShortcut("front_fog", "前雾灯", true, Glyph.CloudFog),
            CarShortcut("rear_fog", "后雾灯", true, Glyph.CloudFog),
            CarShortcut("position_light", "示廓灯", false, Glyph.Antenna),
            CarShortcut("auto_light", "自动大灯", false, Glyph.Sun),
            CarShortcut("all_lights_off", "全关", false, Glyph.Power),
        ),
        "能源模式" to listOf(
            CarShortcut(ENERGY_CYCLE, "能源模式", false, Glyph.Bolt),
            CarShortcut("energy_ev", "纯电优先", false, Glyph.Bolt),
            CarShortcut("energy_fuel", "燃油优先", false, Glyph.Bolt),
            CarShortcut("energy_max", "极限纯电", false, Glyph.Bolt),
        ),
        "场景模式" to listOf(
            CarShortcut("scene_sentinel", "哨兵模式", true, Glyph.Shield),
            CarShortcut("scene_camping", "露营模式", true, Glyph.CloudSun),
            CarShortcut("scene_rest", "小憩模式", true, Glyph.Moon),
            CarShortcut("scene_guard", "守护模式", true, Glyph.Shield),
            CarShortcut("scene_power_save", "省电模式", true, Glyph.Bolt),
            CarShortcut("scene_experience", "体验模式", true, Glyph.Play),
        ),
        "其他" to listOf(
            CarShortcut("child_lock", "儿童锁", true, Glyph.Shield),
            CarShortcut("ambient", "氛围灯", true, Glyph.Moon),
            CarShortcut("pedestrian", "行人警示", true, Glyph.Speaker),
            CarShortcut("mirror_heat", "后视镜加热", true, Glyph.CloudSun),
            CarShortcut("mirror_fold", "后视镜折叠", true, Glyph.Refresh),
            CarShortcut("fuel_cap", "解锁油箱盖", false, Glyph.Bag),
            CarShortcut("window_close", "关闭所有车窗", false, Glyph.Move),
            CarShortcut("window_vent", "车窗通风", false, Glyph.Move),
            CarShortcut("window_open", "打开所有车窗", false, Glyph.Move),
            CarShortcut("back_home", "回原车桌面", false, Glyph.Home),
        ),
    )

    val ALL: List<CarShortcut> = GROUPS.flatMap { it.second }

    /** 下滑控制中心右侧独立面板负责的开关/能源模式，不再出现在左侧车控网格里。 */
    val RIGHT_PANEL_IDS: Set<String> = setOf(
        "wifi", "bluetooth", "hotspot",
        "energy_cycle", "energy_ev", "energy_fuel", "energy_max",
    )

    /** 默认显示在桌面的六块，对应 Aerial 原来的车控快捷（近光/示廓/关灯/油箱盖/后视镜/能源模式）。 */
    val DEFAULT_DESKTOP: List<String> = listOf(
        "low_beam", "position_light", "all_lights_off", "fuel_cap", "mirror_fold", ENERGY_CYCLE,
    )

    /** 旧版桌面的车控块 key，保持原有布局里保存的 key 还能对上。 */
    private val LEGACY_KEYS = mapOf(
        "low_beam" to "car:beam",
        "position_light" to "car:position",
        "all_lights_off" to "car:lights_off",
        "fuel_cap" to "car:fuel_cap",
        "mirror_fold" to "car:mirrors",
        ENERGY_CYCLE to "car:energy",
    )

    fun keyFor(id: String): String = LEGACY_KEYS[id] ?: "car:$id"

    fun byId(id: String): CarShortcut? = ALL.firstOrNull { it.id == id }

    /** WiFi / 蓝牙 / 热点是系统实时状态，不读 CardeskPrefs 里的记录。 */
    private val SYSTEM_IDS = setOf("wifi", "bluetooth", "hotspot")

    fun isOn(context: Context, id: String): Boolean = when (id) {
        "wifi" -> SystemToggles.isWifiOn(context)
        "bluetooth" -> SystemToggles.isBluetoothOn(context)
        "hotspot" -> SystemToggles.isHotspotOn(context)
        else -> CardeskPrefs.of(context).getBoolean("ctl_$id", false)
    }

    fun setOn(context: Context, id: String, on: Boolean) {
        CardeskPrefs.edit(context) { putBoolean("ctl_$id", on) }
    }

    /**
     * 执行一次快捷键：可开关项目自动取反并保存新状态；返回是否下发成功。
     * 桌面快捷块、快捷键页点按都调用这里。
     */
    fun execute(context: Context, id: String): Boolean {
        val shortcut = byId(id) ?: return false
        if (id == ENERGY_CYCLE) {
            return runCatching { CarControl.cycleEnergyMode(context); true }.getOrDefault(false)
        }
        val next = if (shortcut.toggle) !isOn(context, id) else true
        val ok = runCatching { runRaw(context, id, next) }.getOrDefault(false)
        if (shortcut.toggle && id !in SYSTEM_IDS) setOn(context, id, next)
        return ok
    }

    private fun runRaw(context: Context, id: String, on: Boolean): Boolean = when (id) {
        "wifi" -> SystemToggles.setWifi(context, on)
        "bluetooth" -> SystemToggles.setBluetooth(context, on)
        "hotspot" -> SystemToggles.setHotspot(context, on)
        "ac_power" -> CarControl.acPower(context, on)
        "ac_max" -> CarControl.acMax(context)
        "inner_loop" -> CarControl.airCirculation(context, on)
        "fan_down" -> CarControl.stepFan(context, -1)
        "fan_up" -> CarControl.stepFan(context, 1)
        "seat_d_heat" -> CarControl.seat(context, true, true, if (on) 1 else 0)
        "seat_d_vent" -> CarControl.seat(context, true, false, if (on) 1 else 0)
        "seat_p_heat" -> CarControl.seat(context, false, true, if (on) 1 else 0)
        "seat_p_vent" -> CarControl.seat(context, false, false, if (on) 1 else 0)
        "low_beam" -> CarControl.lowBeam(context, on)
        "high_beam" -> CarControl.highBeam(context, on)
        "front_fog" -> CarControl.frontFog(context, on)
        "rear_fog" -> CarControl.rearFog(context, on)
        "position_light" -> CarControl.positionLight(context)
        "auto_light" -> CarControl.autoLight(context)
        "all_lights_off" -> {
            listOf("low_beam", "high_beam", "front_fog", "rear_fog").forEach { setOn(context, it, false) }
            CarControl.lightsOff(context)
        }
        "energy_ev" -> {
            CarControl.setEnergyMode(context, CarControl.ENERGY_EV_FIRST)
            true
        }
        "energy_fuel" -> {
            CarControl.setEnergyMode(context, CarControl.ENERGY_FUEL_FIRST)
            true
        }
        "energy_max" -> {
            CarControl.setEnergyMode(context, CarControl.ENERGY_EV_MAX)
            true
        }
        "scene_sentinel" -> CarControl.scene(context, "SENTINEL_MODE", on)
        "scene_camping" -> CarControl.scene(context, "CAMPING_MODE", on)
        "scene_rest" -> CarControl.scene(context, "REST_MODE", on)
        "scene_guard" -> CarControl.scene(context, "GUARD_MODE", on)
        "scene_power_save" -> CarControl.scene(context, "POWER_SAVE_MODE", on)
        "scene_experience" -> CarControl.scene(context, "EXPERIENCE_MODE", on)
        "child_lock" -> CarControl.childLock(context, on)
        "ambient" -> CarControl.ambientLight(context, on)
        "pedestrian" -> CarControl.pedestrianAlert(context, on)
        "mirror_heat" -> CarControl.mirrorHeat(context, on)
        "mirror_fold" -> {
            CarControl.setMirrorFolded(context, on)
            true
        }
        "fuel_cap" -> CarControl.unlockFuelCap(context)
        "window_close" -> CarControl.windows(context, 0)
        "window_vent" -> CarControl.windows(context, 20)
        "window_open" -> CarControl.windows(context, 100)
        "back_home" -> CarControl.backHome(context)
        else -> false
    }
}