package app.orchard.tv.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import app.orchard.tv.settings.AerialSettings

/**
 * 零跑 C11：导航播报时，方向盘上的音量轮调的也是导航音量。
 *
 * 车机的音量不是 Android 的 stream 音量，而是拆成六条总线（BUS00_MEDIA、BUS02_NAV_GUIDANCE……），
 * 每条对应一个 Settings.Global 键（C11_MUSIC / C11_NAVI / C11_CALL / C11_SPEECH / C11_BT / C11_ALARM）。
 * 音量轮的事件走 SOME/IP 到 com.leapmotor.leapmotoriflyspeechservice 的 VolumeControlDialog，
 * 它只看 AUDIO_FOCUS_STATE_VALUE 的高四位（& 0xF0）决定调哪一路：
 *
 *   0x00 / 0x10 媒体 · 0x20 / 0x30 导航 · 0x40 电话 · 0x50 语音
 *
 * 内置高德会通过它自己的 autosdk 告诉车机"我在播报"，高四位就切到 0x2x；CarPlay（diplay）播报时
 * 只是另外拉一条 usage=USAGE_ASSISTANCE_NAVIGATION_GUIDANCE 的音轨（声音确实走导航总线、媒体被 duck），
 * 但整个会话只持一个媒体焦点，高四位一直停在媒体档 —— 所以音量轮调的是媒体。
 *
 * 这里做的：监听到导航引导音轨开始播，先记下原值，把高四位顶成导航；播报结束（连着两段之间留
 * [HOLD_MS] 的余量）再写回原值。只有播报那几秒生效，平时一点不碰。
 *
 * 注意：这个键同时驱动 DSP 增益，改动会让正在响的那一路音量跟着变一下，所以还原要快、要可靠：
 * 有 [MAX_HOLD_MS] 兜底、有进程被杀后下次启动还原（[PREF_SAVED]），并且只写回自己写进去的那个值
 * （车机自己换过档就不管了）。
 *
 * 只在有 AUDIO_FOCUS_STATE_VALUE 这个键的车机上生效（按设置项检测），别的机器上什么都不注册。
 */
object NavVolumeGuard {
    private const val TAG = "AerialNavVol"

    private const val KEY_FOCUS = "AUDIO_FOCUS_STATE_VALUE"
    private const val CHANNEL_MASK = 0xF0
    private const val CHANNEL_NAV = 0x20
    private const val CHANNEL_NAV_ALT = 0x30
    private const val CHANNEL_CALL = 0x40

    private const val PREFS = "nav_volume_guard"
    /** 顶掉之前的原值；进程被杀后靠它还原。 */
    private const val PREF_SAVED = "saved_focus"

    /** 两段播报之间会断开一下，还原往后压这么久，免得一句一顶一还原地抖。 */
    private const val HOLD_MS = 5_000L
    /** 回调漏了也不能一直顶着。 */
    private const val MAX_HOLD_MS = 30_000L
    /** 车机的 AudioService 有时在这之后才写自己的一下，稍后确认一次。 */
    private const val VERIFY_MS = 400L

    private val main = Handler(Looper.getMainLooper())
    private var callback: AudioManager.AudioPlaybackCallback? = null
    private var app: Context? = null
    /** 有它才能在收尾前再问一句"还在播吗"。 */
    private var audio: AudioManager? = null
    private var overridden = false
    private var savedValue = -1
    private var heldValue = -1

