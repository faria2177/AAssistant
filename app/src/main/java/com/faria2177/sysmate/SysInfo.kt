package com.faria2177.sysmate

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.io.File

object SysInfo {

    data class Mem(val total: Long, val avail: Long) {
        val used: Long get() = total - avail
        val percent: Int get() = if (total > 0) (used * 100 / total).toInt() else 0
    }

    data class Battery(
        val level: Int, val temp: Float, val voltage: Int,
        val health: String, val status: String, val plugged: String, val tech: String
    )

    data class Core(val cur: Long, val min: Long, val max: Long)

    fun ram(ctx: Context): Mem {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return Mem(mi.totalMem, mi.availMem)
    }

    fun storage(path: File): Mem? = try {
        val s = StatFs(path.path)
        Mem(s.totalBytes, s.availableBytes)
    } catch (e: Exception) {
        null
    }

    fun internal(): Mem? = storage(Environment.getDataDirectory())

    fun sdCardRoot(ctx: Context): File? =
        ctx.getExternalFilesDirs(null).drop(1).filterNotNull().firstOrNull {
            runCatching { Environment.isExternalStorageRemovable(it) }.getOrDefault(false)
        }?.let { File(it.path.substringBefore("/Android/")) }

    fun sdCard(ctx: Context): Mem? = sdCardRoot(ctx)?.let { storage(it) }

    fun battery(ctx: Context): Battery {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val volt = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }
        val status = when (i?.getIntExtra(BatteryManager.EXTRA_STATUS, 0)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }
        val plugged = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Unplugged"
        }
        val tech = i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "-"
        return Battery(pct, temp, volt, health, status, plugged, tech)
    }

    fun coreCount(): Int = Runtime.getRuntime().availableProcessors()

    private fun readLong(path: String): Long = try {
        File(path).readText().trim().toLong()
    } catch (e: Exception) {
        -1
    }

    fun cores(): List<Core> = (0 until coreCount()).map {
        val base = "/sys/devices/system/cpu/cpu$it/cpufreq/"
        Core(
            readLong(base + "scaling_cur_freq"),
            readLong(base + "cpuinfo_min_freq"),
            readLong(base + "cpuinfo_max_freq")
        )
    }

    /**
     * Android 8+ hides /proc/stat from apps, so load is estimated from
     * how high each core is clocked between its min and max frequency.
     * Returns -1 if the device hides frequencies too.
     */
    fun cpuLoad(): Int {
        val cs = cores().filter { it.max > 0 && it.cur >= 0 }
        if (cs.isEmpty()) return -1
        return cs.map {
            ((it.cur - it.min).coerceAtLeast(0) * 100 / (it.max - it.min).coerceAtLeast(1)).toInt()
        }.average().toInt().coerceIn(0, 100)
    }

    fun cpuTemp(): Float? = try {
        File("/sys/class/thermal").listFiles()
            ?.filter { it.name.startsWith("thermal_zone") }
            ?.firstNotNullOfOrNull { zone ->
                val type = runCatching { File(zone, "type").readText().lowercase() }.getOrDefault("")
                if (listOf("cpu", "soc", "tsens", "mtktscpu").any { type.contains(it) }) {
                    val t = readLong(File(zone, "temp").path)
                    when {
                        t > 1000 -> t / 1000f
                        t > 0 -> t.toFloat()
                        else -> null
                    }
                } else null
            }
    } catch (e: Exception) {
        null
    }

    /** Kills background processes of every non-system app. Call off the main thread. */
    fun boost(ctx: Context): Long {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val before = ram(ctx).avail
        ctx.packageManager.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName && it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .forEach { runCatching { am.killBackgroundProcesses(it.packageName) } }
        Thread.sleep(700)
        return (ram(ctx).avail - before).coerceAtLeast(0)
    }
}
