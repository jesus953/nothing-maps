package com.nothingmaps.feature.auto.mirror

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.util.Log
import androidx.core.app.NotificationCompat
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.auto.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Espejo de pantalla en el coche (T8.11, petición del cliente): estado compartido entre el móvil (permiso de captura y
 * servicio [MirrorService]) y el coche ([CarMirrorScreen]). Un solo espejo a la vez, del proceso.
 */
object MirrorSession {

    sealed interface State {
        data object Idle : State

        /** Esperando a que el usuario acepte «Compartir pantalla» en el móvil. */
        data object AskingPhone : State

        /** Capturando: [projection] pinta en la superficie del coche. */
        data class Active(val projection: MediaProjection) : State

        /** El usuario ha dicho que no (o el sistema no ha dejado capturar). */
        data object Denied : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Pide en el móvil el permiso de captura (Android lo exige cada vez). Abre [MirrorConsentActivity] y, por si el
     * sistema no deja abrir pantallas desde segundo plano, deja también una notificación que la abre.
     */
    fun request(context: Context) {
        _state.value = State.AskingPhone
        val intent = Intent(context, MirrorConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { Log.w(TAG, "no se pudo abrir el permiso: $it") }
        notify(
            context,
            CONSENT_NOTIFICATION_ID,
            context.getString(R.string.mirror_notif_permiso),
            PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
    }

    /** Sin el servicio de toques activado: notificación que lleva a Ajustes → Accesibilidad. */
    fun notifyTouchesOff(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        notify(
            context,
            TOUCH_NOTIFICATION_ID,
            context.getString(R.string.mirror_notif_toques),
            PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE),
        )
    }

    internal fun onConsent(projection: MediaProjection) {
        _state.value = State.Active(projection)
    }

    internal fun onDenied(context: Context) {
        cancelConsentNotification(context)
        _state.value = State.Denied
    }

    /** Fin del espejo (salir en el coche, «Parar» en el móvil, la captura se corta o el coche se desconecta). */
    fun stop(context: Context) {
        cancelConsentNotification(context)
        context.stopService(Intent(context, MirrorService::class.java))
        _state.value = State.Idle
    }

    internal fun cancelConsentNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(CONSENT_NOTIFICATION_ID)
    }

    internal fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.mirror_channel), NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun notify(context: Context, id: Int, text: String, tap: PendingIntent) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(NIcons.coche)
            .setContentTitle(context.getString(R.string.mirror_titulo))
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java)?.notify(id, notification) }
    }

    internal const val CHANNEL_ID = "espejo"
    internal const val SERVICE_NOTIFICATION_ID = 7107
    private const val CONSENT_NOTIFICATION_ID = 7108
    private const val TOUCH_NOTIFICATION_ID = 7109
    private const val TAG = "Espejo"
}
