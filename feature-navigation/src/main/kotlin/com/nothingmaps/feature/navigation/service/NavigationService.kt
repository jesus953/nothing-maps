package com.nothingmaps.feature.navigation.service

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
import com.nothingmaps.feature.navigation.R
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.ui.R as CoreUiR
import com.nothingmaps.feature.navigation.trip.TripTracker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Servicio en primer plano de la navegación guiada (T6.2, brief §9.5/§10.5, D-28): alimenta el
 * [NavigationEngine] (`@Singleton`, compartido con la UI) con los fixes de [locationProvider] a
 * 1 Hz mientras vive, y mantiene la notificación persistente con la siguiente maniobra. No decide
 * cuándo arrancar la ruta —eso lo hace [AndroidNavigationSessionController.start] llamando primero
 * a `engine.start(route)`—, así que aquí solo hace falta arrancar/parar el flujo de ubicación.
 * El toque en la notificación abre la app; la acción «Salir» es un `PendingIntent` de este mismo servicio
 * ([ACTION_STOP]) que para la sesión (la pantalla, al ver el motor parado, enseña el resumen o sale).
 * Cada fix real va también a [TripTracker] (resumen de fin de ruta). `START_NOT_STICKY`: si el sistema
 * lo mata, no resucita con el motor parado; [AndroidNavigationSessionController.isActive] vuelve a `false`.
 */
@AndroidEntryPoint
class NavigationService : Service() {

    @Inject lateinit var engine: NavigationEngine
    @Inject lateinit var locationProvider: LocationProvider
    @Inject lateinit var tripTracker: TripTracker
    @Inject lateinit var sessionController: AndroidNavigationSessionController

    private var job: Job? = null
    private lateinit var scope: CoroutineScope

    /** Cerrojo de la notificación (ver [NotificationGuard]): nada la publica de nuevo tras parar. */
    private val notificationGuard = NotificationGuard()

    override fun onCreate() {
        super.onCreate()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_STOP) reviveIfStopped()
        // Siempre a primer plano antes de nada (revisión): tras `startForegroundService`, parar sin `startForeground`
        // cierra la app (ForegroundServiceDidNotStartInTimeException).
        val promoted = try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(engine.state.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
            true
        } catch (e: RuntimeException) { // SecurityException (sin permiso) o ForegroundServiceStartNotAllowedException
            // Sin permiso de ubicación (Android 14+): no se puede ser servicio `location`.
            false
        }
        if (intent?.action == ACTION_STOP) {
            // «Salir»: para y guarda el viaje si hay resumen, aunque la pantalla no exista.
            sessionController.stop()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }
        if (!promoted) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = scope.launch {
                locationProvider.fixes(FIX_INTERVAL_MS).collect { fix ->
                    tripTracker.add(fix)
                    engine.onFix(fix)
                }
            }
            engine.state.onEach { state ->
                // Parado (INACTIVA): nada que publicar; se quita la notificación en lugar de actualizarla.
                if (state.phase == NavPhase.INACTIVA) stopForegroundAndSelf() else postNotification(state)
            }.launchIn(scope)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeNotification()
        job = null
        sessionController.onServiceDestroyed()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Publica la notificación de [state] salvo que el servicio ya esté parado. */
    private fun postNotification(state: NavigationState) {
        notificationGuard.post {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    /** Marca el servicio como parado, cancela el alcance (flows y corrutinas vivas) y quita la notificación. */
    private fun removeNotification() {
        notificationGuard.stop {
            scope.cancel()
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    /** Parada por llegada, «Salir», ✕, atrás o muerte de la sesión: fuera la notificación y fuera el servicio. */
    private fun stopForegroundAndSelf() {
        removeNotification()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    /** Un `start` que llega a una instancia ya parada pero aún no destruida: alcance y notificación nuevos. */
    private fun reviveIfStopped() {
        notificationGuard.reviveIfStopped {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            job = null
        }
    }

    private fun buildNotification(state: NavigationState): Notification {
        val title = state.currentManeuver?.instruction
            ?: if (state.arrived) getString(R.string.nav_notification_arrived) else getString(R.string.nav_notification_default_title)
        val text = state.currentManeuver?.streetName
        val openApp = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = openApp?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, NavigationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val exitAction = NotificationCompat.Action.Builder(CoreUiR.drawable.ic_ui_cerrar, getString(R.string.nav_action_exit), stopIntent).build()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(CoreUiR.drawable.ic_ui_navegar)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .addAction(exitAction)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.nav_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = getString(R.string.nav_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "navegacion"
        const val NOTIFICATION_ID = 4201
        const val FIX_INTERVAL_MS = 1_000L
        const val ACTION_STOP = "com.nothingmaps.navigation.STOP"
        private const val REQUEST_STOP = 1

        fun intent(context: Context): Intent = Intent(context, NavigationService::class.java)
    }
}
