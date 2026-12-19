package com.nothingmaps.feature.auto.mirror

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle

/**
 * Pantalla transparente del móvil que pide «Compartir pantalla» (MediaProjection) para el espejo del coche (T8.11).
 * Con el sí, arranca [MirrorService] (servicio en primer plano de tipo `mediaProjection`, obligatorio antes de
 * capturar); con el no, [MirrorSession.onDenied]. Siempre la pantalla completa, nunca una sola app.
 */
class MirrorConsentActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // ya se pidió; el resultado llega a onActivityResult
        val manager = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST)
    }

    @Deprecated("Activity sin AndroidX: la API clásica basta para un único resultado")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST) {
            if (resultCode == RESULT_OK && data != null) {
                MirrorSession.cancelConsentNotification(this)
                startForegroundService(MirrorService.intent(this, resultCode, data))
            } else {
                MirrorSession.onDenied(this)
            }
        }
        finish()
    }

    private companion object {
        const val REQUEST = 1
    }
}
