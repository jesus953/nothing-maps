package com.nothingmaps.feature.navigation.service

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** La notificación de un servicio parado no puede volver a aparecer por una actualización tardía. */
class NotificationGuardTest {

    @Test
    fun tras_parar_ninguna_actualizacion_publica_y_la_parada_cancela_una_sola_vez() {
        val guard = NotificationGuard()
        val posted = AtomicInteger()
        val cancelled = AtomicInteger()

        guard.post { posted.incrementAndGet() }
        guard.stop { cancelled.incrementAndGet() }
        guard.post { posted.incrementAndGet() }   // actualización tardía de un flow vivo
        guard.post { posted.incrementAndGet() }

        assertEquals(1, posted.get())
        assertEquals(1, cancelled.get())
        assertTrue(guard.isStopped)
    }

    @Test
    fun una_actualizacion_en_vuelo_termina_antes_de_que_la_parada_cancele() {
        val guard = NotificationGuard()
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)

        val updater = thread {
            guard.post {
                inside.countDown()
                release.await(2, TimeUnit.SECONDS)   // publicando justo cuando llega la parada
                order += "publicada"
            }
        }
        assertTrue(inside.await(2, TimeUnit.SECONDS))
        val stopper = thread { guard.stop { order += "cancelada" } }
        Thread.sleep(50)
        release.countDown()
        updater.join(2_000)
        stopper.join(2_000)

        // La cancelación va la última: la notificación publicada en vuelo no queda huérfana.
        assertEquals(listOf("publicada", "cancelada"), order)
        guard.post { order += "zombi" }
        assertFalse(order.contains("zombi"))
    }

    @Test
    fun un_start_tras_parar_reabre_el_cerrojo() {
        val guard = NotificationGuard()
        var rebuilt = 0
        guard.reviveIfStopped { rebuilt++ }          // no estaba parado: nada
        assertEquals(0, rebuilt)

        guard.stop { }
        guard.reviveIfStopped { rebuilt++ }
        assertEquals(1, rebuilt)
        assertFalse(guard.isStopped)

        var posted = false
        guard.post { posted = true }
        assertTrue(posted)
    }
}
