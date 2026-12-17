package app.orchard.tv.cardesk

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import app.orchard.tv.system.CarControl
import java.time.LocalDateTime

/** 自动任务执行器：把任务动作映射到零跑 C11 的广播 / 语义注入通道。 */
object TaskActions {
    private const val TAG = "CardeskTasks"

    fun execute(context: Context, task: ScheduledTask): Boolean {
        val ctx = context.applicationContext
        val ok: Boolean = when (task.action) {
            ScheduledTasks.ACTION_APP -> openApp(ctx, task.target)
            ScheduledTasks.ACTION_URL -> openUrl(ctx, task.target)
            ScheduledTasks.ACTION_WIFI_ON -> SystemToggles.setWifi(ctx, true)
            ScheduledTasks.ACTION_WIFI_OFF -> SystemToggles.setWifi(ctx, false)
            ScheduledTasks.ACTION_HOTSPOT_ON -> SystemToggles.setHotspot(ctx, true)
            ScheduledTasks.ACTION_HOTSPOT_OFF -> SystemToggles.setHotspot(ctx, false)
            ScheduledTasks.ACTION_BLUETOOTH_ON -> SystemToggles.setBluetooth(ctx, true)
            ScheduledTasks.ACTION_BLUETOOTH_OFF -> SystemToggles.setBluetooth(ctx, false)
            ScheduledTasks.ACTION_AC_ON -> CarControl.acPower(ctx, true)
            ScheduledTasks.ACTION_AC_OFF -> CarControl.acPower(ctx, false)
            ScheduledTasks.ACTION_AC_MAX -> CarControl.acMax(ctx)
            ScheduledTasks.ACTION_AC_INNER -> CarControl.airCirculation(ctx, true)
            ScheduledTasks.ACTION_AC_OUTER -> CarControl.airCirculation(ctx, false)
            ScheduledTasks.ACTION_FAN_UP -> CarControl.stepFan(ctx, 1)
            ScheduledTasks.ACTION_FAN_DOWN -> CarControl.stepFan(ctx, -1)
            ScheduledTasks.ACTION_SEAT_HEAT_D_ON -> CarControl.seat(ctx, true, true, 1)
            ScheduledTasks.ACTION_SEAT_HEAT_D_OFF -> CarControl.seat(ctx, true, true, 0)
            ScheduledTasks.ACTION_SEAT_VENT_D_ON -> CarControl.seat(ctx, true, false, 1)
            ScheduledTasks.ACTION_SEAT_VENT_D_OFF -> CarControl.seat(ctx, true, false, 0)
            ScheduledTasks.ACTION_SEAT_HEAT_P_ON -> CarControl.seat(ctx, false, true, 1)
            ScheduledTasks.ACTION_SEAT_HEAT_P_OFF -> CarControl.seat(ctx, false, true, 0)
            ScheduledTasks.ACTION_SEAT_VENT_P_ON -> CarControl.seat(ctx, false, false, 1)
            ScheduledTasks.ACTION_SEAT_VENT_P_OFF -> CarControl.seat(ctx, false, false, 0)
            ScheduledTasks.ACTION_LIGHT_LOW_ON -> CarControl.lowBeam(ctx, true)
            ScheduledTasks.ACTION_LIGHT_LOW_OFF -> CarControl.lowBeam(ctx, false)
            ScheduledTasks.ACTION_LIGHT_POSITION -> CarControl.positionLight(ctx)
            ScheduledTasks.ACTION_LIGHT_AUTO -> CarControl.autoLight(ctx)
            ScheduledTasks.ACTION_LIGHTS_OFF -> CarControl.lightsOff(ctx)
            ScheduledTasks.ACTION_LIGHT_HIGH_ON -> CarControl.highBeam(ctx, true)
            ScheduledTasks.ACTION_LIGHT_HIGH_OFF -> CarControl.highBeam(ctx, false)
            ScheduledTasks.ACTION_LIGHT_FRONT_FOG_ON -> CarControl.frontFog(ctx, true)
            ScheduledTasks.ACTION_LIGHT_FRONT_FOG_OFF -> CarControl.frontFog(ctx, false)
            ScheduledTasks.ACTION_LIGHT_REAR_FOG_ON -> CarControl.rearFog(ctx, true)
            ScheduledTasks.ACTION_LIGHT_REAR_FOG_OFF -> CarControl.rearFog(ctx, false)
            ScheduledTasks.ACTION_ENERGY_EV -> { CarControl.setEnergyMode(ctx, CarControl.ENERGY_EV_FIRST); true }
            ScheduledTasks.ACTION_ENERGY_FUEL -> { CarControl.setEnergyMode(ctx, CarControl.ENERGY_FUEL_FIRST); true }
            ScheduledTasks.ACTION_ENERGY_MAX -> { CarControl.setEnergyMode(ctx, CarControl.ENERGY_EV_MAX); true }
            ScheduledTasks.ACTION_MIRROR_FOLD -> { CarControl.setMirrorFolded(ctx, true); true }
            ScheduledTasks.ACTION_MIRROR_UNFOLD -> { CarControl.setMirrorFolded(ctx, false); true }
            ScheduledTasks.ACTION_FUEL_CAP -> CarControl.unlockFuelCap(ctx)
            ScheduledTasks.ACTION_WINDOW_CLOSE -> CarControl.windows(ctx, 0)
            ScheduledTasks.ACTION_WINDOW_VENT -> CarControl.windows(ctx, 20)
            ScheduledTasks.ACTION_WINDOW_OPEN -> CarControl.windows(ctx, 100)
            ScheduledTasks.ACTION_CHILD_LOCK_ON -> CarControl.childLock(ctx, true)
            ScheduledTasks.ACTION_CHILD_LOCK_OFF -> CarControl.childLock(ctx, false)
            ScheduledTasks.ACTION_AMBIENT_ON -> CarControl.ambientLight(ctx, true)
            ScheduledTasks.ACTION_AMBIENT_OFF -> CarControl.ambientLight(ctx, false)
            ScheduledTasks.ACTION_PEDESTRIAN_ON -> CarControl.pedestrianAlert(ctx, true)
            ScheduledTasks.ACTION_PEDESTRIAN_OFF -> CarControl.pedestrianAlert(ctx, false)
            ScheduledTasks.ACTION_MIRROR_HEAT_ON -> CarControl.mirrorHeat(ctx, true)
            ScheduledTasks.ACTION_MIRROR_HEAT_OFF -> CarControl.mirrorHeat(ctx, false)
            ScheduledTasks.ACTION_SCENE_SENTINEL_ON -> CarControl.scene(ctx, "SENTINEL_MODE", true)
            ScheduledTasks.ACTION_SCENE_SENTINEL_OFF -> CarControl.scene(ctx, "SENTINEL_MODE", false)
            ScheduledTasks.ACTION_SCENE_CAMPING_ON -> CarControl.scene(ctx, "CAMPING_MODE", true)
            ScheduledTasks.ACTION_SCENE_CAMPING_OFF -> CarControl.scene(ctx, "CAMPING_MODE", false)
            ScheduledTasks.ACTION_SCENE_REST_ON -> CarControl.scene(ctx, "REST_MODE", true)
            ScheduledTasks.ACTION_SCENE_REST_OFF -> CarControl.scene(ctx, "REST_MODE", false)
            ScheduledTasks.ACTION_SCENE_GUARD_ON -> CarControl.scene(ctx, "GUARD_MODE", true)
            ScheduledTasks.ACTION_SCENE_GUARD_OFF -> CarControl.scene(ctx, "GUARD_MODE", false)
            ScheduledTasks.ACTION_SCENE_POWER_SAVE_ON -> CarControl.scene(ctx, "POWER_SAVE_MODE", true)
            ScheduledTasks.ACTION_SCENE_POWER_SAVE_OFF -> CarControl.scene(ctx, "POWER_SAVE_MODE", false)
            ScheduledTasks.ACTION_SCENE_EXPERIENCE_ON -> CarControl.scene(ctx, "EXPERIENCE_MODE", true)
            ScheduledTasks.ACTION_SCENE_EXPERIENCE_OFF -> CarControl.scene(ctx, "EXPERIENCE_MODE", false)
            ScheduledTasks.ACTION_BACK_HOME -> CarControl.backHome(ctx)
            else -> false
        }
        Log.i(TAG, "task ${task.id} [${task.condition} -> ${task.action}] ${if (ok) "executed" else "not delivered"}")
        return ok
    }

