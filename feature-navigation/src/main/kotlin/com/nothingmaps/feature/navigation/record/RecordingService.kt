package com.nothingmaps.feature.navigation.record

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R as CoreUiR
import com.nothingmaps.feature.navigation.R
import com.nothingmaps.feature.navigation.service.NotificationGuard
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano de la grabación libre, hermano de `NavigationService` (brief §10.5): mientras vive pasa
 * cada fix a [RecordingSession] (1 Hz) y mantiene la notificación persistente con el tiempo y la distancia
 * («0:12:31 · 3,4 km»), refrescada cada segundo, y la acción «Terminar» ([ACTION_FINISH]), que termina y guarda la
 * grabación (la pantalla, al verla terminada, enseña el resumen). Se para solo cuando la sesión deja de estar activa.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@AndroidEntryPoint
class RecordingService : Service() {

    @Inject lateinit var session: RecordingSession
    @Inject lateinit var locationProvider: LocationProvider

    private lateinit var scope: CoroutineScope
    private var job: Job? = null
    private val format = FormatUseCase()

    /** Cerrojo de la notificación (ver [NotificationGuard]): nada la publica de nuevo tras parar. */
    private val notificationGuard = NotificationGuard()

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_FINISH) reviveIfStopped()
        // Siempre a primer plano antes de nada (revisión): tras `startForegroundService`, parar sin `startForeground`
        // cierra la app (ForegroundServiceDidNotStartInTimeException).
        val promoted = promote()
        if (intent?.action == ACTION_FINISH) {
            session.finish()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        if (!promoted) {
            // Sin permiso de ubicación (Android 14+): no se puede ser servicio `location`; se termina con lo que haya.
            session.finish()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        if (!session.state.value.active) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = scope.launch {
                // En pausa no hace falta GPS a 1 Hz: se pide cada 10 s (los fixes solo mueven el puck).
                launch {
                    session.state
                        .map { it.status == RecordingStatus.PAUSADA }
                        .distinctUntilChanged()
                        .flatMapLatest { paused -> locationProvider.fixes(if (paused) PAUSED_FIX_INTERVAL_MS else FIX_INTERVAL_MS) }
                        .collect { session.onFix(it) }
                }
                while (isActive) {
                    if (!session.state.value.active) {
                        stopForegroundAndSelf()
                        break
                    }
                    postNotification()
                    delay(NOTIFICATION_REFRESH_MS)
                }
            }
        }
        return START_NOT_STICKY
    }

    /** `startForeground` con la notificación actual; false si Android no deja (sin permiso de ubicación). */
    private fun promote(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
        )
        true
    } catch (e: RuntimeException) { // SecurityException (sin permiso) o ForegroundServiceStartNotAllowedException
        false
    }

    /** Publica la notificación actual salvo que el servicio ya esté parado. */
    private fun postNotification() {
        notificationGuard.post {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    /** Marca el servicio como parado, cancela el alcance (corrutinas vivas) y quita la notificación. */
    private fun removeNotification() {
        notificationGuard.stop {
            scope.cancel()
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    /** Parada por «Terminar», sesión acabada o atrás: fuera la notificación y fuera el servicio. */
    private fun stopForegroundAndSelf() {
        removeNotification()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    /** Un `start` que llega a una instancia ya parada pero aún no destruida: alcance nuevo. */
    private fun reviveIfStopped() {
        notificationGuard.reviveIfStopped {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            job = null
        }
    }

    override fun onDestroy() {
        removeNotification()
        job = null
        session.onServiceDestroyed()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val state = session.state.value
        val title = when {
            state.status == RecordingStatus.PAUSADA -> getString(R.string.rec_notification_paused)
            state.mode == TravelMode.BICI -> getString(R.string.rec_notification_bici)
            state.mode == TravelMode.PIE -> getString(R.string.rec_notification_pie)
            else -> getString(R.string.rec_notification_coche)
        }
        val text = "${format.clockDuration(state.activeMs(System.currentTimeMillis()) / 1_000.0)} · ${format.distance(state.distanceM)}"
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val finishIntent = PendingIntent.getService(
            this,
            REQUEST_FINISH,
            Intent(this, RecordingService::class.java).setAction(ACTION_FINISH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val finishAction = NotificationCompat.Action.Builder(CoreUiR.drawable.ic_ui_cerrar, getString(R.string.rec_action_finish), finishIntent).build()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(CoreUiR.drawable.ic_ui_ruta)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .addAction(finishAction)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.rec_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = getString(R.string.rec_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "grabacion"
        const val NOTIFICATION_ID = 4202
        const val FIX_INTERVAL_MS = 1_000L
        const val PAUSED_FIX_INTERVAL_MS = 10_000L
        const val NOTIFICATION_REFRESH_MS = 1_000L
        const val ACTION_FINISH = "com.nothingmaps.recording.FINISH"
        private const val REQUEST_FINISH = 2

        fun intent(context: Context): Intent = Intent(context, RecordingService::class.java)
    }
}

/** [RecordingServiceLauncher] real: sube y baja [RecordingService]. */
@Singleton
class AndroidRecordingServiceLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
) : RecordingServiceLauncher {
    override fun start() {
        ContextCompat.startForegroundService(context, RecordingService.intent(context))
    }

    override fun stop() {
        context.stopService(RecordingService.intent(context))
    }
}
