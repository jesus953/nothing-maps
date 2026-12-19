package com.nothingmaps.feature.auto.mapping

import androidx.car.app.model.Distance
import com.nothingmaps.core.domain.DistanceUnit
import com.nothingmaps.core.domain.DistanceValue
import com.nothingmaps.core.domain.FormatUseCase
import kotlin.test.Test
import kotlin.test.assertEquals

/** plan-auto §2.6 / D-34: la unidad y el número del coche son los del texto del móvil (D-11). JVM puro. */
class CarDistanceMapperTest {
    private val format = FormatUseCase()

    @Test
    fun unidades() {
        assertEquals(Distance.UNIT_METERS, CarDistanceMapper.unit(DistanceUnit.METROS))
        assertEquals(Distance.UNIT_KILOMETERS_P1, CarDistanceMapper.unit(DistanceUnit.KM_UN_DECIMAL))
        assertEquals(Distance.UNIT_KILOMETERS, CarDistanceMapper.unit(DistanceUnit.KM))
    }

    @Test
    fun de_949m_a_950_metros() {
        val d = CarDistanceMapper.fromMeters(949.0, format)
        assertEquals(950.0, d.displayDistance)
        assertEquals(Distance.UNIT_METERS, d.displayUnit)
    }

    @Test
    fun de_950m_a_1_0_km_con_un_decimal() {
        val d = CarDistanceMapper.fromMeters(950.0, format)
        assertEquals(1.0, d.displayDistance)
        assertEquals(Distance.UNIT_KILOMETERS_P1, d.displayUnit)
    }

    @Test
    fun km_con_decimal_y_km_enteros() {
        CarDistanceMapper.fromMeters(1_480.0, format).let {
            assertEquals(1.5, it.displayDistance)
            assertEquals(Distance.UNIT_KILOMETERS_P1, it.displayUnit)
        }
        CarDistanceMapper.fromMeters(12_400.0, format).let {
            assertEquals(12.0, it.displayDistance)
            assertEquals(Distance.UNIT_KILOMETERS, it.displayUnit)
        }
    }

    @Test
    fun metros_redondeados_a_10() {
        assertEquals(160.0, CarDistanceMapper.fromMeters(158.0, format).displayDistance)
        assertEquals(0.0, CarDistanceMapper.fromMeters(3.0, format).displayDistance)
    }

    @Test
    fun negativo_se_recorta_a_cero_en_vez_de_lanzar() {
        val d = CarDistanceMapper.map(DistanceValue(-10.0, DistanceUnit.METROS))
        assertEquals(0.0, d.displayDistance)
        assertEquals(Distance.UNIT_METERS, d.displayUnit)
    }
}
