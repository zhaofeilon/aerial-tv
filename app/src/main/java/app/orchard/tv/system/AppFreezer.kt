package app.orchard.tv.system

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.concurrent.TimeUnit

/**
 * 应用冻结（系统级停用）：
 *   冻结：pm disable-user --user 0 <pkg> —— 应用停止运行并从桌面隐藏
 *   解冻：pm enable --user 0 <pkg>
 *
 * 普通应用没有 CHANGE_COMPONENT_ENABLED_STATE 权限，依次尝试：
 *   1) PackageManager.setApplicationEnabledSetting（Aerial 被装成系统/特权应用时可用）
 *   2) root：su -c
 *   3) 本机 adbd 127.0.0.1:5555（最小 ADB 协议客户端，与 c11cluster 的一键授权相同；
 *      首次使用车机会弹「允许 USB 调试吗？」，点允许即可）
 */
object AppFreezer {
    data class Frozen(val packageName: String, val label: String)

    private const val PREFS = "app_freezer"
    private const val KEY_LIST = "frozen"

    fun isFrozen(context: Context, pkg: String): Boolean {
        val pm = context.packageManager
        val state = runCatching { pm.getApplicationEnabledSetting(pkg) }.getOrNull()
        if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
        ) return true
        // 另一种冻结方式：挂起（pm suspend），图标仍在但无法启动。
        if (Build.VERSION.SDK_INT >= 29) {
            val suspended = runCatching { pm.isPackageSuspended(pkg) }.getOrDefault(false)
            if (suspended) return true
        }
        return false
    }

    /** 已冻结应用列表：优先读记录（即使系统查询不含禁用包），再补查系统里处于停用状态的包。 */
    fun frozenApps(context: Context): List<Frozen> {
        val pm = context.packageManager
        val out = LinkedHashMap<String, String>()
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_LIST, null).orEmpty()
        for (item in saved) {
            val i = item.indexOf('|')
            if (i <= 0) continue
            val pkg = item.substring(0, i)
            val label = item.substring(i + 1)
            if (isFrozen(context, pkg)) out[pkg] = label
        }
        // 其他管理软件可能用不同方式冻结（停用/禁用/挂起），多个标志都查一遍，避免漏掉。
        val flagsList = intArrayOf(
            PackageManager.MATCH_DISABLED_COMPONENTS,
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
        )
        for (flags in flagsList) {
            val installed = runCatching { pm.getInstalledApplications(flags) }.getOrNull().orEmpty()
            for (ai in installed) {
                val pkg = ai.packageName ?: continue
                if (pkg == context.packageName || out.containsKey(pkg) || !isFrozen(context, pkg)) continue
                val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrNull() ?: pkg
                out[pkg] = label
            }
        }
        // 清理已经解冻或卸载的记录
        val valid = out.entries.map { "${it.key}|${it.value}" }.toSet()
        if (valid != saved) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_LIST, valid).apply()
        }
        return out.map { Frozen(it.key, it.value) }.sortedBy { it.label.lowercase() }
    }

    private fun remember(context: Context, pkg: String, label: String, frozen: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getStringSet(KEY_LIST, emptySet()).orEmpty()
            .filterNot { it.substringBefore('|') == pkg }
            .toMutableSet()
        if (frozen) next.add("$pkg|$label")
        prefs.edit().putStringSet(KEY_LIST, next).apply()
    }

    /** 阻塞调用，需在工作线程执行。成功返回 Result.success(Unit)，失败带可读原因。 */
    fun setFrozen(context: Context, pkg: String, frozen: Boolean): Result<Unit> {
        if (!pkg.matches(Regex("^[A-Za-z0-9_][A-Za-z0-9_.]*$"))) {
            return Result.failure(IllegalStateException("非法包名：$pkg"))
        }
        if (pkg == context.packageName) {
            return Result.failure(IllegalStateException("不能冻结 Aerial TV 自己"))
        }
        val pm = context.packageManager
        val wantFrozen = frozen
        if (isFrozen(context, pkg) == wantFrozen) {
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            remember(context, pkg, label, wantFrozen)
            return Result.success(Unit)
        }
        val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

        // 1) 直接调 PackageManager（只有系统/特权应用才会成功）
        runCatching {
            pm.setApplicationEnabledSetting(
                pkg,
                if (wantFrozen) PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                0,
            )
        }
        if (isFrozen(context, pkg) == wantFrozen) {
            remember(context, pkg, label, wantFrozen)
            return Result.success(Unit)
        }

        val shellCmd = if (wantFrozen) {
            "pm disable-user --user 0 $pkg"
        } else {
            // 兼容其他软件用 pm disable / pm suspend 做的冻结。
            "pm enable --user 0 $pkg; pm unsuspend --user 0 $pkg"
        }

        // 2) root
        runCatching { exec(arrayOf("su", "-c", shellCmd), 8000) }
        if (isFrozen(context, pkg) == wantFrozen) {
            if (wantFrozen) runCatching { exec(arrayOf("su", "-c", "am force-stop $pkg"), 4000) }
            remember(context, pkg, label, wantFrozen)
            return Result.success(Unit)
        }

        // 3) 本机 adbd（车机无线调试 / 本机 5555）
        val adbError = try {
            val out = adbShell(context, "$shellCmd 2>&1; echo __RC=$?")
            if (isFrozen(context, pkg) == wantFrozen) {
                remember(context, pkg, label, wantFrozen)
                return Result.success(Unit)
            }
            out.trim().ifEmpty { "命令已执行但状态未改变" }
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
        return Result.failure(IllegalStateException(
            "${if (wantFrozen) "冻结" else "解冻"}失败：没有系统权限，root 与本机 adbd 均不可用（$adbError）",
        ))
    }

    /**
     * 只用 root（su）执行 shell 命令，绝不回退本机 adbd。
     * 内存清理等后台自动动作走这里，避免连接 adbd 触发车机「允许 USB 调试吗？」弹窗。
     */
    fun rootShellOnce(cmd: String): Result<String> {
        val wrapped = "$cmd 2>&1; echo __RC=$?"
        return runCatching {
            val out = exec(arrayOf("su", "-c", wrapped), 8000)
            if (out.contains("__RC=0")) Result.success(out)
            else Result.failure(IllegalStateException("su: " + out.trim().take(160)))
        }.getOrElse { Result.failure(IllegalStateException("su: " + (it.message ?: it.javaClass.simpleName))) }
    }

    /** 执行一条 shell 命令（root 或本机 adbd），要求退出码为 0 才视为成功。阻塞调用。 */
    fun shellOnce(context: Context, cmd: String): Result<String> {
        val wrapped = "$cmd 2>&1; echo __RC=$?"
        val errs = StringBuilder()
        runCatching {
            val out = exec(arrayOf("su", "-c", wrapped), 8000)
            if (out.contains("__RC=0")) return Result.success(out)
            errs.append("su: ").append(out.trim().take(160))
        }.onFailure { errs.append("su: ").append(it.message ?: it.javaClass.simpleName) }
        runCatching {
            val out = adbShell(context, wrapped)
            if (out.contains("__RC=0")) return Result.success(out)
            errs.append("; adbd: ").append(out.trim().take(160))
        }.onFailure { errs.append("; adbd: ").append(it.message ?: it.javaClass.simpleName) }
        return Result.failure(IllegalStateException(errs.toString()))
    }

    /**
     * 控制中心「一键ADB」：通过 root 或本机 adbd 授予 READ_LOGS（查看胎压），
     * 同时建立/确认 adbd 授权（之后冻结/解冻 APK 的 pm disable-user 也能走通）。
     */
    fun oneClickAdb(context: Context): Result<String> {
        val pkg = context.packageName
        val res = shellOnce(context, "pm grant $pkg android.permission.READ_LOGS")
        val granted = runCatching {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) {
            Result.success("已授权 READ_LOGS：胎压可读，ADB 冻结功能可用")
        } else {
            Result.failure(IllegalStateException(res.exceptionOrNull()?.message ?: "命令已执行但未获得 READ_LOGS 权限"))
        }
    }

    private fun exec(cmd: Array<String>, timeoutMs: Long): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = StringBuilder()
        val reader = Thread {
            runCatching {
                p.inputStream.bufferedReader().useLines { seq -> seq.forEach { out.append(it).append('\n') } }
            }
        }.apply { isDaemon = true; start() }
        val finished = if (Build.VERSION.SDK_INT >= 26) {
            p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } else {
            val end = System.currentTimeMillis() + timeoutMs
            var ok = false
            while (System.currentTimeMillis() < end) {
                try {
                    p.exitValue()
                    ok = true
                    break
                } catch (_: IllegalThreadStateException) {
                    Thread.sleep(50)
                }
            }
            ok
        }
        if (!finished) {
            runCatching { p.destroy() }
            throw IllegalStateException("命令超时")
        }
        reader.join(300)
        return out.toString()
    }

    // ------------------------------------------------------------------ 最小 ADB 客户端（同 c11cluster/AdbSelfGrant）

    private const val HOST = "127.0.0.1"
    private const val PORT = 5555
    private val A_CNXN = cmd("CNXN")
    private val A_AUTH = cmd("AUTH")
    private val A_OPEN = cmd("OPEN")
    private val A_OKAY = cmd("OKAY")
    private val A_CLSE = cmd("CLSE")
    private val A_WRTE = cmd("WRTE")

    private fun cmd(s: String): Int =
        s[0].code or (s[1].code shl 8) or (s[2].code shl 16) or (s[3].code shl 24)

    private class AdbException(message: String) : Exception(message)
    private class Pkt(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private class Conn(private val ins: InputStream, private val out: OutputStream) {
        fun send(c: Int, a0: Int, a1: Int, data: ByteArray) {
            val h = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            h.putInt(c); h.putInt(a0); h.putInt(a1); h.putInt(data.size)
            var sum = 0
            for (b in data) sum += b.toInt() and 0xFF
            h.putInt(sum)
            h.putInt(c.inv())
            synchronized(this) {
                out.write(h.array())
                if (data.isNotEmpty()) out.write(data)
                out.flush()
            }
        }

        fun read(): Pkt {
            val h = readFully(24)
            val hb = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
            val c = hb.getInt(0)
            val a0 = hb.getInt(4)
            val a1 = hb.getInt(8)
            val len = hb.getInt(12)
            if (len < 0 || len > 8 * 1024 * 1024) throw AdbException("adbd 返回非法长度 $len")
            val data = if (len > 0) readFully(len) else ByteArray(0)
            return Pkt(c, a0, a1, data)
        }

        private fun readFully(n: Int): ByteArray {
            val buf = ByteArray(n)
            var got = 0
            while (got < n) {
                val r = ins.read(buf, got, n - got)
                if (r < 0) throw AdbException("adbd 已断开连接")
                got += r
            }
            return buf
        }
    }

    private fun adbShell(context: Context, shellCmd: String): String {
        val (priv, pub) = loadOrCreateKey(context)
        return Socket().use { sock ->
            sock.tcpNoDelay = true
            sock.soTimeout = 1000
            try {
                sock.connect(InetSocketAddress(HOST, PORT), 4000)
            } catch (t: Throwable) {
                throw AdbException("连不上 $HOST:$PORT（车机无线调试/网络 adb 没开）")
            }
            val conn = Conn(sock.getInputStream(), sock.getOutputStream())
            conn.send(A_CNXN, 0x01000000, 256 * 1024, "host::aerial-tv\u0000".toByteArray(Charsets.UTF_8))
            var sentSig = false
            var sentPub = false
            val deadline = System.currentTimeMillis() + 30_000
            var authed = false
            while (!authed) {
                if (System.currentTimeMillis() > deadline) {
                    throw AdbException("等待 adbd 授权超时（车机弹出「允许 USB 调试吗？」请点允许后重试）")
                }
                val p = try {
                    conn.read()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                when (p.cmd) {
                    A_CNXN -> authed = true
                    A_AUTH -> {
                        if (p.arg0 == 1 && p.data.size >= 8) {
                            if (!sentSig) {
                                conn.send(A_AUTH, 2, 0, signToken(priv, p.data))
                                sentSig = true
                            } else if (!sentPub) {
                                val kb = (adbPublicKeyBase64(pub) + "\u0000").toByteArray(Charsets.US_ASCII)
                                conn.send(A_AUTH, 3, 0, kb)
                                sentPub = true
                            } else {
                                conn.send(A_AUTH, 2, 0, signToken(priv, p.data))
                            }
                        }
                    }
                }
            }
            sock.soTimeout = 10_000
            val localId = 1
            conn.send(A_OPEN, localId, 0, ("shell:$shellCmd\u0000").toByteArray(Charsets.UTF_8))
            var remoteId = 0
            val bos = ByteArrayOutputStream()
            val readDeadline = System.currentTimeMillis() + 20_000
            var open = true
            while (open && System.currentTimeMillis() < readDeadline) {
                val p = try {
                    conn.read()
                } catch (_: SocketTimeoutException) {
                    break
                }
                when (p.cmd) {
                    A_OKAY -> if (p.arg1 == localId && remoteId == 0) remoteId = p.arg0
                    A_WRTE -> {
                        bos.write(p.data)
                        val rid = if (remoteId != 0) remoteId else p.arg0
                        conn.send(A_OKAY, localId, rid, ByteArray(0))
                    }
                    A_CLSE -> {
                        val rid = if (remoteId != 0) remoteId else p.arg0
                        runCatching { conn.send(A_CLSE, localId, rid, ByteArray(0)) }
                        open = false
                    }
                }
            }
            bos.toString("UTF-8")
        }
    }

    private fun loadOrCreateKey(context: Context): Pair<RSAPrivateKey, RSAPublicKey> {
        val f = File(context.filesDir, "adbkey.pk8")
        try {
            if (f.exists() && f.length() > 0) {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(f.readBytes())) as RSAPrivateKey
                val crt = priv as RSAPrivateCrtKey
                val pub = kf.generatePublic(RSAPublicKeySpec(crt.modulus, crt.publicExponent)) as RSAPublicKey
                return priv to pub
            }
        } catch (_: Throwable) {
        }
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val kp = gen.generateKeyPair()
        val priv = kp.private as RSAPrivateKey
        val pub = kp.public as RSAPublicKey
        runCatching { f.writeBytes(priv.encoded) }
        return priv to pub
    }

    private fun signToken(priv: RSAPrivateKey, token: ByteArray): ByteArray {
        val n = priv.modulus
        val k = (n.bitLength() + 7) / 8
        val prefix = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )
        val tLen = prefix.size + token.size
        val em = ByteArray(k)
        em[0] = 0x00
        em[1] = 0x01
        val psLen = k - 3 - tLen
        for (i in 0 until psLen) em[2 + i] = 0xFF.toByte()
        em[2 + psLen] = 0x00
        System.arraycopy(prefix, 0, em, 3 + psLen, prefix.size)
        System.arraycopy(token, 0, em, 3 + psLen + prefix.size, token.size)
        val s = BigInteger(1, em).modPow(priv.privateExponent, n)
        val sb = s.toByteArray()
        val out = ByteArray(k)
        val start = if (sb.size > k) sb.size - k else 0
        val len = sb.size - start
        System.arraycopy(sb, start, out, k - len, len)
        return out
    }

    private fun adbPublicKeyBase64(pub: RSAPublicKey): String {
        val mod = pub.modulus
        val k = 256
        val nBytes = toFixedLE(mod, k)
        val rr = BigInteger.ONE.shiftLeft(2048 * 2).mod(mod)
        val rrBytes = toFixedLE(rr, k)
        val inv = mod.modInverse(BigInteger.ONE.shiftLeft(32)).toLong() and 0xFFFFFFFFL
        val n0inv = ((1L shl 32) - inv) and 0xFFFFFFFFL
        val bb = ByteBuffer.allocate(4 + 4 + k + k + 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(k / 4)
        bb.putInt(n0inv.toInt())
        bb.put(nBytes)
        bb.put(rrBytes)
        bb.putInt(pub.publicExponent.toInt())
        return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
    }

    private fun toFixedLE(v: BigInteger, size: Int): ByteArray {
        val be = v.toByteArray()
        val start = if (be.size > size) be.size - size else 0
        val len = be.size - start
        val out = ByteArray(size)
        for (i in 0 until len) out[i] = be[be.size - 1 - i]
        return out
    }
}