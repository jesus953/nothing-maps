package com.nothingmaps.feature.auto.mapping

import androidx.car.app.model.Distance
import com.nothingmaps.core.domain.DistanceUnit
import com.nothingmaps.core.domain.DistanceValue
import com.nothingmaps.core.domain.FormatUseCase

/**
 * [DistanceValue] (regla D-11 de `FormatUseCase.distanceValue`) → `Distance` de car-app (plan-auto §2.6, D-34):
 * `METROS→UNIT_METERS`, `KM_UN_DECIMAL→UNIT_KILOMETERS_P1`, `KM→UNIT_KILOMETERS`. El host pinta el número; como sale
 * ya redondeado, coincide con el texto del móvil («950 m», «1,0 km», «12 km»).
 */
object CarDistanceMapper {

    fun unit(unit: DistanceUnit): Int = when (unit) {
        DistanceUnit.METROS -> Distance.UNIT_METERS
        DistanceUnit.KM_UN_DECIMAL -> Distance.UNIT_KILOMETERS_P1
        DistanceUnit.KM -> Distance.UNIT_KILOMETERS
    }

    /** `Distance.create` lanza con valores negativos: se recorta a 0. */
    fun map(value: DistanceValue): Distance = Distance.create(value.amount.coerceAtLeast(0.0), unit(value.unit))

    fun fromMeters(meters: Double, format: FormatUseCase): Distance = map(format.distanceValue(meters))
}
