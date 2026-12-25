package com.example.sidevolume

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

/**
 * Intercepta las teclas de volumen (consumiéndolas, así el sistema no muestra su panel)
 * y delega en [VolumePanelController].
 */
class VolumeAccessibilityService : AccessibilityService() {

    companion object {
        /** Instancia activa (la usan los ajustes para la vista previa en vivo). */
        @Volatile
        var instance: VolumeAccessibilityService? = null
    }

    private var controller: VolumePanelController? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            controller?.onSystemVolumeChanged()
        }
    }
    private var receiverRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        if (controller == null) controller = VolumePanelController(this)
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                volumeReceiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    fun preview(expanded: Boolean) {
        controller?.showPreview(expanded)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            else -> return super.onKeyEvent(event)
        }
        // Si el usuario desactiva el panel personalizado, se deja el del sistema.
        if (!PanelConfig.isEnabled(this)) return super.onKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            controller?.onVolumeKey(direction)
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        if (receiverRegistered) {
            unregisterReceiver(volumeReceiver)
            receiverRegistered = false
        }
        controller?.destroy()
        controller = null
        super.onDestroy()
    }
}
