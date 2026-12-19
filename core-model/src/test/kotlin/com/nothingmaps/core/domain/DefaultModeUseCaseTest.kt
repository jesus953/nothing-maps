package com.nothingmaps.core.domain

import com.nothingmaps.core.model.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultModeUseCaseTest {
    private val useCase = DefaultModeUseCase()

    @Test
    fun menos_de_2km_es_a_pie() {
        assertEquals(TravelMode.PIE, useCase(500.0))
        assertEquals(TravelMode.PIE, useCase(1_999.9))
    }

    @Test
    fun dos_km_o_mas_es_coche() {
        assertEquals(TravelMode.COCHE, useCase(2_000.0))
        assertEquals(TravelMode.COCHE, useCase(15_000.0))
    }
}
