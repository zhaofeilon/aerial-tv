package app.orchard.tv.cardesk

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 一条自动任务：满足 [condition] 时执行 [action]。
 *
 * 字段沿用 CarDesk 2.0.73 的思路（条件 + 动作 + 目标 + 延迟 + 阈值 + 冷却），
 * 存储为 SharedPreferences 里的一段 JSON 数组。
 */
data class ScheduledTask(
    val id: String = UUID.randomUUID().toString(),
    val condition: String = ScheduledTasks.COND_LAUNCH,
    val action: String = ScheduledTasks.ACTION_APP,
    /** 应用包名 / 网址，依 [action] 而定。 */
    val target: String = "",
    /** 开机或进入桌面后延迟多少秒执行（0–30）。 */
    val delaySeconds: Int = 0,
    val enabled: Boolean = true,
    /** 电量阈值等数值条件用。 */
    val threshold: Int = 30,
    /** 触发后的冷却时间（秒），避免同一分钟内反复触发。 */
    val cooldownSeconds: Int = 60,
    /** 每天定时 / 时间段的开始时间，HH:mm。 */
    val time: String = "07:30",
    /** 时间段结束时间，HH:mm（仅 COND_TIME_RANGE 使用）。 */
    val endTime: String = "08:30",
    /** 星期限制，1=周一 … 7=周日，逗号分隔；空表示每天。 */
    val weekdays: String = "",
)

object ScheduledTasks {
    // ---- 条件 ----
    const val COND_BOOT = "boot"
    const val COND_LAUNCH = "launch"
    const val COND_TIME_EQ = "time_eq"
    const val COND_TIME_RANGE = "time_range"
    const val COND_DAY = "day_on"
    const val COND_NIGHT = "night_on"
    const val COND_SOC_GT = "soc_gt"
    const val COND_SOC_LT = "soc_lt"
    const val COND_LOCK = "lock_car"
    const val COND_UNLOCK = "unlock_car"
    const val COND_AC_ON = "ac_on"
    const val COND_CHILD_ON = "child_on"

    val CONDITIONS: List<Pair<String, String>> = listOf(
        COND_LAUNCH to "进入桌面后",
        COND_BOOT to "开机完成后",
        COND_TIME_EQ to "每天定时",
        COND_TIME_RANGE to "处于时间段",
        COND_DAY to "进入白天模式",
        COND_NIGHT to "进入夜间模式",
        COND_SOC_GT to "电量高于",
        COND_SOC_LT to "电量低于",
        COND_LOCK to "车辆上锁时",
        COND_UNLOCK to "车辆解锁时",
        COND_AC_ON to "空调开启时",
        COND_CHILD_ON to "儿童锁开启时",
    )

    // ---- 动作 ----
    const val ACTION_APP = "app"
    const val ACTION_URL = "url"

