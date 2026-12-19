package com.nothingmaps.feature.auto.mapping

import androidx.car.app.navigation.model.Maneuver as CarManeuver
import com.nothingmaps.core.domain.ValhallaManeuverMap
import com.nothingmaps.core.model.ManeuverKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** plan-auto §2.6 / D-35 (tipos de car-app) sobre la tabla de Valhalla de D-10. JVM puro. */
class CarManeuverMapperTest {

    @Test
    fun los_ocho_tipos_segun_la_tabla_del_plan() {
        val expected = mapOf(
            ManeuverKind.RECTO to CarManeuver.TYPE_STRAIGHT,
            ManeuverKind.DERECHA to CarManeuver.TYPE_TURN_NORMAL_RIGHT,
            ManeuverKind.IZQUIERDA to CarManeuver.TYPE_TURN_NORMAL_LEFT,
            ManeuverKind.LEVE_DERECHA to CarManeuver.TYPE_TURN_SLIGHT_RIGHT,
            ManeuverKind.LEVE_IZQUIERDA to CarManeuver.TYPE_TURN_SLIGHT_LEFT,
            ManeuverKind.CAMBIO_SENTIDO to CarManeuver.TYPE_U_TURN_LEFT,
            ManeuverKind.ROTONDA to CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW,
            ManeuverKind.LLEGADA to CarManeuver.TYPE_DESTINATION,
        )
        assertEquals(ManeuverKind.entries.toSet(), expected.keys)
        for ((kind, type) in expected) {
            val exit = if (kind == ManeuverKind.ROTONDA) 2 else null
            assertEquals(type, CarManeuverMapper.type(kind, exitNumber = exit), "$kind")
            assertEquals(type, CarManeuverMapper.map(kind, exitNumber = exit).type, "$kind")
        }
    }

    @Test
    fun tabla_d10_de_valhalla_hasta_car_app() {
        val right = CarManeuver.TYPE_TURN_NORMAL_RIGHT
        val left = CarManeuver.TYPE_TURN_NORMAL_LEFT
        val slightRight = CarManeuver.TYPE_TURN_SLIGHT_RIGHT
        val slightLeft = CarManeuver.TYPE_TURN_SLIGHT_LEFT
        val expected = buildMap {
            listOf(9, 18, 20, 23).forEach { put(it, slightRight) }
            listOf(10, 11).forEach { put(it, right) }
            listOf(12, 13).forEach { put(it, CarManeuver.TYPE_U_TURN_LEFT) }
            listOf(14, 15).forEach { put(it, left) }
            listOf(16, 19, 21, 24).forEach { put(it, slightLeft) }
            listOf(26, 27).forEach { put(it, CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW) }
            listOf(4, 5, 6).forEach { put(it, CarManeuver.TYPE_DESTINATION) }
            (listOf(0, 1, 2, 3, 7, 8, 17, 22, 25) + (28..43)).forEach { put(it, CarManeuver.TYPE_STRAIGHT) }
        }
        assertEquals((0..43).toSet(), expected.keys)
        for ((valhallaType, carType) in expected) {
            val kind = ValhallaManeuverMap.kind(valhallaType)
            val exit = if (kind == ManeuverKind.ROTONDA) 3 else null
            assertEquals(carType, CarManeuverMapper.map(kind, exitNumber = exit).type, "valhalla $valhallaType")
        }
    }

    @Test
    fun rotonda_antihoraria_con_numero_de_salida() {
        val m = CarManeuverMapper.map(ManeuverKind.ROTONDA, exitNumber = 2, clockwise = false)
        assertEquals(CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW, m.type)
        assertEquals(2, m.roundaboutExitNumber)
    }

    @Test
    fun rotonda_horaria_con_numero_de_salida() {
        val m = CarManeuverMapper.map(ManeuverKind.ROTONDA, exitNumber = 4, clockwise = true)
        assertEquals(CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW, m.type)
        assertEquals(4, m.roundaboutExitNumber)
    }

    @Test
    fun rotonda_sin_numero_de_salida_no_lanza_y_solo_entra() {
        // Builder.build() lanza si ENTER_AND_EXIT no lleva salida: sin ella se usa ENTER_CCW/CW.
        assertEquals(CarManeuver.TYPE_ROUNDABOUT_ENTER_CCW, CarManeuverMapper.map(ManeuverKind.ROTONDA).type)
        assertEquals(CarManeuver.TYPE_ROUNDABOUT_ENTER_CW, CarManeuverMapper.map(ManeuverKind.ROTONDA, clockwise = true).type)
        assertEquals(CarManeuver.TYPE_ROUNDABOUT_ENTER_CCW, CarManeuverMapper.map(ManeuverKind.ROTONDA, exitNumber = 0).type)
    }

    @Test
    fun solo_la_rotonda_lleva_numero_de_salida() {
        // Un exitNumber suelto en otra maniobra no debe llegar a setRoundaboutExitNumber (lanzaría).
        val m = CarManeuverMapper.map(ManeuverKind.DERECHA, exitNumber = 2)
        assertEquals(CarManeuver.TYPE_TURN_NORMAL_RIGHT, m.type)
    }

    @Test
    fun primera_maniobra_es_depart() {
        assertEquals(CarManeuver.TYPE_DEPART, CarManeuverMapper.map(ManeuverKind.RECTO, isFirst = true).type)
        assertEquals(CarManeuver.TYPE_DEPART, CarManeuverMapper.map(ManeuverKind.DERECHA, isFirst = true).type)
        assertEquals(
            CarManeuver.TYPE_DEPART,
            CarManeuverMapper.map(ManeuverKind.ROTONDA, exitNumber = 1, isFirst = true).type,
        )
        assertEquals(CarManeuver.TYPE_STRAIGHT, CarManeuverMapper.map(ManeuverKind.RECTO, isFirst = false).type)
    }

    @Test
    fun ruta_degenerada_cuya_primera_maniobra_es_la_llegada() {
        assertEquals(CarManeuver.TYPE_DESTINATION, CarManeuverMapper.map(ManeuverKind.LLEGADA, isFirst = true).type)
    }

    @Test
    fun sin_icono_si_no_se_pasa() {
        assertNull(CarManeuverMapper.map(ManeuverKind.RECTO).icon)
    }
}