    /** 跟着设置走：开着才注册，关掉立刻还原。 */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        app = appContext
        restoreFromLastRun(appContext)
        if (AerialSettings.navWheel) register(appContext) else stop()
    }

    private fun register(context: Context) {
        if (callback != null) return
        if (Build.VERSION.SDK_INT < 26) return
        // 没有这个键就不是这台车，别管。
        if (focus(context) < 0) {
            Log.i(TAG, "no $KEY_FOCUS on this device; leaving the wheel alone")
            return
        }
        if (adopt(context)) {
            Log.i(TAG, "watching navigation playback")
        } else {
            Log.w(TAG, "can't watch navigation playback; leaving the wheel alone")
        }
    }

    @RequiresApi(26)
    private fun adopt(context: Context): Boolean {
        val manager = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
            .getOrNull() ?: return false
        val listener = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                // The list handed over here holds every player the system knows, idle ones too; only
                // the active list says whether a prompt is sounding right now.
                val nav = runCatching {
                    manager.activePlaybackConfigurations.any { it.isNavGuidance() }
                }.getOrDefault(false)
                main.removeCallbacks(release)
                main.removeCallbacks(verify)
                if (nav) {
                    take()
                } else if (overridden) {
                    main.postDelayed(release, HOLD_MS)
                }
            }
        }
        val ok = runCatching { manager.registerAudioPlaybackCallback(listener, main) }.isSuccess
        if (ok) {
            callback = listener
            audio = manager
        }
        return ok
    }

    private fun stop() {
        main.removeCallbacks(release)
        main.removeCallbacks(verify)
        restore()
        if (Build.VERSION.SDK_INT >= 26) callback?.let { cb -> unwatch(cb) }
        callback = null
        audio = null
    }

    /** 播报开始：把当前声道顶成导航，原值记下来。 */
    private fun take() {
        val context = app ?: return
        if (overridden) {
            main.postDelayed(verify, VERIFY_MS)
            return
        }
        val current = focus(context)
        if (current < 0) return
        // 车机自己已经切到导航（内置高德播报时就是这样）就不用管；打电话时别抢。
        val channel = current and CHANNEL_MASK
        if (channel == CHANNEL_NAV || channel == CHANNEL_NAV_ALT) return
        if (channel == CHANNEL_CALL) return
        // 低四位是音源，留着；只换高四位的声道。
        val next = (current and CHANNEL_MASK.inv()) or CHANNEL_NAV
        if (!write(context, next)) return
        overridden = true
        savedValue = current
        heldValue = next
        prefs(context).edit().putInt(PREF_SAVED, current).apply()
        main.postDelayed(verify, VERIFY_MS)
        main.postDelayed(release, MAX_HOLD_MS)
        Log.i(TAG, "navigation speaks: wheel -> navigation (0x${current.toString(16)} -> 0x${next.toString(16)})")
    }

    /** 车机自己的 AudioService 有时随后又写一次，确认一遍；只在还该顶着的时候补。 */
    private val verify: Runnable = Runnable {
        val context = app ?: return@Runnable
        if (!overridden) return@Runnable
        if (focus(context) != heldValue) write(context, heldValue)
    }

    /** 播报结束：写回原值。 */
    private val release: Runnable = Runnable {
        if (!overridden) return@Runnable
        // 一段很长的播报也会走到这里的兜底计时：还在响就再等一轮，别把声道抢回来。
        if (Build.VERSION.SDK_INT >= 26 && navSounding()) {
            main.postDelayed(release, HOLD_MS)
            return@Runnable
        }
        restore()
    }

    private fun restore() {
        if (!overridden) return
        val context = app ?: return
        val current = focus(context)
        val saved = savedValue
        val held = heldValue
        overridden = false
        savedValue = -1
        heldValue = -1
        prefs(context).edit().remove(PREF_SAVED).apply()
        // 只写回自己顶进去的那个值：这几秒里车机自己换过档（比如来了电话）就别动。
        if (current == held && saved >= 0) {
            write(context, saved)
            Log.i(TAG, "navigation done: wheel back to media (0x${held.toString(16)} -> 0x${saved.toString(16)})")
        } else {
            Log.i(TAG, "navigation done: wheel left as it is (0x${current.toString(16)})")
        }
    }

    /** 上次进程被杀时还顶着：启动先还原，别让音量轮一直对着导航。 */
    private fun restoreFromLastRun(context: Context) {
        val pending = prefs(context).getInt(PREF_SAVED, -1)
        if (pending < 0) return
        prefs(context).edit().remove(PREF_SAVED).apply()
        val current = focus(context)
        val channel = current and CHANNEL_MASK
        if (current < 0) return
        if (channel == CHANNEL_NAV || channel == CHANNEL_NAV_ALT) {
            write(context, pending)
            Log.i(TAG, "left over from the last run: wheel back to media (0x${current.toString(16)} -> 0x${pending.toString(16)})")
        }
    }

    @RequiresApi(26)
    private fun unwatch(cb: AudioManager.AudioPlaybackCallback) {
        val context = app ?: return
        runCatching {
            (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                .unregisterAudioPlaybackCallback(cb)
        }
    }

    @RequiresApi(26)
    private fun navSounding(): Boolean = runCatching {
        audio?.activePlaybackConfigurations?.any { it.isNavGuidance() } == true
    }.getOrDefault(false)

    @RequiresApi(26)
    private fun AudioPlaybackConfiguration.isNavGuidance(): Boolean =
        audioAttributes.usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE

    private fun focus(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, KEY_FOCUS, -1)
    }.getOrDefault(-1)

    private fun write(context: Context, value: Int): Boolean = runCatching {
        Settings.Global.putInt(context.contentResolver, KEY_FOCUS, value)
    }.getOrDefault(false).also {
        if (!it) Log.w(TAG, "can't write $KEY_FOCUS (WRITE_SECURE_SETTINGS?)")
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