    const val ACTION_LIGHT_LOW_ON = "light_low_on"
    const val ACTION_LIGHT_LOW_OFF = "light_low_off"
    const val ACTION_LIGHT_POSITION = "light_position"
    const val ACTION_LIGHT_AUTO = "light_auto"
    const val ACTION_LIGHTS_OFF = "lights_off"
    const val ACTION_LIGHT_HIGH_ON = "light_high_on"
    const val ACTION_LIGHT_HIGH_OFF = "light_high_off"
    const val ACTION_LIGHT_FRONT_FOG_ON = "light_front_fog_on"
    const val ACTION_LIGHT_FRONT_FOG_OFF = "light_front_fog_off"
    const val ACTION_LIGHT_REAR_FOG_ON = "light_rear_fog_on"
    const val ACTION_LIGHT_REAR_FOG_OFF = "light_rear_fog_off"
    const val ACTION_ENERGY_EV = "energy_ev"
    const val ACTION_ENERGY_FUEL = "energy_fuel"
    const val ACTION_ENERGY_MAX = "energy_max"
    const val ACTION_MIRROR_FOLD = "mirror_fold"
    const val ACTION_MIRROR_UNFOLD = "mirror_unfold"
    const val ACTION_FUEL_CAP = "fuel_cap"
    const val ACTION_AC_ON = "ac_on"
    const val ACTION_AC_OFF = "ac_off"
    const val ACTION_AC_MAX = "ac_max"
    const val ACTION_AC_INNER = "ac_inner"
    const val ACTION_AC_OUTER = "ac_outer"
    const val ACTION_FAN_UP = "fan_up"
    const val ACTION_FAN_DOWN = "fan_down"
    const val ACTION_SEAT_HEAT_D_ON = "seat_heat_d_on"
    const val ACTION_SEAT_HEAT_D_OFF = "seat_heat_d_off"
    const val ACTION_SEAT_VENT_D_ON = "seat_vent_d_on"
    const val ACTION_SEAT_VENT_D_OFF = "seat_vent_d_off"
    const val ACTION_SEAT_HEAT_P_ON = "seat_heat_p_on"
    const val ACTION_SEAT_HEAT_P_OFF = "seat_heat_p_off"
    const val ACTION_SEAT_VENT_P_ON = "seat_vent_p_on"
    const val ACTION_SEAT_VENT_P_OFF = "seat_vent_p_off"
    const val ACTION_WINDOW_CLOSE = "window_close"
    const val ACTION_WINDOW_VENT = "window_vent"
    const val ACTION_WINDOW_OPEN = "window_open"
    const val ACTION_CHILD_LOCK_ON = "child_lock_on"
    const val ACTION_CHILD_LOCK_OFF = "child_lock_off"
    const val ACTION_AMBIENT_ON = "ambient_on"
    const val ACTION_AMBIENT_OFF = "ambient_off"
    const val ACTION_PEDESTRIAN_ON = "pedestrian_on"
    const val ACTION_PEDESTRIAN_OFF = "pedestrian_off"
    const val ACTION_MIRROR_HEAT_ON = "mirror_heat_on"
    const val ACTION_MIRROR_HEAT_OFF = "mirror_heat_off"
    const val ACTION_SCENE_SENTINEL_ON = "scene_sentinel_on"
    const val ACTION_SCENE_SENTINEL_OFF = "scene_sentinel_off"
    const val ACTION_SCENE_CAMPING_ON = "scene_camping_on"
    const val ACTION_SCENE_CAMPING_OFF = "scene_camping_off"
    const val ACTION_SCENE_REST_ON = "scene_rest_on"
    const val ACTION_SCENE_REST_OFF = "scene_rest_off"
    const val ACTION_SCENE_GUARD_ON = "scene_guard_on"
    const val ACTION_SCENE_GUARD_OFF = "scene_guard_off"
    const val ACTION_SCENE_POWER_SAVE_ON = "scene_power_save_on"
    const val ACTION_SCENE_POWER_SAVE_OFF = "scene_power_save_off"
    const val ACTION_SCENE_EXPERIENCE_ON = "scene_experience_on"
    const val ACTION_SCENE_EXPERIENCE_OFF = "scene_experience_off"
    const val ACTION_BACK_HOME = "back_home"

    const val ACTION_WIFI_ON = "wifi_on"
    const val ACTION_WIFI_OFF = "wifi_off"
    const val ACTION_HOTSPOT_ON = "hotspot_on"
    const val ACTION_HOTSPOT_OFF = "hotspot_off"
    const val ACTION_BLUETOOTH_ON = "bluetooth_on"
    const val ACTION_BLUETOOTH_OFF = "bluetooth_off"

