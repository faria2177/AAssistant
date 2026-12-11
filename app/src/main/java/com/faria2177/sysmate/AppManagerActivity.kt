package com.faria2177.sysmate

import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlin.concurrent.thread

/**
 * Two modes:
 *  - process: apps that are active (not force-stopped) → kill background processes
 *  - apps: all installed apps → batch uninstall, APK backup
 */
class AppManagerActivity : BaseActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_PROCESS = "process"
        const val MODE_APPS = "apps"
    }

    class AppItem(val info: ApplicationInfo, val label: String, val version: String, val apkSize: Long) {
        var checked = false
        val pkg: String get() = info.packageName
        val isSystem: Boolean get() = info.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val active: Boolean get() = info.flags and ApplicationInfo.FLAG_STOPPED == 0
    }

    private lateinit var mode: String
    private var all: List<AppItem> = emptyList()
    private val icons = HashMap<String, Drawable>()
    private lateinit var adapter: RowAdapter<AppItem>
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var systemBox: CheckBox

    private val uninstallQueue = ArrayDeque<String>()
    private val uninstallLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { uninstallNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_APPS

        val root = vbox(8)
        search = EditText(this).apply {
            hint = "Search apps"
            isSingleLine = true
            doAfterTextChanged { filter() }
        }
        systemBox = CheckBox(this).apply {
            text = "Show system apps"
            setOnCheckedChangeListener { _, _ -> filter() }
        }
        status = text("Loading…", 13f)

        val actions = if (mode == MODE_PROCESS) row(
            sbtn("Kill selected") { kill(selected()) },
            sbtn("Kill all") { kill(adapter.items) },
            sbtn("Select all") { toggleAll() }
        ) else row(
            sbtn("Uninstall") { uninstall(selected()) },
            sbtn("Backup APK") { backup(selected()) },
            sbtn("Select all") { toggleAll() }
        )

        adapter = RowAdapter<AppItem>(
            emptyList(),
            ::bindRow,
            { item ->
                item.checked = !item.checked
                adapter.update(adapter.items)
            },
            ::showMenu
        )
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@AppManagerActivity)
            adapter = this@AppManagerActivity.adapter
        }

        root.addView(search)
        root.addView(systemBox)
        root.addView(status)
        root.addView(actions)
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen(if (mode == MODE_PROCESS) "Process Manager" else "App Manager", root, scroll = false)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        thread {
            val pm = packageManager
            val items = pm.getInstalledApplications(0)
                .filter { it.packageName != packageName }
                .map {
                    val ver = try {
                        pm.getPackageInfo(it.packageName, 0).versionName ?: ""
                    } catch (e: Exception) {
                        ""
                    }
                    AppItem(it, it.loadLabel(pm).toString(), ver, File(it.sourceDir).length())
                }
                .sortedBy { it.label.lowercase() }
            runOnUiThread {
                all = items
                filter()
            }
        }
    }

    private fun filter() {
        val q = search.text.toString().trim().lowercase()
        val list = all.filter {
            (systemBox.isChecked || !it.isSystem) &&
                (mode != MODE_PROCESS || it.active) &&
                (q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q))
        }
        adapter.update(list)
        val r = SysInfo.ram(this)
        status.text = "${list.size} apps  •  RAM free ${size(r.avail)} of ${size(r.total)}"
    }

    private fun selected() = adapter.items.filter { it.checked }

    private fun toggleAll() {
        val target = adapter.items.any { !it.checked }
        adapter.items.forEach { it.checked = target }
        adapter.update(adapter.items)
    }

    private fun bindRow(row: Row, item: AppItem) {
        row.icon.setImageDrawable(icons.getOrPut(item.pkg) { item.info.loadIcon(packageManager) })
        row.title.text = item.label
        row.sub.text = if (mode == MODE_PROCESS) "Active in background • ${item.pkg}"
        else "v${item.version} • ${size(item.apkSize)} • ${item.pkg}"
        row.check.visibility = View.VISIBLE
        row.check.isChecked = item.checked
        row.check.setOnCheckedChangeListener { _, c -> item.checked = c }
    }

    private fun showMenu(item: AppItem) {
        val opts = arrayOf(
            "Open app",
            "App info (force stop / clear cache)",
            "Kill background process",
            "Backup APK",
            "Uninstall"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(item.label)
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> {
                        val launch = packageManager.getLaunchIntentForPackage(item.pkg)
                        if (launch != null) startActivity(launch) else toast("This app has no launcher screen")
                    }
                    1 -> Perms.openAppInfo(this, item.pkg)
                    2 -> kill(listOf(item))
                    3 -> backup(listOf(item))
                    4 -> uninstall(listOf(item))
                }
            }
            .show()
    }

    private fun kill(list: List<AppItem>) {
        if (list.isEmpty()) {
            toast("Select apps first")
            return
        }
        val am = getSystemService(ActivityManager::class.java)
        thread {
            val before = SysInfo.ram(this).avail
            list.forEach { runCatching { am.killBackgroundProcesses(it.pkg) } }
            Thread.sleep(700)
            val freed = (SysInfo.ram(this).avail - before).coerceAtLeast(0)
            runOnUiThread {
                toast("Killed ${list.size} apps • freed ${size(freed)}")
                filter()
            }
        }
    }

    private fun uninstall(list: List<AppItem>) {
        if (list.isEmpty()) {
            toast("Select apps first")
            return
        }
        uninstallQueue.clear()
        uninstallQueue.addAll(list.map { it.pkg })
        uninstallNext()
    }

    private fun uninstallNext() {
        val pkg = uninstallQueue.removeFirstOrNull() ?: return
        uninstallLauncher.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    private fun backup(list: List<AppItem>) {
        if (list.isEmpty()) {
            toast("Select apps first")
            return
        }
        if (!ensureAllFiles()) return
        status.text = "Backing up ${list.size} apps…"
        thread {
            var ok = 0
            list.forEach { item ->
                runCatching { Backup.backup(item.info, item.label, item.version) }.onSuccess { ok++ }
            }
            runOnUiThread {
                toast("$ok APK(s) saved to ${Backup.dir.path}")
                filter()
            }
        }
    }
}