    private fun openApp(context: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            true
        }.getOrDefault(false)
    }

    private fun openUrl(context: Context, url: String): Boolean {
        val clean = url.trim()
        if (clean.isBlank()) return false
        val normalized = if (clean.contains("://")) clean else "https://$clean"
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}

/** 自动任务引擎：开机/进桌面一次性的用 AlarmManager + Handler，其余条件每 10 秒检查一次。 */
object TaskCenter {
    private const val TAG = "CardeskTasks"
    private const val ALARM_ACTION = "app.orchard.tv.cardesk.TASK_ALARM"
    private const val EXTRA_TASK_ID = "task_id"

    private val main = Handler(Looper.getMainLooper())
    private val pendingLaunch = mutableMapOf<String, Runnable>()
    private val scheduledBoot = mutableSetOf<String>()
    private var appCtx: Context? = null

    // 边缘检测状态（进程内）；val 首次观测不触发 transition 类条件。
    private val lastMatched = mutableMapOf<String, Boolean>()
    private val lastFired = mutableMapOf<String, Long>()
    private var prevLocked: Boolean? = null
    private var prevAc: Boolean? = null
    private var prevChild: Boolean? = null
    private var prevDay: Boolean? = null

    fun init(context: Context) {
        appCtx = context.applicationContext
        onTasksChanged(context)
    }