    val ACTIONS: List<Pair<String, String>> = listOf(
        ACTION_APP to "打开应用",
        ACTION_URL to "打开网页",
        ACTION_WIFI_ON to "开启 WiFi",
        ACTION_WIFI_OFF to "关闭 WiFi",
        ACTION_HOTSPOT_ON to "开启热点",
        ACTION_HOTSPOT_OFF to "关闭热点",
        ACTION_BLUETOOTH_ON to "开启蓝牙",
        ACTION_BLUETOOTH_OFF to "关闭蓝牙",
        ACTION_AC_ON to "空调开启",
        ACTION_AC_OFF to "空调关闭",
        ACTION_AC_MAX to "最大制冷",
        ACTION_AC_INNER to "内循环",
        ACTION_AC_OUTER to "外循环",
        ACTION_FAN_UP to "风量 +1",
        ACTION_FAN_DOWN to "风量 -1",
        ACTION_SEAT_HEAT_D_ON to "主驾座椅加热 开",
        ACTION_SEAT_HEAT_D_OFF to "主驾座椅加热 关",
        ACTION_SEAT_VENT_D_ON to "主驾座椅通风 开",
        ACTION_SEAT_VENT_D_OFF to "主驾座椅通风 关",
        ACTION_SEAT_HEAT_P_ON to "副驾座椅加热 开",
        ACTION_SEAT_HEAT_P_OFF to "副驾座椅加热 关",
        ACTION_SEAT_VENT_P_ON to "副驾座椅通风 开",
        ACTION_SEAT_VENT_P_OFF to "副驾座椅通风 关",
        ACTION_LIGHT_LOW_ON to "近光灯 开",
        ACTION_LIGHT_LOW_OFF to "近光灯 关",
        ACTION_LIGHT_POSITION to "示廓灯 开",
        ACTION_LIGHT_AUTO to "自动大灯",
        ACTION_LIGHTS_OFF to "灯光全关",
        ACTION_LIGHT_HIGH_ON to "远光灯 开",
        ACTION_LIGHT_HIGH_OFF to "远光灯 关",
        ACTION_LIGHT_FRONT_FOG_ON to "前雾灯 开",
        ACTION_LIGHT_FRONT_FOG_OFF to "前雾灯 关",
        ACTION_LIGHT_REAR_FOG_ON to "后雾灯 开",
        ACTION_LIGHT_REAR_FOG_OFF to "后雾灯 关",
        ACTION_ENERGY_EV to "能源模式：纯电优先",
        ACTION_ENERGY_FUEL to "能源模式：燃油优先",
        ACTION_ENERGY_MAX to "能源模式：极限纯电",
        ACTION_MIRROR_FOLD to "后视镜折叠",
        ACTION_MIRROR_UNFOLD to "后视镜展开",
        ACTION_FUEL_CAP to "解锁油箱盖",
        ACTION_WINDOW_CLOSE to "关闭所有车窗",
        ACTION_WINDOW_VENT to "车窗通风",
        ACTION_WINDOW_OPEN to "打开所有车窗",
        ACTION_CHILD_LOCK_ON to "儿童锁 开",
        ACTION_CHILD_LOCK_OFF to "儿童锁 关",
        ACTION_AMBIENT_ON to "氛围灯 开",
        ACTION_AMBIENT_OFF to "氛围灯 关",
        ACTION_PEDESTRIAN_ON to "行人警示 开",
        ACTION_PEDESTRIAN_OFF to "行人警示 关",
        ACTION_MIRROR_HEAT_ON to "后视镜加热 开",
        ACTION_MIRROR_HEAT_OFF to "后视镜加热 关",
        ACTION_SCENE_SENTINEL_ON to "哨兵模式 开",
        ACTION_SCENE_SENTINEL_OFF to "哨兵模式 关",
        ACTION_SCENE_CAMPING_ON to "露营模式 开",
        ACTION_SCENE_CAMPING_OFF to "露营模式 关",
        ACTION_SCENE_REST_ON to "小憩模式 开",
        ACTION_SCENE_REST_OFF to "小憩模式 关",
        ACTION_SCENE_GUARD_ON to "守护模式 开",
        ACTION_SCENE_GUARD_OFF to "守护模式 关",
        ACTION_SCENE_POWER_SAVE_ON to "省电模式 开",
        ACTION_SCENE_POWER_SAVE_OFF to "省电模式 关",
        ACTION_SCENE_EXPERIENCE_ON to "体验模式 开",
        ACTION_SCENE_EXPERIENCE_OFF to "体验模式 关",
        ACTION_BACK_HOME to "回到原车桌面",
    )

    fun conditionLabel(id: String): String = CONDITIONS.firstOrNull { it.first == id }?.second ?: id
    fun actionLabel(id: String): String = ACTIONS.firstOrNull { it.first == id }?.second ?: id

