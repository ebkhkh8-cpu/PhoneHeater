package com.example.heater

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Safety cap: heating always stops here, whatever the target. */
const val HARD_CAP_C = 45f

/** Battery temperature in °C (closest value Android exposes to the phone's temperature). */
fun batteryTempC(context: Context): Float {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
}

/**
 * Loads every CPU core twice over (2 threads per core, top priority) with a mix of
 * floating-point math and memory writes, so both the cores and the memory bus work hard.
 */
object Burner {
    @Volatile
    private var running = false
    val isRunning: Boolean get() = running

    fun on() {
        if (running) return
        running = true
        val n = Runtime.getRuntime().availableProcessors() * 2
        repeat(n) { i ->
            Thread {
                val buf = DoubleArray(1 shl 18) // 2 MB per thread
                var x = 1.0 + i
                var k = 0
                while (running) {
                    for (j in 0 until 20000) {
                        x = Math.sqrt(x * 1.0000001 + j) + Math.sin(x) * Math.cos(x) + Math.atan(x)
                        buf[(k + j * 7919) and (buf.size - 1)] += x
                    }
                    k += 31
                    if (x.isNaN() || x.isInfinite()) x = 1.0
                }
                if (buf[0] == 42.0) println(x) // keeps the JIT from dropping the work
            }.apply {
                priority = Thread.MAX_PRIORITY
                isDaemon = true
                start()
            }
        }
    }

    fun off() {
        running = false
    }
}
