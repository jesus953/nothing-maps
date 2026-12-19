package com.nothingmaps.feature.auto.mirror

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.auto.R

/**
 * Servicio en primer plano del espejo (T8.11): Android exige uno de tipo `mediaProjection` antes de capturar. Obtiene
 * la `MediaProjection` con el permiso de [MirrorConsentActivity], la pasa a [MirrorSession] (el coche la pinta) y
 * mantiene la pantalla del móvil encendida mientras dura (con la pantalla apagada, la captura sale en negro).
 * La notificación lleva «Parar».
 */
class MirrorService : Service() {

    private var projection: MediaProjection? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MirrorSession.stop(this)
            return START_NOT_STICKY
        }
        startInForeground()
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (data == null || projection != null) return START_NOT_STICKY
        val manager = getSystemService(MediaProjectionManager::class.java)
        val p = runCatching { manager.getMediaProjection(code, data) }.getOrNull()
        if (p == null) {
            Log.w(TAG, "sin MediaProjection")
            MirrorSession.onDenied(this)
            stopSelf()
            return START_NOT_STICKY
        }
        // Android 14+: hay que registrar el callback antes de crear la pantalla virtual.
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "captura terminada")
                if (MirrorSession.state.value is MirrorSession.State.Active) MirrorSession.stop(this@MirrorService)
            }
        }, Handler(Looper.getMainLooper()))
        projection = p
        keepScreenOn()
        Log.i(TAG, "captura lista")
        MirrorSession.onConsent(p)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        projection?.stop()
        projection = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    private fun startInForeground() {
        MirrorSession.ensureChannel(this)
        val stop = PendingIntent.getService(
            this, 0, Intent(this, MirrorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, MirrorSession.CHANNEL_ID)
            .setSmallIcon(NIcons.coche)
            .setContentTitle(getString(R.string.mirror_titulo))
            .setContentText(getString(R.string.mirror_notif_activo))
            .setOngoing(true)
            .addAction(0, getString(R.string.mirror_parar), stop)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(MirrorSession.SERVICE_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(MirrorSession.SERVICE_NOTIFICATION_ID, notification)
        }
    }

    @Suppress("DEPRECATION") // SCREEN_BRIGHT_WAKE_LOCK: sin ventana propia, es la única forma de no dejar que se apague
    private fun keepScreenOn() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "NothingMaps:espejo",
        ).also { it.acquire(MAX_WAKE_MS) }
    }

    companion object {
        private const val TAG = "Espejo"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "com.nothingmaps.espejo.PARAR"
        private const val MAX_WAKE_MS = 4 * 60 * 60 * 1000L

        fun intent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, MirrorService::class.java)
                .putExtra(EXTRA_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
    }
}
