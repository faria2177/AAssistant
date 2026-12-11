package com.faria2177.sysmate

import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlin.concurrent.thread

class FileManagerActivity : BaseActivity() {

    private var rootDir: File = Environment.getExternalStorageDirectory()
    private var current: File = rootDir
    private var clip: File? = null
    private var cut = false
    private lateinit var adapter: RowAdapter<File>
    private lateinit var pathText: TextView
    private val folderIcon by lazy { ContextCompat.getDrawable(this, R.drawable.ic_folder) }
    private val fileIcon by lazy { ContextCompat.getDrawable(this, R.drawable.ic_file) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox(8)
        pathText = text("", 13f)
        root.addView(pathText)
        root.addView(row(
            sbtn("Up") { goUp() },
            sbtn("New folder") { newFolder() },
            sbtn("Paste") { paste() },
            sbtn("Storage") { pickRoot() }
        ))
        adapter = RowAdapter<File>(emptyList(), ::bindRow, ::onClick, ::onLong)
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@FileManagerActivity)
            adapter = this@FileManagerActivity.adapter
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setScreen("File Manager", root, scroll = false)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (current != rootDir && current.parentFile != null) goUp() else finish()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (ensureAllFiles()) load()
    }

    private fun load() {
        val files = current.listFiles()
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            ?: emptyList()
        adapter.update(files)
        var p = current.path
        clip?.let { p += "\nClipboard: ${it.name} (${if (cut) "move" else "copy"})" }
        pathText.text = p
    }

    private fun bindRow(row: Row, f: File) {
        row.icon.setImageDrawable(if (f.isDirectory) folderIcon else fileIcon)
        row.title.text = f.name
        row.sub.text = if (f.isDirectory) "${f.list()?.size ?: 0} items"
        else "${size(f.length())} • ${DateFormat.format("dd MMM yyyy HH:mm", f.lastModified())}"
        row.check.visibility = View.GONE
    }

    private fun onClick(f: File) {
        if (f.isDirectory) {
            current = f
            load()
        } else {
            openFile(f)
        }
    }

    private fun openFile(f: File) {
        val ext = f.extension.lowercase()
        if (ext == "apks") {
            confirm("Install", "Install ${f.name}?") {
                Installer.enqueue(this, listOf(Installer.Source.FileSrc(f)))
            }
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(view, "Open with"))
        } catch (e: Exception) {
            toast("Can't open: ${e.message}")
        }
    }

    private fun onLong(f: File) {
        val opts = arrayOf("Rename", "Copy", "Cut", "Delete", "Share", "Details")
        MaterialAlertDialogBuilder(this)
            .setTitle(f.name)
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> askText("Rename", f.name) { n ->
                        if (f.renameTo(File(f.parentFile, n))) load() else toast("Rename failed")
                    }
                    1 -> { clip = f; cut = false; load() }
                    2 -> { clip = f; cut = true; load() }
                    3 -> confirm("Delete", "Delete ${f.name} permanently?") {
                        thread {
                            val ok = f.deleteRecursively()
                            runOnUiThread { toast(if (ok) "Deleted" else "Delete failed"); load() }
                        }
                    }
                    4 -> share(f)
                    5 -> details(f)
                }
            }
            .show()
    }

    private fun share(f: File) {
        if (f.isDirectory) {
            toast("Folders can't be shared")
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            val send = Intent(Intent.ACTION_SEND)
                .setType(MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, "Share"))
        } catch (e: Exception) {
            toast("Can't share: ${e.message}")
        }
    }

    private fun details(f: File) {
        thread {
            val bytes = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
            val msg = "Path: ${f.path}\nSize: ${size(bytes)}\n" +
                "Modified: ${DateFormat.format("dd MMM yyyy HH:mm", f.lastModified())}\n" +
                "Readable: ${f.canRead()}  Writable: ${f.canWrite()}"
            runOnUiThread {
                MaterialAlertDialogBuilder(this).setTitle(f.name).setMessage(msg)
                    .setPositiveButton("OK", null).show()
            }
        }
    }

    private fun newFolder() {
        askText("New folder", "") { n ->
            if (File(current, n).mkdir()) load() else toast("Could not create folder")
        }
    }

    private fun paste() {
        val src = clip ?: run { toast("Copy or cut something first"); return }
        var dest = File(current, src.name)
        var i = 1
        while (dest.exists()) dest = File(current, "${src.nameWithoutExtension} (${i++})" +
            if (src.extension.isNotEmpty() && src.isFile) ".${src.extension}" else "")
        val moving = cut
        toast("Working…")
        thread {
            val ok = runCatching {
                if (moving) src.renameTo(dest) || (src.copyRecursively(dest) && src.deleteRecursively())
                else src.copyRecursively(dest)
            }.getOrDefault(false)
            runOnUiThread {
                if (moving && ok) clip = null
                toast(if (ok) "Done" else "Failed")
                load()
            }
        }
    }

    private fun pickRoot() {
        val roots = listOfNotNull(Environment.getExternalStorageDirectory(), SysInfo.sdCardRoot(this))
        val names = roots.mapIndexed { i, f -> if (i == 0) "Internal storage" else "SD card (${f.name})" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Storage")
            .setItems(names.toTypedArray()) { _, i ->
                rootDir = roots[i]
                current = rootDir
                load()
            }
            .show()
    }

    private fun goUp() {
        if (current == rootDir) return
        current.parentFile?.let {
            current = it
            load()
        }
    }
}
