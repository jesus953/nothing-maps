package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface RoutingRepository {
    suspend fun routes(request: RouteRequest): Result<List<Route>>      // [principal, alternativas…]
    suspend fun elevation(route: Route): Result<ElevationProfile>      // Valhalla /height, 20 m
    suspend fun attributes(route: Route): Result<RouteAttributes>      // Valhalla /trace_attributes edge_walk
    /** Altimetría de una traza cualquiera (la recorrida de verdad, resumen de fin de ruta). Valhalla /height, 20 m. */
    suspend fun elevationFor(geometry: List<LatLng>): Result<ElevationProfile>
}

data class RouteTag(val kind: RouteTagKind, val distanceM: Double?)
enum class RouteTagKind { SENDERO, ESCALERAS, EMPEDRADO, CARRIL_BICI, SIN_ASFALTAR }

interface TrafficIncidentsProvider { fun incidents(route: Route): Flow<List<TrafficIncident>> }  // binding vacío (§9.5)
data class TrafficIncident(val text: String, val position: LatLng)

/** Ruta elegida en el planificador, para Pasos (9.7) e Iniciar. En memoria. */
interface RouteSelectionStore { val selection: StateFlow<RouteSelection?>; fun set(selection: RouteSelection) }
data class RouteSelection(val route: Route, val alternatives: List<Route>, val destinationTitle: String)
