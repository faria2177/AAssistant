package com.faria2177.sysmate

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object Perms {
    fun hasAllFiles(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED

    fun requestAllFiles(act: Activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                act.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${act.packageName}")
                    )
                )
            } catch (e: Exception) {
                act.tryStart(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                act,
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                1
            )
        }
    }

    fun requestWriteSettings(ctx: Context) = ctx.tryStart(
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    )

    fun hasDnd(ctx: Context): Boolean =
        ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun requestDnd(ctx: Context) =
        ctx.tryStart(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    fun openAppInfo(ctx: Context, pkg: String) = ctx.tryStart(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
    )
}

open class BaseActivity : AppCompatActivity() {

    fun setScreen(title: String, content: View, scroll: Boolean = true) {
        this.title = title
        supportActionBar?.setDisplayHomeAsUpEnabled(this !is MainActivity)
        setContentView(if (scroll) ScrollView(this).apply { addView(content) } else content)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /** Returns true if "All files access" is granted, otherwise asks for it. */
    fun ensureAllFiles(): Boolean {
        if (Perms.hasAllFiles(this)) return true
        MaterialAlertDialogBuilder(this)
            .setTitle("Storage permission needed")
            .setMessage("To browse, clean and back up files, allow \"All files access\" for SysMate.")
            .setPositiveButton("Allow") { _, _ -> Perms.requestAllFiles(this) }
            .setNegativeButton("Cancel", null)
            .show()
        return false
    }

    fun askText(title: String, initial: String, onOk: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial)
            setSingleLine()
        }
        val box = vbox(20).apply { addView(input) }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val v = input.text.toString().trim()
                if (v.isNotEmpty()) onOk(v)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun confirm(title: String, message: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Yes") { _, _ -> onYes() }
            .setNegativeButton("No", null)
            .show()
    }
}
