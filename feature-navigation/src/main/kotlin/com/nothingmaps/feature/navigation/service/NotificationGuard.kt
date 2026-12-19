package com.nothingmaps.feature.navigation.service

/**
 * Cerrojo de la notificación de un servicio en primer plano. Las actualizaciones (flows y corrutinas del servicio,
 * en otro hilo) pasan por [post]; la parada, por [stop]. Ambas comparten cerrojo, así que una actualización que
 * estaba en vuelo termina ANTES de que la parada cancele la notificación, y cualquiera posterior ya no se publica:
 * la notificación no «resucita» tras parar.
 */
internal class NotificationGuard {
    private val lock = Any()
    private var stopped = false

    /** Ejecuta [publish] (la publicación de la notificación) solo mientras no se haya parado. */
    fun post(publish: () -> Unit) {
        synchronized(lock) {
            if (!stopped) publish()
        }
    }

    /** Marca la parada y ejecuta [teardown] (cancelar el alcance y la notificación) dentro del cerrojo. */
    fun stop(teardown: () -> Unit) {
        synchronized(lock) {
            stopped = true
            teardown()
        }
    }

    /** Si estaba parada, la reabre y ejecuta [rebuild] (alcance nuevo). Un `start` tras `stopSelf` en la misma instancia. */
    fun reviveIfStopped(rebuild: () -> Unit) {
        synchronized(lock) {
            if (!stopped) return
            stopped = false
            rebuild()
        }
    }

    val isStopped: Boolean get() = synchronized(lock) { stopped }
}
