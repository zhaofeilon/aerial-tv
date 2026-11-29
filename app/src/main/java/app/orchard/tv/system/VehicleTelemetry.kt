package app.orchard.tv.system

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.orchard.tv.settings.AerialSettings
import java.net.InetSocketAddress
import java.net.Socket

/**
 * The car's own numbers, read from the head unit's diagnostic gateway: the battery's state of
 * charge, the pack voltage, and — once their DIDs are known — the four tyre pressures.
 *
 * Nothing here writes. A UDS ReadDataByIdentifier (0x22) is sent over the TCP gateway the C11's
 * cockpit exposes (192.168.1.1:30086, service 0x22 on CAN 0x02D2, answers as 0x62 …), as the
 * read-only probe that shipped with that car does (see leap-can-notes). A read request cannot
 * change anything in the vehicle; a write would be another matter entirely.
 *
 * Which DIDs answer is not known for the tyres: the probe reads the battery (SOC 0x01F0, pack
 * voltage 0x01A0) and lists the tyre signals by name without a decode. [AerialSettings.vehicleTireDids]
 * stays empty until a read is seen to answer, filled in with ConfigReceiver's vehicle_tire_dids;
 * a blank value shows as "—" rather than a made-up number.
 */
object VehicleTelemetry {
    /** What the last round got. [replied] false means the gateway was not heard from at all. */
    data class Reading(
        val soc: Float? = null,
        val packVoltage: Float? = null,
        val pressures: List<Float?> = emptyList(),
        val replied: Boolean = false,
        val at: Long = 0L,
    )

    var reading by mutableStateOf(Reading()); private set

    private const val CONNECT_MS = 1200
    private const val READ_MS = 700
    private const val FAST_MS = 5_000L
    private const val SLOW_MS = 15_000L
    private const val SOC_DID = 0x01F0
    private const val PACK_DID = 0x01A0
    private const val DEFAULT_PORT = 30086

    /**
     * How the bytes might be framed on the wire. A gateway that speaks UDS straight takes the
     * request as it is; one that passes ISO-TP to the ECU wants the single-frame length byte; one
     * that routes by CAN id wants it in front. The first that answers is kept for the next reads,
     * so a wrong guess costs one timeout once, not one per DID.
     */
    private val FRAMES: List<(ByteArray) -> ByteArray> = listOf(
        { it },
        { byteArrayOf(0x03) + it },
        { byteArrayOf(0x02, 0xD2.toByte()) + it },
    )

    @Volatile private var accepted = -1
    @Volatile private var running = false
    private var worker: Thread? = null

    fun setEnabled(on: Boolean) {
        if (on) start() else stop()
    }

    fun start() {
        if (worker?.isAlive == true) return
        running = true
        worker = Thread({
            // Turning the card off interrupts this thread to end it at once; an InterruptedException
            // that reached the top of a thread kills the process (FATAL EXCEPTION: AerialVehicle),
            // so the wait is caught here and the loop just ends.
            try {
                while (running) {
                    val fresh = runCatching { round() }.getOrElse { Reading() }
                    reading = fresh
                    val step = if (fresh.replied) FAST_MS else SLOW_MS
                    var waited = 0L
                    while (running && waited < step) {
                        Thread.sleep(250)
                        waited += 250
                    }
                }
            } catch (_: InterruptedException) {
                // Finishing early; nothing else to do.
            }
        }, "AerialVehicle").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        reading = Reading()
    }

