package com.faria2177.sysmate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import java.io.File
import kotlin.concurrent.thread

class CleanerActivity : BaseActivity() {

    private class Category(val name: String) {
        val files = mutableListOf<File>()
        var checked = true
        var box: CheckBox? = null
        fun bytes(): Long = files.sumOf { if (it.isFile) it.length() else 0L }
    }

    private val temp = Category("Temporary files (.tmp, .temp)")
    private val logs = Category("Log files (.log)")
    private val thumbs = Category("Thumbnail cache (.thumbnails)")
    private val emptyFiles = Category("Empty files")
    private val emptyDirs = Category("Empty folders")
    private val apks = Category("APK files in Download")
    private val ownCache = Category("SysMate cache")
    private val cats = listOf(temp, logs, thumbs, emptyFiles, emptyDirs, apks, ownCache)

    private lateinit var status: TextView
    private lateinit var catBox: LinearLayout
    private lateinit var scanBtn: MaterialButton
    private lateinit var cleanBtn: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox()
        status = text("Tap Scan to find junk files.")
        scanBtn = btn("Scan") { scan() }
        cleanBtn = btn("Clean selected") { clean() }.apply { isEnabled = false }
        catBox = vbox(0)
        cats.forEach { c ->
            val cb = CheckBox(this).apply {
                text = c.name
                isChecked = true
                setOnCheckedChangeListener { _, v -> c.checked = v }
            }
            c.box = cb
            catBox.addView(cb)
        }
        root.addView(card(text("Junk cleaner", 18f, true), status, catBox, row(scanBtn, cleanBtn)))

        root.addView(card(
            text("More", 18f, true),
            text(
                "Since Android 6, apps can't clear other apps' cache directly. " +
                    "Use the system storage screen, or App Manager → long-press an app → App info.",
                13f
            ),
            btn("Clear clipboard") { clearClipboard() },
            btn("Free up space (system)") {
                tryStart(Intent(StorageManager.ACTION_MANAGE_STORAGE))
            },
            btn("Storage settings") {
                tryStart(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            }
        ))
        setScreen("System Cleaner", root)
    }

    private fun scan() {
        if (!ensureAllFiles()) return
        scanBtn.isEnabled = false
        cleanBtn.isEnabled = false
        status.text = "Scanning…"
        cats.forEach { it.files.clear() }
        thread {
            val roots = listOfNotNull(Environment.getExternalStorageDirectory(), SysInfo.sdCardRoot(this))
            roots.forEach { root ->
                root.walkTopDown()
                    .onEnter { !(it.name == "Android" && it.parentFile == root) }
                    .forEach { f -> classify(f, root) }
            }
            listOfNotNull(cacheDir, externalCacheDir).forEach { dir ->
                dir.walkTopDown().filter { it.isFile }.forEach { ownCache.files.add(it) }
            }
            runOnUiThread {
                updateLabels()
                val total = cats.sumOf { it.bytes() }
                val count = cats.sumOf { it.files.size }
                status.text = "Found $count items • ${size(total)}"
                scanBtn.isEnabled = true
                cleanBtn.isEnabled = true
            }
        }
    }

    private fun classify(f: File, root: File) {
        if (f.isDirectory) {
            if (f != root && f.list()?.isEmpty() == true) emptyDirs.files.add(f)
            return
        }
        val ext = f.extension.lowercase()
        val cat = when {
            f.path.contains("/.thumbnails/") -> thumbs
            ext == "tmp" || ext == "temp" -> temp
            ext == "log" -> logs
            f.length() == 0L -> emptyFiles
            ext == "apk" && f.parentFile?.name.equals("Download", ignoreCase = true) -> apks
            else -> null
        }
        cat?.files?.add(f)
    }

    private fun updateLabels() {
        cats.forEach { c -> c.box?.text = "${c.name}\n${c.files.size} items • ${size(c.bytes())}" }
    }

    private fun clean() {
        val chosen = cats.filter { it.checked && it.files.isNotEmpty() }
        if (chosen.isEmpty()) {
            toast("Nothing to clean")
            return
        }
        cleanBtn.isEnabled = false
        status.text = "Cleaning…"
        thread {
            var freed = 0L
            var n = 0
            chosen.forEach { c ->
                val list = if (c === emptyDirs) c.files.sortedByDescending { it.path.length } else c.files
                list.forEach { f ->
                    val len = if (f.isFile) f.length() else 0L
                    val ok = if (f.isDirectory) f.list()?.isEmpty() == true && f.delete() else f.delete()
                    if (ok) {
                        freed += len
                        n++
                    }
                }
                c.files.clear()
            }
            runOnUiThread {
                updateLabels()
                status.text = "Cleaned $n items • freed ${size(freed)}"
            }
        }
    }

    private fun clearClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
        else cm.setPrimaryClip(ClipData.newPlainText("", ""))
        toast("Clipboard cleared")
    }
}
