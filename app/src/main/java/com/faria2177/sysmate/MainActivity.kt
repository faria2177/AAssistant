package com.faria2177.sysmate

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.GridLayout
import kotlin.concurrent.thread

class MainActivity : BaseActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var cpu: Meter
    private lateinit var ram: Meter
    private lateinit var storage: Meter
    private lateinit var battery: Meter
    private var sd: Meter? = null

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cpu = Meter(this, "CPU")
        ram = Meter(this, "RAM")
        storage = Meter(this, "Internal storage")
        battery = Meter(this, "Battery")
        val meters = mutableListOf(cpu, ram, storage)
        if (SysInfo.sdCard(this) != null) {
            sd = Meter(this, "SD card").also { meters.add(it) }
        }
        meters.add(battery)

        val root = vbox()
        root.addView(card(text("Live status", 18f, true), *meters.toTypedArray()))

        val boostBtn = btn("⚡  Boost RAM") {}
        boostBtn.setOnClickListener {
            boostBtn.isEnabled = false
            boostBtn.text = "Boosting…"
            thread {
                val freed = SysInfo.boost(this)
                runOnUiThread {
                    boostBtn.isEnabled = true
                    boostBtn.text = "⚡  Boost RAM"
                    toast("Freed ${size(freed)}")
                    refresh()
                    BoostWidget.updateAll(this)
                }
            }
        }
        root.addView(boostBtn)

        root.addView(text("Tools", 18f, true).apply { setPadding(0, dp(12), 0, dp(4)) })
        val tools: List<Pair<String, () -> Unit>> = listOf(
            "Process Manager" to { go(AppManagerActivity::class.java, AppManagerActivity.MODE_PROCESS) },
            "App Manager\n(uninstall / backup)" to { go(AppManagerActivity::class.java, AppManagerActivity.MODE_APPS) },
            "System Cleaner" to { go(CleanerActivity::class.java) },
            "File Manager" to { go(FileManagerActivity::class.java) },
            "Batch Install\n/ Restore" to { go(BatchInstallActivity::class.java) },
            "Power Saver" to { go(PowerSaverActivity::class.java) },
            "Volume &\nRingtone" to { go(VolumeActivity::class.java) },
            "Startup Manager" to { go(StartupActivity::class.java) },
            "Battery Usage" to { tryStart(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) },
            "System Info" to { go(SystemInfoActivity::class.java) }
        )
        val grid = GridLayout(this).apply { columnCount = 2 }
        tools.forEach { (name, action) ->
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                setMargins(dp(4), dp(2), dp(4), dp(2))
            }
            grid.addView(btn(name, action).apply { minHeight = dp(64) }, lp)
        }
        root.addView(grid)

        setScreen(getString(R.string.app_name), root)
    }

    private fun go(cls: Class<*>, mode: String? = null) {
        startActivity(Intent(this, cls).apply {
            if (mode != null) putExtra(AppManagerActivity.EXTRA_MODE, mode)
        })
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun refresh() {
        val load = SysInfo.cpuLoad()
        val temp = SysInfo.cpuTemp()
        var cpuText = (if (load >= 0) "$load%" else "n/a") + " • ${SysInfo.coreCount()} cores"
        if (temp != null) cpuText += " • %.1f°C".format(temp)
        cpu.set(load.coerceAtLeast(0), cpuText)

        val r = SysInfo.ram(this)
        ram.set(r.percent, "${size(r.used)} / ${size(r.total)} (${r.percent}%)")

        SysInfo.internal()?.let {
            storage.set(it.percent, "${size(it.used)} / ${size(it.total)} (${it.percent}%)")
        }
        sd?.let { meter ->
            SysInfo.sdCard(this)?.let {
                meter.set(it.percent, "${size(it.used)} / ${size(it.total)} (${it.percent}%)")
            }
        }
        val b = SysInfo.battery(this)
        battery.set(b.level, "${b.level}% • ${b.status} • " + "%.1f°C".format(b.temp))
    }
}
