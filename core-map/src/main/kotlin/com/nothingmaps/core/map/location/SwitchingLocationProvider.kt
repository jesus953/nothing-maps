package com.nothingmaps.core.map.location

import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * `LocationProvider` de los builds depurables (D-13, T9.3): la ubicación real ([FusedLocationProvider]) salvo cuando la
 * simulación está activada y hay una ruta en curso, que pasa a [SimulatedLocationProvider]. El cambio es en caliente:
 * quien esté recolectando `fixes()` (servicio de navegación, Explorar…) no tiene que volver a suscribirse.
 * En release no se usa: `LocationModule` da directamente el Fused.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SwitchingLocationProvider @Inject constructor(
    private val fused: FusedLocationProvider,
    private val simulated: SimulatedLocationProvider,
) : LocationProvider {

    override fun fixes(intervalMs: Long): Flow<LocationFix> =
        combine(simulated.enabled, simulated.activeRoute.map { it != null }) { on, hasRoute -> on && hasRoute }
            .distinctUntilChanged()
            .flatMapLatest { useSimulation -> if (useSimulation) simulated.fixes(intervalMs) else fused.fixes(intervalMs) }

    override fun compassHeading(): Flow<Float> = fused.compassHeading()

    override suspend fun lastKnown(): LocationFix? =
        if (simulated.enabled.value) simulated.lastKnown() else fused.lastKnown()

    override fun hasPermission(): Boolean = fused.hasPermission()
}
