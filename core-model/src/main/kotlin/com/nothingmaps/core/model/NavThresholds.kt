package com.nothingmaps.core.model

enum class AnnounceStage { LEJOS, CERCA, AHORA }

/**
 * Umbrales de navegación por modo (brief §10.4, D-12).
 *
 * Desvío (histéresis, ver `DefaultNavigationEngine`): se considera fuera de la ruta tras [offRouteSamples] fixes
 * consecutivos a más de [offRouteM]; o, más rápido, tras [strongOffRouteSamples] fixes consecutivos «claramente» fuera:
 * a más de [strongOffRouteFactor] × [offRouteM] con una precisión de como mucho [strongAccuracyFactor] × [offRouteM], o
 * a más de [offRouteM] con el rumbo opuesto (> [oppositeHeadingDeg]) al de la ruta yendo a más de [headingMinSpeedMps]
 * (el ruido del GPS no hace eso: se queda en un par de decenas de metros y sin rumbo coherente).
 *
 * Recálculo: tras un intento (con éxito) no se vuelve a pedir antes de [rerouteCooldownMs]; si FALLA, se reintenta
 * pronto: [rerouteRetryBaseMs], el doble, el doble… hasta [rerouteRetryMaxMs] (Valhalla responde en ~0,3 s, así que
 * un fallo es casi siempre un corte momentáneo de red).
 */
data class NavThresholds(
    val announceM: Map<AnnounceStage, Double>,
    val offRouteM: Double, val offRouteSamples: Int = 3,
    val arrivalAlongM: Double = 15.0, val arrivalRadiusM: Double = 20.0,
    val rerouteCooldownMs: Long = 5_000,
    val strongOffRouteSamples: Int = 2,
    val strongOffRouteFactor: Double = 2.0,
    val strongAccuracyFactor: Double = 0.5,
    val oppositeHeadingDeg: Double = 135.0,
    val headingMinSpeedMps: Double = 4.0,
    val rerouteRetryBaseMs: Long = 2_000,
    val rerouteRetryMaxMs: Long = 8_000,
) {
    companion object {
        // coche: LEJOS 400, CERCA 150, AHORA 30 · desvío 40 m, 3 muestras (2 si es claro)
        // pie:   CERCA 60,  AHORA 10            · desvío 25 m, 4 muestras (a pie se avanza poco: más margen al ruido)
        // bici:  CERCA 120, AHORA 15            · desvío 30 m, 3 muestras   (D-12)
        fun forMode(mode: TravelMode): NavThresholds = when (mode) {
            TravelMode.COCHE -> NavThresholds(
                announceM = mapOf(
                    AnnounceStage.LEJOS to 400.0,
                    AnnounceStage.CERCA to 150.0,
                    AnnounceStage.AHORA to 30.0,
                ),
                offRouteM = 40.0,
                offRouteSamples = 3,
            )
            TravelMode.PIE -> NavThresholds(
                announceM = mapOf(
                    AnnounceStage.CERCA to 60.0,
                    AnnounceStage.AHORA to 10.0,
                ),
                offRouteM = 25.0,
                offRouteSamples = 4,
                headingMinSpeedMps = 99.0, // a pie el rumbo del GPS no es fiable: sin criterio de rumbo
            )
            TravelMode.BICI -> NavThresholds(
                announceM = mapOf(
                    AnnounceStage.CERCA to 120.0,
                    AnnounceStage.AHORA to 15.0,
                ),
                offRouteM = 30.0,
                offRouteSamples = 3,
                headingMinSpeedMps = 3.0,
            )
        }
    }
}
