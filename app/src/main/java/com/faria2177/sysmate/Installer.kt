package com.faria2177.sysmate

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/** APK backup: single APK → .apk, split APKs → .apks (zip of all parts). */
object Backup {
    val dir: File get() = File(Environment.getExternalStorageDirectory(), "SysMate/Backup")

    fun backup(info: ApplicationInfo, label: String, version: String): File {
        dir.mkdirs()
        val safe = label.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifEmpty { info.packageName }
        val splits = info.splitSourceDirs
        return if (splits.isNullOrEmpty()) {
            val out = File(dir, "${safe}_$version.apk")
            File(info.sourceDir).copyTo(out, overwrite = true)
            out
        } else {
            val out = File(dir, "${safe}_$version.apks")
            ZipOutputStream(out.outputStream().buffered()).use { zip ->
                (listOf(info.sourceDir) + splits.toList()).forEach { path ->
                    val f = File(path)
                    zip.putNextEntry(ZipEntry(if (path == info.sourceDir) "base.apk" else f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            out
        }
    }
}

/** Installs .apk / .apks one after another through PackageInstaller sessions. */
object Installer {

    sealed class Source {
        data class FileSrc(val file: File) : Source()
        data class UriSrc(val uri: Uri, val name: String) : Source()
    }

    private val queue = ArrayDeque<Source>()
    private val main = Handler(Looper.getMainLooper())
    var onProgress: ((String) -> Unit)? = null

    @Volatile
    private var busy = false

    fun report(msg: String) {
        main.post { onProgress?.invoke(msg) }
    }

    @Synchronized
    fun enqueue(ctx: Context, items: List<Source>) {
        queue.addAll(items)
        if (!busy) next(ctx.applicationContext)
    }

    @Synchronized
    fun cancelAll() {
        queue.clear()
        busy = false
    }

    @Synchronized
    fun next(ctx: Context) {
        val src = queue.removeFirstOrNull()
        if (src == null) {
            if (busy) report("All done ✔")
            busy = false
            return
        }
        busy = true
        thread {
            try {
                install(ctx, src)
            } catch (e: Exception) {
                report("Failed ${nameOf(src)}: ${e.message}")
                next(ctx)
            }
        }
    }

    private fun nameOf(src: Source): String = when (src) {
        is Source.FileSrc -> src.file.name
        is Source.UriSrc -> src.name
    }

    private fun open(ctx: Context, src: Source): InputStream = when (src) {
        is Source.FileSrc -> src.file.inputStream()
        is Source.UriSrc -> ctx.contentResolver.openInputStream(src.uri)
            ?: throw IOException("Can't read file")
    }

    private fun install(ctx: Context, src: Source) {
        val name = nameOf(src)
        report("Preparing $name…")
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                if (name.lowercase().endsWith(".apk")) {
                    open(ctx, src).use { input ->
                        session.openWrite("base.apk", 0, -1).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                } else {
                    var n = 0
                    ZipInputStream(open(ctx, src).buffered()).use { zip ->
                        var e = zip.nextEntry
                        while (e != null) {
                            if (!e.isDirectory && e.name.lowercase().endsWith(".apk")) {
                                session.openWrite("part_${n++}.apk", 0, -1).use { out ->
                                    zip.copyTo(out)
                                    session.fsync(out)
                                }
                            }
                            e = zip.nextEntry
                        }
                    }
                    if (n == 0) throw IOException("No APK inside")
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(
                    ctx, id,
                    Intent(ctx, InstallReceiver::class.java).putExtra("name", name),
                    flags
                )
                session.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
        report("Waiting for confirmation: $name")
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val name = intent.getStringExtra("name") ?: "package"
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                try {
                    confirm!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(confirm)
                } catch (e: Exception) {
                    Installer.report("Can't show installer for $name")
                    Installer.next(ctx.applicationContext)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Installer.report("Installed $name ✔")
                Installer.next(ctx.applicationContext)
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "failed / cancelled"
                Installer.report("$name: $msg")
                Installer.next(ctx.applicationContext)
            }
        }
    }
}
