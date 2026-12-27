package app.lawnchair.gestures.handlers

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import androidx.core.content.getSystemService
import app.lawnchair.LawnchairLauncher
import app.lawnchair.animateToAllApps
import app.lawnchair.features.ContextualProfiles
import app.lawnchair.features.FocusModeManager
import app.lawnchair.features.OneHandedManager

/** Gesture Lab handlers (#9): torch toggle, profile cycling and feature toggles. */
class ToggleTorchGestureHandler(context: Context) : GestureHandler(context) {

    companion object {
        @Volatile
        private var torchOn = false
    }

    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        val cameraManager = context.getSystemService<CameraManager>() ?: return
        try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            // CameraManager.getTorchMode() is hidden API, so track the state
            // ourselves (starting from off).
            val nextOn = !torchOn
            cameraManager.setTorchMode(cameraId, nextOn)
            torchOn = nextOn
        } catch (e: Exception) {
            Log.w("ToggleTorch", "Failed to toggle torch", e)
        }
    }
}

class CycleProfileGestureHandler(context: Context) : GestureHandler(context) {
    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        ContextualProfiles.cycle(context, launcher)
    }
}

class ToggleOneHandedGestureHandler(context: Context) : GestureHandler(context) {
    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        OneHandedManager.toggle(context)
        OneHandedManager.apply(launcher)
    }
}

class ToggleFocusGestureHandler(context: Context) : GestureHandler(context) {
    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        FocusModeManager.toggle(context)
        launcher.recreate()
    }
}

class OpenClipboardSearchHandler(context: Context) : GestureHandler(context) {
    override suspend fun onTrigger(launcher: LawnchairLauncher) {
        val searchUiManager = launcher.appsView.searchUiManager
        searchUiManager.setDirectFocus(true)
        searchUiManager.editText?.showKeyboard()
        launcher.animateToAllApps()
    }
}