    fun usesTime(condition: String) = condition == COND_TIME_EQ || condition == COND_TIME_RANGE
    fun usesEndTime(condition: String) = condition == COND_TIME_RANGE
    fun usesWeekdays(condition: String) = condition == COND_TIME_EQ || condition == COND_TIME_RANGE
    fun usesThreshold(condition: String) = condition == COND_SOC_GT || condition == COND_SOC_LT
    fun usesDelay(condition: String) = condition == COND_BOOT || condition == COND_LAUNCH
    fun needsApp(action: String) = action == ACTION_APP
    fun needsUrl(action: String) = action == ACTION_URL

    fun parseMinutes(text: String): Int {
        val parts = text.trim().split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return (h.coerceIn(0, 23) * 60 + m.coerceIn(0, 59))
    }

    fun formatMinutes(total: Int): String {
        val v = total.coerceIn(0, 24 * 60 - 1)
        return "%02d:%02d".format(v / 60, v % 60)
    }

    /** 星期几（1=周一 … 7=周日），与 LocalDate.dayOfWeek.value 一致。 */
    fun weekdayAllowed(task: ScheduledTask, weekday: Int): Boolean {
        if (task.weekdays.isBlank()) return true
        return task.weekdays.split(',').mapNotNull { it.trim().toIntOrNull() }.contains(weekday)
    }

    /** 星期文字，如「每天」「工作日」「周六,周日」。 */
    fun weekdayLabel(csv: String): String {
        val days = csv.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }
        if (days.isEmpty() || days.size == 7) return "每天"
        if (days == listOf(1, 2, 3, 4, 5)) return "工作日"
        if (days == listOf(6, 7)) return "周末"
        return days.sorted().joinToString("、") { "周" + "一二三四五六日"[it - 1] }
    }

    fun toggleWeekday(task: ScheduledTask, day: Int): ScheduledTask {
        val days = task.weekdays.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toMutableSet()
        if (!days.add(day)) days.remove(day)
        return task.copy(weekdays = days.sorted().takeIf { it.isNotEmpty() && it.size < 7 }?.joinToString(",") ?: "")
    }

    fun load(context: Context): List<ScheduledTask> {
        val raw = CardeskPrefs.of(context).getString("tasks", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                ScheduledTask(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    condition = o.optString("condition", COND_LAUNCH),
                    action = o.optString("action", ACTION_APP),
                    target = o.optString("target", ""),
                    delaySeconds = o.optInt("delaySeconds", 0).coerceIn(0, 30),
                    enabled = o.optBoolean("enabled", true),
                    threshold = o.optInt("threshold", 30).coerceIn(0, 100),
                    cooldownSeconds = o.optInt("cooldownSeconds", 60).coerceIn(0, 3600),
                    time = o.optString("time", "07:30"),
                    endTime = o.optString("endTime", "08:30"),
                    weekdays = o.optString("weekdays", ""),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, tasks: List<ScheduledTask>) {
        val arr = JSONArray()
        for (t in tasks) {
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("condition", t.condition)
                    .put("action", t.action)
                    .put("target", t.target)
                    .put("delaySeconds", t.delaySeconds)
                    .put("enabled", t.enabled)
                    .put("threshold", t.threshold)
                    .put("cooldownSeconds", t.cooldownSeconds)
                    .put("time", t.time)
                    .put("endTime", t.endTime)
                    .put("weekdays", t.weekdays),
            )
        }
        CardeskPrefs.edit(context) { putString("tasks", arr.toString()) }
    }

    fun upsert(context: Context, task: ScheduledTask) {
        val list = load(context).toMutableList()
        val i = list.indexOfFirst { it.id == task.id }
        if (i >= 0) list[i] = task else list.add(task)
        save(context, list)
        TaskCenter.onTasksChanged(context)
    }

    fun delete(context: Context, id: String) {
        save(context, load(context).filterNot { it.id == id })
        TaskCenter.onTasksChanged(context)
    }

    fun setEnabled(context: Context, id: String, on: Boolean) {
        save(context, load(context).map { if (it.id == id) it.copy(enabled = on) else it })
        TaskCenter.onTasksChanged(context)
    }
}