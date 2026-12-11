package com.faria2177.sysmate

import android.graphics.Point
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

class SystemInfoActivity : BaseActivity() {

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun kv(k: String, v: String): View = hbox().apply {
        addView(text(k, 14f).apply { alpha = 0.7f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(text(v, 14f, true).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
    }

    private fun section(title: String, rows: List<Pair<String, String>>): View =
        card(text(title, 17f, true), *rows.map { (k, v) -> kv(k, v) }.toTypedArray())

    private fun build() {
        val r = SysInfo.ram(this)
        val st = SysInfo.internal()
        val sd = SysInfo.sdCard(this)
        val b = SysInfo.battery(this)
        val cores = SysInfo.cores()
        val maxFreq = cores.maxOfOrNull { it.max } ?: -1
        val temp = SysInfo.cpuTemp()

        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val p = Point()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealSize(p)
            p.x to p.y
        }
        val refresh = if (Build.VERSION.SDK_INT >= 30) display?.refreshRate ?: 0f
        else @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate

        val root = vbox()
        root.addView(section("Device", listOf(
            "Manufacturer" to Build.MANUFACTURER,
            "Model" to Build.MODEL,
            "Brand" to Build.BRAND,
            "Device" to Build.DEVICE,
            "Board" to Build.BOARD,
            "Hardware" to Build.HARDWARE
        )))
        root.addView(section("Android", listOf(
            "Version" to Build.VERSION.RELEASE,
            "API level" to Build.VERSION.SDK_INT.toString(),
            "Security patch" to Build.VERSION.SECURITY_PATCH,
            "Build" to Build.DISPLAY,
            "Kernel" to (System.getProperty("os.version") ?: "-"),
            "Uptime" to fmtDuration(SystemClock.elapsedRealtime())
        )))
        root.addView(section("CPU", listOf(
            "Cores" to SysInfo.coreCount().toString(),
            "ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
            "Max frequency" to (if (maxFreq > 0) "${maxFreq / 1000} MHz" else "-"),
            "Temperature" to (temp?.let { "%.1f °C".format(it) } ?: "-")
        )))
        val mem = mutableListOf(
            "RAM total" to size(r.total),
            "RAM free" to size(r.avail),
            "Internal total" to (st?.let { size(it.total) } ?: "-"),
            "Internal free" to (st?.let { size(it.avail) } ?: "-")
        )
        if (sd != null) {
            mem.add("SD card total" to size(sd.total))
            mem.add("SD card free" to size(sd.avail))
        }
        root.addView(section("Memory & storage", mem))
        root.addView(section("Display", listOf(
            "Resolution" to "$w × $h",
            "Density" to "${resources.displayMetrics.densityDpi} dpi",
            "Refresh rate" to "%.0f Hz".format(refresh)
        )))
        root.addView(section("Battery", listOf(
            "Level" to "${b.level}%",
            "Status" to b.status,
            "Power source" to b.plugged,
            "Health" to b.health,
            "Temperature" to "%.1f °C".format(b.temp),
            "Voltage" to "${b.voltage} mV",
            "Technology" to b.tech
        )))
        root.addView(btn("Refresh") { build() })
        setScreen("System Info", root)
    }
}
