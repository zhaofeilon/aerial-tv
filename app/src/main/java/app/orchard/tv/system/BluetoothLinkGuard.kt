package app.orchard.tv.system

import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import app.orchard.tv.settings.AerialSettings

/**
 * With Settings → Personalize → 蓝牙自动断开 on, every time the car or the phone brings a Bluetooth
 * audio link up, this drops it again: the music link (A2DP sink) and the call link (HFP client).
 * Bluetooth itself stays on and the pairing stays, so the car never takes the phone's audio over
 * while Aerial is in front, and nothing has to be tapped.
 *
 * Both profile actions are the hidden system broadcasts the Bluetooth service sends; the drop is
 * the same call the old capsule button made (SystemProbe.disconnectBluetoothAudio).
 */
object BluetoothLinkGuard {
    private const val TAG = "AerialBtDrop"
    /** BluetoothA2dpSink.ACTION_CONNECTION_STATE_CHANGED: the car receives the phone's music. */
    private const val ACTION_A2DP = "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED"
    /** BluetoothHeadsetClient.ACTION_CONNECTION_STATE_CHANGED: the car takes the phone's calls. */
    private const val ACTION_HFP = "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED"
    /** A link that comes straight back must not be dropped in a loop. */
    private const val COOLDOWN_MS = 3_000L
    /** CONNECTED is reported before the link settles; dropping at once is refused. */
    private const val SETTLE_MS = 800L

    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var app: Context? = null
    private var lastDropAt = 0L
    private val drop = Runnable { dropNow() }

    /** Follows the setting: registered while it is on, gone as soon as it is off. */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        app = appContext
        if (AerialSettings.autoDropBluetoothLink) register(appContext) else unregister()
    }

    private fun register(context: Context) {
        if (receiver != null) return
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) != BluetoothProfile.STATE_CONNECTED) return
                if (!AerialSettings.autoDropBluetoothLink) return
                // One try per burst: the car reports the link more than once while it settles.
                main.removeCallbacks(drop)
                main.postDelayed(drop, SETTLE_MS)
            }
        }
        val filter = IntentFilter(ACTION_A2DP).apply { addAction(ACTION_HFP) }
        // The Bluetooth service sends these; exported is what it needs, also below Android 13.
        val registered = runCatching {
            ContextCompat.registerReceiver(context, listener, filter, ContextCompat.RECEIVER_EXPORTED)
        }.isSuccess
        if (registered) {
            receiver = listener
            Log.i(TAG, "watching the Bluetooth audio link")
            // 广播只报"状态变化"：Aerial 起来前就挂着、或刚打开开关时已经连上的手机，不会再发事件。
            // 所以注册时先主动断一次，覆盖"已经在连"的那种。
            main.removeCallbacks(drop)
            main.postDelayed(drop, SETTLE_MS)
        } else {
            Log.w(TAG, "can't watch the Bluetooth audio link; leaving it alone")
        }
    }

    private fun unregister() {
        main.removeCallbacks(drop)
        receiver?.let { runCatching { app?.unregisterReceiver(it) } }
        receiver = null
    }

    private fun dropNow() {
        val context = app ?: return
        if (!AerialSettings.autoDropBluetoothLink) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDropAt < COOLDOWN_MS) return
        lastDropAt = now
        SystemProbe.disconnectBluetoothAudio(context) { dropped ->
            Log.i(TAG, if (dropped) "Bluetooth audio link dropped" else "no Bluetooth audio link to drop")
        }
    }
}