    private fun round(): Reading {
        val (host, port) = endpoint(AerialSettings.vehicleGateway)
        val tyres = AerialSettings.vehicleTireDids
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_MS)
            socket.soTimeout = READ_MS
            val soc = read(socket, SOC_DID, 2)
            val pack = read(socket, PACK_DID, 4)
            val pressures = tyres.map { did -> read(socket, did, 2)?.let(::bar) }
            return Reading(
                // Average SoC, 0.1 % a bit (multiplier 1000 / divisor 10000 in the probe's table).
                soc = soc?.let { unsigned(it).toFloat() / 10f },
                // Pack voltage, 1 mV a bit (10 / 10000).
                packVoltage = pack?.let { unsigned(it).toFloat() / 1000f },
                pressures = pressures,
                replied = soc != null || pack != null || pressures.any { it != null },
                at = System.currentTimeMillis(),
            )
        }
    }

    /** The DID's answer bytes, or null when nothing came back. */
    private fun read(socket: Socket, did: Int, bytes: Int): ByteArray? {
        val request = byteArrayOf(0x22, (did shr 8).toByte(), did.toByte())
        val order = if (accepted in FRAMES.indices) listOf(accepted) + FRAMES.indices.filter { it != accepted } else FRAMES.indices.toList()
        for (index in order) {
            drain(socket)
            runCatching {
                socket.getOutputStream().apply {
                    write(FRAMES[index](request))
                    flush()
                }
            }.getOrElse { return null }
            val reply = receive(socket) ?: continue
            val from = find(reply, did) ?: continue
            val data = reply.copyOfRange(from, reply.size)
            if (data.size < bytes) continue
            accepted = index
            return data.copyOf(bytes)
        }
        return null
    }

    /** Where the DID's positive answer (0x62, high, low) starts, just past it. */
    private fun find(reply: ByteArray, did: Int): Int? {
        for (i in 0..reply.size - 3) {
            if (reply[i] == 0x62.toByte() && reply[i + 1] == (did shr 8).toByte() && reply[i + 2] == did.toByte()) return i + 3
        }
        return null
    }

    private fun receive(socket: Socket): ByteArray? {
        val buffer = ByteArray(256)
        val n = runCatching { socket.getInputStream().read(buffer) }.getOrNull() ?: return null
        return if (n <= 0) null else buffer.copyOf(n)
    }

    /** Anything already on the socket would answer for the request about to go out. */
    private fun drain(socket: Socket) {
        socket.soTimeout = 1
        runCatching { while (socket.getInputStream().read(ByteArray(64)) > 0) Unit }
        socket.soTimeout = READ_MS
    }

    private fun unsigned(data: ByteArray): Int {
        var value = 0
        for (b in data) value = (value shl 8) or (b.toInt() and 0xFF)
        return value
    }

    /** A raw 2-byte pressure as bar, when it is a pressure at all (0.5 to 6 bar). */
    private fun bar(data: ByteArray): Float? {
        val kpa = unsigned(data)
        if (kpa !in 50..600) return null
        return kpa / 100f
    }

    private fun endpoint(text: String): Pair<String, Int> {
        val colon = text.lastIndexOf(':')
        val host = if (colon > 0) text.substring(0, colon) else text
        val port = if (colon > 0) text.substring(colon + 1).toIntOrNull() ?: DEFAULT_PORT else DEFAULT_PORT
        return host.trim() to port
    }

    /**
     * What the gateway answers for these DIDs, for checking a car without the card: the raw bytes,
     * so a reply that is framed differently, or one that is a negative answer (0x7F), shows up.
     * Runs off the card's watcher and does not touch its state.
     */
    fun probe(dids: List<Int>, endpoint: String = AerialSettings.vehicleGateway): String {
        val (host, port) = endpoint(endpoint)
        val parts = mutableListOf<String>()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_MS)
            socket.soTimeout = READ_MS
            for (did in dids) {
                var answer = "no reply"
                for (frame in FRAMES) {
                    drain(socket)
                    val ok = runCatching {
                        socket.getOutputStream().apply {
                            write(frame(byteArrayOf(0x22, (did shr 8).toByte(), did.toByte())))
                            flush()
                        }
                    }.isSuccess
                    if (!ok) break
                    val reply = receive(socket) ?: continue
                    answer = reply.joinToString(" ") { "%02X".format(it) }
                    break
                }
                parts += "%04X=%s".format(did, answer)
            }
        }
        return "$host:$port ${parts.joinToString(" | ")}"
    }
}
