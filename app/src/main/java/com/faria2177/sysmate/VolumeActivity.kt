package com.faria2177.sysmate

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts

class VolumeActivity : BaseActivity() {

    private val am by lazy { getSystemService(AudioManager::class.java) }
    private var pickType = RingtoneManager.TYPE_RINGTONE

    private val picker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (!Settings.System.canWrite(this)) {
                toast("Allow \"Modify system settings\", then pick again")
                Perms.requestWriteSettings(this)
                return@registerForActivityResult
            }
            try {
                RingtoneManager.setActualDefaultRingtoneUri(this, pickType, uri)
                toast("Saved")
            } catch (e: Exception) {
                toast("Could not set: ${e.message}")
            }
            build()
        }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        val root = vbox()

        val streams = listOf(
            "Ringtone" to AudioManager.STREAM_RING,
            "Media" to AudioManager.STREAM_MUSIC,
            "Alarm" to AudioManager.STREAM_ALARM,
            "Notification" to AudioManager.STREAM_NOTIFICATION,
            "System" to AudioManager.STREAM_SYSTEM,
            "Call" to AudioManager.STREAM_VOICE_CALL
        )
        val views = mutableListOf<View>(text("Volume", 18f, true))
        streams.forEach { (name, stream) ->
            val max = am.getStreamMaxVolume(stream)
            val label = text("$name: ${am.getStreamVolume(stream)}/$max")
            val bar = SeekBar(this).apply {
                this.max = max
                progress = am.getStreamVolume(stream)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        try {
                            am.setStreamVolume(stream, p, 0)
                            label.text = "$name: $p/$max"
                        } catch (e: SecurityException) {
                            askDnd()
                        }
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }
            views.add(label)
            views.add(bar)
        }
        root.addView(card(*views.toTypedArray()))

        val mode = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal"
        }
        root.addView(card(
            text("Ringer mode: $mode", 18f, true),
            row(
                sbtn("Normal") { setRinger(AudioManager.RINGER_MODE_NORMAL) },
                sbtn("Vibrate") { setRinger(AudioManager.RINGER_MODE_VIBRATE) },
                sbtn("Silent") { setRinger(AudioManager.RINGER_MODE_SILENT) }
            )
        ))

        root.addView(card(
            text("Ringtones", 18f, true),
            btn("Phone ringtone: ${title(RingtoneManager.TYPE_RINGTONE)}") { pick(RingtoneManager.TYPE_RINGTONE) },
            btn("Notification: ${title(RingtoneManager.TYPE_NOTIFICATION)}") { pick(RingtoneManager.TYPE_NOTIFICATION) },
            btn("Alarm: ${title(RingtoneManager.TYPE_ALARM)}") { pick(RingtoneManager.TYPE_ALARM) }
        ))

        setScreen("Volume & Ringtone", root)
    }

    private fun setRinger(m: Int) {
        try {
            am.ringerMode = m
            build()
        } catch (e: SecurityException) {
            askDnd()
        }
    }

    private fun askDnd() {
        confirm("Permission needed", "Allow Do Not Disturb access for SysMate to change silent mode.") {
            Perms.requestDnd(this)
        }
    }

    private fun title(type: Int): String = runCatching {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, type)
        if (uri == null) "None" else RingtoneManager.getRingtone(this, uri)?.getTitle(this)
    }.getOrNull() ?: "Default"

    private fun pick(type: Int) {
        pickType = type
        picker.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
                .putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    RingtoneManager.getActualDefaultRingtoneUri(this, type)
                )
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
        )
    }
}
