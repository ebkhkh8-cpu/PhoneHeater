package com.example.heater

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Flashlight controller. No permission needed for the torch itself. */
class Torch(context: Context) {
    private val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private val id: String? = runCatching {
        cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    val available: Boolean = id != null

    /** Brightness levels supported (Android 13+). 1 means on/off only. */
    val maxLevel: Int = runCatching {
        if (Build.VERSION.SDK_INT >= 33 && id != null)
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        else 1
    }.getOrDefault(1)

    var on by mutableStateOf(false)
        private set

    var level by mutableIntStateOf(maxLevel)

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == id) on = enabled
        }
    }

    init {
        runCatching { cm.registerTorchCallback(callback, null) }
    }

    fun set(enabled: Boolean) {
        val cid = id ?: return
        try {
            if (enabled && Build.VERSION.SDK_INT >= 33 && maxLevel > 1) {
                cm.turnOnTorchWithStrengthLevel(cid, level.coerceIn(1, maxLevel))
            } else {
                cm.setTorchMode(cid, enabled)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        runCatching { cm.unregisterTorchCallback(callback) }
    }
}
