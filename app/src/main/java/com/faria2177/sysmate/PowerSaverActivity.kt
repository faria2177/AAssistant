package com.faria2177.sysmate

import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.widget.SeekBar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

class PowerSaverActivity : BaseActivity() {

    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun sysInt(key: String, def: Int) = Settings.System.getInt(contentResolver, key, def)

    private fun putSys(key: String, v: Int): Boolean {
        if (!Settings.System.canWrite(this)) {
            Perms.requestWriteSettings(this)
            return false
        }
        return try {
            Settings.System.putInt(contentResolver, key, v)
        } catch (e: Exception) {
            toast("Not allowed on this device")
            false
        }
    }

    private fun switch(label: String, on: Boolean, onChange: (Boolean) -> Unit) =
        MaterialSwitch(this).apply {
            text = label
            isChecked = on
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }

    private fun onOff(b: Boolean) = if (b) "ON" else "OFF"

    private fun fmtTimeout(ms: Int) = if (ms < 60_000) "${ms / 1000} sec" else "${ms / 60_000} min"

    private fun build() {
        val root = vbox()

        if (!Settings.System.canWrite(this)) {
            root.addView(card(
                text("Allow \"Modify system settings\" so SysMate can change brightness, timeout, rotation and haptics.", 14f),
                btn("Grant permission") { Perms.requestWriteSettings(this) }
            ))
        }

        root.addView(card(
            text("Saving profile", 18f, true),
            text("Lowers brightness, 30 s timeout, turns off auto-rotate, haptics and auto-sync. Your current values are saved so you can restore them.", 13f),
            row(btn("Turn on saver") { applySaver() }, btn("Restore") { restore() })
        ))

        // Screen
        val auto = sysInt(Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val autoSwitch = switch("Auto brightness", auto) {
            putSys(
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (it) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
        }
        val brightLabel = text("Brightness")
        val bright = SeekBar(this).apply {
            max = 255
            progress = sysInt(Settings.System.SCREEN_BRIGHTNESS, 128)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    if (autoSwitch.isChecked) autoSwitch.isChecked = false
                    putSys(Settings.System.SCREEN_BRIGHTNESS, p.coerceAtLeast(1))
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        val timeouts = listOf(15_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000)
        val cur = sysInt(Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        val timeoutBtn = btn("Screen timeout: ${fmtTimeout(cur)}") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Screen timeout")
                .setSingleChoiceItems(timeouts.map { fmtTimeout(it) }.toTypedArray(), timeouts.indexOf(cur)) { d, i ->
                    if (putSys(Settings.System.SCREEN_OFF_TIMEOUT, timeouts[i])) build()
                    d.dismiss()
                }
                .show()
        }
        root.addView(card(text("Screen", 18f, true), autoSwitch, brightLabel, bright, timeoutBtn))

        // System toggles
        root.addView(card(
            text("System", 18f, true),
            switch("Auto-rotate", sysInt(Settings.System.ACCELEROMETER_ROTATION, 0) == 1) {
                putSys(Settings.System.ACCELEROMETER_ROTATION, if (it) 1 else 0)
            },
            switch("Touch vibration (haptics)", sysInt(Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1) {
                putSys(Settings.System.HAPTIC_FEEDBACK_ENABLED, if (it) 1 else 0)
            },
            switch("Auto-sync accounts", ContentResolver.getMasterSyncAutomatically()) {
                ContentResolver.setMasterSyncAutomatically(it)
            }
        ))

        // Connections
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val wifiOn = wifi?.isWifiEnabled == true
        val btOn = runCatching {
            getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        }.getOrDefault(false)
        val lm = getSystemService(LocationManager::class.java)
        val gpsOn = if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
        else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)

        root.addView(card(
            text("Connections", 18f, true),
            text("Android 10+ only lets apps open these panels, not switch them directly.", 12f),
            btn("Wi-Fi: ${onOff(wifiOn)}") {
                if (Build.VERSION.SDK_INT >= 29) {
                    tryStart(Intent(Settings.Panel.ACTION_WIFI))
                } else {
                    wifi?.isWifiEnabled = !wifiOn
                    build()
                }
            },
            btn("Bluetooth: ${onOff(btOn)}") { tryStart(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            btn("Location / GPS: ${onOff(gpsOn)}") { tryStart(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            btn("Mobile data / Internet") {
                if (Build.VERSION.SDK_INT >= 29) tryStart(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                else tryStart(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            },
            btn("System battery saver") { tryStart(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
        ))

        setScreen("Power Saver", root)
    }

    private fun applySaver() {
        if (!Settings.System.canWrite(this)) {
            Perms.requestWriteSettings(this)
            return
        }
        prefs.edit()
            .putInt("p_mode", sysInt(Settings.System.SCREEN_BRIGHTNESS_MODE, 0))
            .putInt("p_bright", sysInt(Settings.System.SCREEN_BRIGHTNESS, 128))
            .putInt("p_timeout", sysInt(Settings.System.SCREEN_OFF_TIMEOUT, 30_000))
            .putInt("p_rotate", sysInt(Settings.System.ACCELEROMETER_ROTATION, 0))
            .putInt("p_haptic", sysInt(Settings.System.HAPTIC_FEEDBACK_ENABLED, 1))
            .putBoolean("p_sync", ContentResolver.getMasterSyncAutomatically())
            .putBoolean("p_saved", true)
            .apply()
        putSys(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        putSys(Settings.System.SCREEN_BRIGHTNESS, 50)
        putSys(Settings.System.SCREEN_OFF_TIMEOUT, 30_000)
        putSys(Settings.System.ACCELEROMETER_ROTATION, 0)
        putSys(Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        ContentResolver.setMasterSyncAutomatically(false)
        toast("Power saving profile on")
        build()
    }

    private fun restore() {
        if (!prefs.getBoolean("p_saved", false)) {
            toast("Nothing saved yet")
            return
        }
        putSys(Settings.System.SCREEN_BRIGHTNESS, prefs.getInt("p_bright", 128))
        putSys(Settings.System.SCREEN_BRIGHTNESS_MODE, prefs.getInt("p_mode", 0))
        putSys(Settings.System.SCREEN_OFF_TIMEOUT, prefs.getInt("p_timeout", 30_000))
        putSys(Settings.System.ACCELEROMETER_ROTATION, prefs.getInt("p_rotate", 0))
        putSys(Settings.System.HAPTIC_FEEDBACK_ENABLED, prefs.getInt("p_haptic", 1))
        ContentResolver.setMasterSyncAutomatically(prefs.getBoolean("p_sync", true))
        toast("Previous settings restored")
        build()
    }
}
