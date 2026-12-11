package com.faria2177.sysmate

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import kotlin.concurrent.thread

fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "${s / 3600}h ${(s % 3600) / 60}m" else "${s / 60}m ${s % 60}s"
}

class StartupActivity : BaseActivity() {

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private lateinit var adapter: RowAdapter<ApplicationInfo>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox(8)

        val bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val history = prefs.getString("boot_history", "")!!.lines().filter { it.contains("|") }
        val histText = if (history.isEmpty()) {
            "No restart recorded yet. Restart the phone once after installing SysMate."
        } else history.joinToString("\n") { line ->
            val (ts, dur) = line.split("|")
            "${DateFormat.format("dd MMM yyyy, hh:mm a", ts.toLong())}  —  boot took ~${dur.toLong() / 1000}s"
        }

        val silent = MaterialSwitch(this).apply {
            text = "Silent mode after phone restarts"
            isChecked = prefs.getBoolean("boot_silent", false)
            setOnCheckedChangeListener { b, v ->
                if (v && !Perms.hasDnd(this@StartupActivity)) {
                    b.isChecked = false
                    toast("Allow Do Not Disturb access, then turn this on again")
                    Perms.requestDnd(this@StartupActivity)
                } else {
                    prefs.edit().putBoolean("boot_silent", v).apply()
                }
            }
        }

        root.addView(card(
            text("Startup", 18f, true),
            text("Last boot: ${DateFormat.format("dd MMM yyyy, hh:mm a", bootAt)}\nUptime: ${fmtDuration(SystemClock.elapsedRealtime())}", 14f),
            text("Startup time history", 15f, true),
            text(histText, 13f),
            silent
        ))
        root.addView(text("Apps that start themselves at boot. Tap one → App info → Force stop or restrict background use.", 13f))

        adapter = RowAdapter<ApplicationInfo>(emptyList(), ::bindRow, { Perms.openAppInfo(this, it.packageName) })
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@StartupActivity)
            adapter = this@StartupActivity.adapter
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen("Startup Manager", root, scroll = false)
        load()
    }

    private fun load() {
        thread {
            val pm = packageManager
            @Suppress("DEPRECATION")
            val apps = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).mapNotNull { pi ->
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val boots = pi.requestedPermissions?.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED) == true
                if (boots && ai.flags and ApplicationInfo.FLAG_SYSTEM == 0 && ai.packageName != packageName) ai else null
            }.sortedBy { it.loadLabel(pm).toString().lowercase() }
            runOnUiThread { adapter.update(apps) }
        }
    }

    private fun bindRow(row: Row, ai: ApplicationInfo) {
        row.icon.setImageDrawable(ai.loadIcon(packageManager))
        row.title.text = ai.loadLabel(packageManager)
        row.sub.text = ai.packageName
        row.check.visibility = View.GONE
    }
}

/** Records boot time and applies "silent on startup". */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entry = "${System.currentTimeMillis()}|${SystemClock.elapsedRealtime()}"
        val old = prefs.getString("boot_history", "")!!.lines().filter { it.contains("|") }
        prefs.edit().putString("boot_history", (listOf(entry) + old).take(10).joinToString("\n")).apply()
        if (prefs.getBoolean("boot_silent", false)) {
            runCatching {
                ctx.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
            }
        }
        BoostWidget.updateAll(ctx)
    }
}
