package com.faria2177.sysmate

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BatchInstallActivity : BaseActivity() {

    private class Entry(val src: Installer.Source, val name: String, val bytes: Long, val path: String?) {
        var checked = true
    }

    private val entries = mutableListOf<Entry>()
    private lateinit var adapter: RowAdapter<Entry>
    private lateinit var status: TextView

    private val picker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            uris.forEach { u ->
                val (name, bytes) = meta(u)
                if (isPackage(name)) entries.add(Entry(Installer.Source.UriSrc(u, name), name, bytes, null))
            }
            refreshList()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox(8)
        status = text("Pick .apk / .apks files, or load the APKs you backed up.", 13f)
        root.addView(status)
        root.addView(row(
            sbtn("Pick files") { picker.launch(arrayOf("*/*")) },
            sbtn("Load backups") { loadBackups() }
        ))
        root.addView(row(
            sbtn("Install selected") { install() },
            sbtn("Clear list") {
                entries.clear()
                Installer.cancelAll()
                refreshList()
            }
        ))
        adapter = RowAdapter<Entry>(emptyList(), ::bindRow, { e ->
            e.checked = !e.checked
            refreshList()
        })
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@BatchInstallActivity)
            adapter = this@BatchInstallActivity.adapter
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen("Batch Install / Restore", root, scroll = false)
    }

    override fun onResume() {
        super.onResume()
        Installer.onProgress = { status.text = it }
    }

    override fun onPause() {
        super.onPause()
        Installer.onProgress = null
    }

    private fun refreshList() = adapter.update(entries.toList())

    private fun bindRow(row: Row, e: Entry) {
        val icon = e.path?.takeIf { it.endsWith(".apk", true) }?.let { path ->
            runCatching {
                packageManager.getPackageArchiveInfo(path, 0)?.applicationInfo?.let { ai ->
                    ai.sourceDir = path
                    ai.publicSourceDir = path
                    ai.loadIcon(packageManager)
                }
            }.getOrNull()
        } ?: ContextCompat.getDrawable(this, R.drawable.ic_file)
        row.icon.setImageDrawable(icon)
        row.title.text = e.name
        row.sub.text = size(e.bytes)
        row.check.visibility = View.VISIBLE
        row.check.isChecked = e.checked
        row.check.setOnCheckedChangeListener { _, c -> e.checked = c }
    }

    private fun loadBackups() {
        if (!ensureAllFiles()) return
        val files = Backup.dir.listFiles()?.filter { isPackage(it.name) }?.sortedBy { it.name.lowercase() }
        if (files.isNullOrEmpty()) {
            toast("No backups in ${Backup.dir.path}")
            return
        }
        files.forEach { f ->
            if (entries.none { it.path == f.path }) {
                entries.add(Entry(Installer.Source.FileSrc(f), f.name, f.length(), f.path))
            }
        }
        refreshList()
    }

    private fun install() {
        val sel = entries.filter { it.checked }
        if (sel.isEmpty()) {
            toast("Nothing selected")
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            confirm("Permission needed", "Allow SysMate to install unknown apps, then tap Install again.") {
                tryStart(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
            return
        }
        status.text = "Installing ${sel.size} package(s)…"
        Installer.enqueue(this, sel.map { it.src })
    }

    private fun meta(uri: Uri): Pair<String, Long> {
        contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                val name = c.getString(0) ?: "file"
                val bytes = if (c.isNull(1)) 0L else c.getLong(1)
                return name to bytes
            }
        }
        return (uri.lastPathSegment ?: "file") to 0L
    }

    private fun isPackage(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".apk") || n.endsWith(".apks")
    }
}
