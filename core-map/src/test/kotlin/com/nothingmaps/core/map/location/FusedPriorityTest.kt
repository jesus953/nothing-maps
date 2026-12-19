package com.nothingmaps.core.map.location

import com.google.android.gms.location.Priority
import kotlin.test.Test
import kotlin.test.assertEquals

/** Prioridad de las peticiones de ubicación según el intervalo (revisión, punto 10: pausa de la grabación). */
class FusedPriorityTest {

    @Test
    fun por_debajo_de_5_s_alta_precision_y_desde_5_s_equilibrada() {
        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, priorityFor(1_000L))
        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, priorityFor(4_999L))
        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, priorityFor(5_000L))
        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, priorityFor(10_000L))
    }
}
