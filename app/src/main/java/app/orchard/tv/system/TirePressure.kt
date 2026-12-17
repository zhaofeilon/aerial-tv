package app.orchard.tv.system

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * 胎压（TPMS）读数：和「C11仪表」/原厂语音一样，从车机 logcat 的 `zza` 标签里解析
 * `TPMSBean{pos=0, singleTirePress=247, singleTireTemp=18, singleLeakSts=0}`。
 *
 * pos：0=左前 1=右前 2=左后 3=右后；singleTirePress 单位 kPa。
 * 读取 logcat 需要 `android.permission.READ_LOGS`（可用 adb 授予：
 * `adb shell pm grant app.orchard.tv android.permission.READ_LOGS`），没有权限时静默显示「--」。
 */
object TirePressure {
    private const val TAG = "AerialTire"
    private const val LOW_KPA = 200

    data class Reading(
        val pressKpa: List<Int?> = List(4) { null },
        val tempC: List<Int?> = List(4) { null },
        val leak: List<Boolean> = List(4) { false },
        val at: Long = 0L,
    ) {
        val hasData: Boolean get() = pressKpa.any { it != null } || tempC.any { it != null }
        fun isLow(pos: Int): Boolean = pressKpa.getOrNull(pos)?.let { it in 1 until LOW_KPA } == true
        fun isBad(pos: Int): Boolean = isLow(pos) || leak.getOrNull(pos) == true
    }

    var reading by mutableStateOf(Reading()); private set

    fun canRead(context: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_LOGS) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    private val POS = Regex("""pos=(\d)""")
    private val PRESS = Regex("""singleTirePress=(\d+)""")
    private val TEMP = Regex("""singleTireTemp=(-?\d+)""")
    private val LEAK = Regex("""singleLeakSts=(\d+)""")

    @Volatile private var running = false
    private var worker: Thread? = null

    fun start() {
        if (worker?.isAlive == true) return
        running = true
        worker = Thread({
            try {
                while (running) {
                    val p = runCatching {
                        ProcessBuilder("logcat", "-v", "brief", "-s", "zza:D")
                            .redirectErrorStream(true)
                            .start()
                    }.getOrNull()
                    if (p == null) {
                        sleepQuietly(10_000)
                        continue
                    }
                    try {
                        p.inputStream.bufferedReader().useLines { lines ->
                            for (line in lines) {
                                if (!running) break
                                parseLine(line)?.let(::applyFrame)
                            }
                        }
                    } finally {
                        runCatching { p.destroy() }
                    }
                    // logcat 进程退出（无权限或被杀）：过一会儿再试，不空转。
                    sleepQuietly(if (!reading.hasData) 10_000 else 2_000)
                }
            } catch (_: InterruptedException) {
            } catch (t: Throwable) {
                Log.w(TAG, "logcat tpms stopped", t)
            }
        }, "AerialTpms").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        reading = Reading()
    }

    private fun sleepQuietly(ms: Long) {
        var left = ms
        while (running && left > 0) {
            val step = minOf(left, 250L)
            try { Thread.sleep(step) } catch (_: InterruptedException) { return }
            left -= step
        }
    }

    data class Frame(val pos: Int, val pressKpa: Int?, val tempC: Int?, val leak: Boolean?)

    fun parseLine(line: String): Frame? {
        if (!line.contains("TPMSBean") && !line.contains("singleTirePress")) return null
        val pos = POS.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (pos !in 0..3) return null
        val press = PRESS.find(line)?.groupValues?.get(1)?.toIntOrNull()
        val temp = TEMP.find(line)?.groupValues?.get(1)?.toIntOrNull()
        val leakV = LEAK.find(line)?.groupValues?.get(1)?.toIntOrNull()
        val leak = leakV?.let { it == 1 }
        if (press == null && temp == null && leak == null) return null
        return Frame(pos, press, temp, leak)
    }

    private fun applyFrame(f: Frame) {
        val old = reading
        val press = old.pressKpa.toMutableList()
        val temp = old.tempC.toMutableList()
        val leak = old.leak.toMutableList()
        if (f.pressKpa != null) press[f.pos] = f.pressKpa
        if (f.tempC != null) temp[f.pos] = f.tempC
        if (f.leak != null) leak[f.pos] = f.leak
        reading = Reading(press, temp, leak, System.currentTimeMillis())
    }
}