    private fun ctx(context: Context): Context = context.applicationContext.also { appCtx = it }

    fun onTasksChanged(context: Context) {
        val c = ctx(context)
        scheduleBootTasks(c)
    }

    /** 开机完成后为所有「开机完成后」任务排一次性闹钟。 */
    @Synchronized
    fun scheduleBootTasks(context: Context) {
        val c = ctx(context)
        val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // 取消旧的排程。
        for (id in scheduledBoot) am.cancel(alarmIntent(c, id))
        scheduledBoot.clear()
        for (t in ScheduledTasks.load(c)) {
            if (!t.enabled || t.condition != ScheduledTasks.COND_BOOT) continue
            val pi = alarmIntent(c, t.id)
            val trigger = System.currentTimeMillis() + t.delaySeconds * 1000L
            runCatching {
                if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                else am.setExact(AlarmManager.RTC_WAKEUP, trigger, pi)
                scheduledBoot.add(t.id)
            }.onFailure {
                runCatching { am.set(AlarmManager.RTC_WAKEUP, trigger, pi); scheduledBoot.add(t.id) }
            }
        }
    }

    private fun alarmIntent(context: Context, id: String): PendingIntent {
        val intent = Intent(context, TaskAlarmReceiver::class.java).setAction(ALARM_ACTION).putExtra(EXTRA_TASK_ID, id)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= 23) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, flags)
    }

    /** 每次回到桌面：为「进入桌面后」的任务按延迟执行。 */
    fun onHomeShown(context: Context) {
        val c = ctx(context)
        for (r in pendingLaunch.values) main.removeCallbacks(r)
        pendingLaunch.clear()
        for (t in ScheduledTasks.load(c)) {
            if (!t.enabled || t.condition != ScheduledTasks.COND_LAUNCH) continue
            val r = Runnable {
                pendingLaunch.remove(t.id)
                val fresh = ScheduledTasks.load(c).firstOrNull { it.id == t.id && it.enabled } ?: return@Runnable
                if (fresh.condition == ScheduledTasks.COND_LAUNCH) TaskActions.execute(c, fresh)
            }
            pendingLaunch[t.id] = r
            if (t.delaySeconds <= 0) main.post(r) else main.postDelayed(r, t.delaySeconds * 1000L)
        }
    }

    /** 进入桌面时取消还没执行的延迟启动（例如马上又切走了）。 */
    fun cancelPendingLaunch() {
        for (r in pendingLaunch.values) main.removeCallbacks(r)
        pendingLaunch.clear()
    }

    /** 周期检查；由 MainActivity 在 STARTED 期间每 10 秒调用一次。 */
    @Synchronized
    fun tick(context: Context) {
        val c = ctx(context)
        val tasks = ScheduledTasks.load(c).filter { it.enabled }
        if (tasks.isEmpty()) return
        val now = LocalDateTime.now()
        val minuteOfDay = now.hour * 60 + now.minute
        val weekday = now.dayOfWeek.value
        val resolver = c.contentResolver
        val soc = runCatching { Settings.Global.getInt(resolver, "strCar1005", -1) }.getOrDefault(-1).takeIf { it in 0..100 }
        val day = runCatching { Settings.Global.getInt(resolver, "C11_SREENMODE", -1) }.getOrDefault(-1).let {
            when (it) {
                1 -> true
                0 -> false
                else -> null
            }
        }
        val locked = runCatching { Settings.Global.getInt(resolver, "strCarVehicleLock", -1) }.getOrDefault(-1).let {
            when (it) {
                1 -> true
                0 -> false
                else -> null
            }
        }
        val ac = runCatching { Settings.Global.getInt(resolver, "strCarAirSwitch", -1) }.getOrDefault(-1).let {
            when (it) {
                1 -> true
                0 -> false
                else -> null
            }
        }
        val child = runCatching { Settings.Global.getInt(resolver, "strCarChildLock", -1) }.getOrDefault(-1).let {
            when (it) {
                1 -> true
                0 -> false
                else -> null
            }
        }

        for (task in tasks) {
            val cond = task.condition
            if (cond == ScheduledTasks.COND_BOOT || cond == ScheduledTasks.COND_LAUNCH) continue
            val sticky = cond == ScheduledTasks.COND_TIME_EQ || cond == ScheduledTasks.COND_TIME_RANGE ||
                cond == ScheduledTasks.COND_DAY || cond == ScheduledTasks.COND_NIGHT ||
                cond == ScheduledTasks.COND_SOC_GT || cond == ScheduledTasks.COND_SOC_LT
            val matched: Boolean
            val transition: Boolean
            when (cond) {
                ScheduledTasks.COND_TIME_EQ -> {
                    matched = scheduledToday(task, minuteOfDay, weekday) && minuteOfDay == ScheduledTasks.parseMinutes(task.time)
                    transition = false
                }
                ScheduledTasks.COND_TIME_RANGE -> {
                    val start = ScheduledTasks.parseMinutes(task.time)
                    val end = ScheduledTasks.parseMinutes(task.endTime)
                    val inRange = if (start <= end) minuteOfDay in start until end else minuteOfDay >= start || minuteOfDay < end
                    matched = scheduledToday(task, 0, weekday) && inRange && start != end
                    transition = false
                }
                ScheduledTasks.COND_DAY -> {
                    val cur = day
                    matched = cur == true && prevDay != null && prevDay == false
                    transition = true
                }
                ScheduledTasks.COND_NIGHT -> {
                    val cur = day
                    matched = cur == false && prevDay != null && prevDay == true
                    transition = true
                }
                ScheduledTasks.COND_SOC_GT -> {
                    matched = soc != null && soc > task.threshold
                    transition = false
                }
                ScheduledTasks.COND_SOC_LT -> {
                    matched = soc != null && soc < task.threshold
                    transition = false
                }
                ScheduledTasks.COND_LOCK -> {
                    val cur = locked
                    matched = cur == true && prevLocked != null && prevLocked == false
                    transition = true
                }
                ScheduledTasks.COND_UNLOCK -> {
                    val cur = locked
                    matched = cur == false && prevLocked != null && prevLocked == true
                    transition = true
                }
                ScheduledTasks.COND_AC_ON -> {
                    val cur = ac
                    matched = cur == true && prevAc != null && prevAc == false
                    transition = true
                }
                ScheduledTasks.COND_CHILD_ON -> {
                    val cur = child
                    matched = cur == true && prevChild != null && prevChild == false
                    transition = true
                }
                else -> continue
            }
            val nowMs = System.currentTimeMillis()
            val was = lastMatched[task.id] == true
            val shouldFire = if (sticky || !transition) {
                matched && !was && nowMs - (lastFired[task.id] ?: 0L) >= task.cooldownSeconds * 1000L
            } else {
                matched && nowMs - (lastFired[task.id] ?: 0L) >= task.cooldownSeconds * 1000L
            }
            if (shouldFire) {
                lastFired[task.id] = nowMs
                TaskActions.execute(c, task)
            }
            lastMatched[task.id] = matched
        }
        if (day != null) prevDay = day
        if (locked != null) prevLocked = locked
        if (ac != null) prevAc = ac
        if (child != null) prevChild = child
    }

    private fun scheduledToday(task: ScheduledTask, minuteOfDay: Int, weekday: Int): Boolean =
        ScheduledTasks.weekdayAllowed(task, weekday)
}

/** 开机延迟任务的闹钟接收器。 */
class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "app.orchard.tv.cardesk.TASK_ALARM") return
        val id = intent.getStringExtra("task_id") ?: return
        val task = ScheduledTasks.load(context).firstOrNull {
            it.id == id && it.enabled && it.condition == ScheduledTasks.COND_BOOT
        } ?: return
        TaskActions.execute(context, task)
    }
}