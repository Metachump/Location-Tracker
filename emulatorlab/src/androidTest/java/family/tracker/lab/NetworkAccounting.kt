package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.net.TrafficStats
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

@Suppress("DEPRECATION")
internal fun Instrumentation.requireOfflineLocation() {
    check(Build.HARDWARE == "ranchu" && Build.PRODUCT == "sdk_phone64_x86_64")
    check(Settings.Secure.getInt(targetContext.contentResolver, Settings.Secure.LOCATION_MODE) == 0)
}

private fun counters(): List<Long> {
    val uid = Process.myUid()
    return listOf(TrafficStats.getUidTxPackets(uid), TrafficStats.getUidTxBytes(uid),
        TrafficStats.getUidRxPackets(uid), TrafficStats.getUidRxBytes(uid)).also { counts ->
        check(counts.all { it >= 0 })
    }
}

/** Compare teardown and fixed-size synthetic HTTP writes with the Ethernet capture. */
internal fun Instrumentation.runAccounting() {
    val result = Bundle()
    val success = runCatching {
        requireOfflineLocation()
        for (reset in listOf(false, true)) {
            val before = counters()
            for (port in listOf(9099, 8080, 8080)) {
                Socket(Proxy.NO_PROXY).use { socket ->
                    socket.connect(InetSocketAddress("10.0.2.2", port), 5000)
                    if (reset) socket.setSoLinger(true, 0)
                    SystemClock.sleep(250)
                }
                SystemClock.sleep(1000)
            }
            val delta = counters().zip(before) { end, start -> end - start }
            check(delta.all { it > 0 })
            result.putString(if (reset) "reset" else "normal", delta.joinToString())
        }
        // Same local endpoint and response. Vary only the size of one HTTP write.
        for ((padding, paced) in listOf(100 to false, 1800 to false, 3400 to false, 3400 to true)) {
            val before = counters()
            Socket(Proxy.NO_PROXY).use { socket ->
                socket.connect(InetSocketAddress("10.0.2.2", 9099), 5000)
                socket.soTimeout = 5000
                val request = "GET / HTTP/1.1\r\nHost: 10.0.2.2:9099\r\nConnection: close\r\n" +
                    "X-Test-Padding: ${"x".repeat(padding)}\r\n\r\n"
                val bytes = request.toByteArray()
                val output = socket.getOutputStream()
                if (paced) {
                    // Same request, sent in three writes that each fit a single packet.
                    for (offset in bytes.indices step 1200) {
                        if (offset > 0) SystemClock.sleep(250)
                        output.write(bytes, offset, minOf(1200, bytes.size - offset))
                    }
                } else output.write(bytes)
                val buffer = ByteArray(1024)
                while (socket.getInputStream().read(buffer) != -1) buffer.fill(0)
            }
            SystemClock.sleep(1000)
            val delta = counters().zip(before) { end, start -> end - start }
            check(delta.all { it > 0 })
            result.putString(if (paced) "paced" else "padding$padding", delta.joinToString())
        }
    }.isSuccess
    result.putString("accounting", if (success) "PASS" else "FAIL")
    finish(if (success) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
}
