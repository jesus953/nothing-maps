package com.nothingmaps.core.nav

import com.nothingmaps.core.model.TravelMode
import kotlinx.serialization.Serializable

@Serializable data object ExploreDest
/** [voice]: abrir Buscar ya escuchando (micro de la barra de Explorar, boceto F10-B). */
@Serializable data class SearchDest(val purpose: SearchPurpose = SearchPurpose.DESTINO, val voice: Boolean = false)
enum class SearchPurpose { DESTINO, ORIGEN_PLANIFICADOR, DESTINO_PLANIFICADOR, ELEGIR_CASA, ELEGIR_TRABAJO }
@Serializable data class PlaceDest(val placeId: String, val name: String, val lat: Double, val lon: Double)
@Serializable data class PlannerDest(val destPlaceId: String? = null, val destName: String? = null,
                                     val destLat: Double? = null, val destLon: Double? = null,
                                     val mode: TravelMode = TravelMode.COCHE,
                                     /** Búsqueda por voz (F10): calcular y empezar a navegar sin tocar «Iniciar». */
                                     val autoStart: Boolean = false)
@Serializable data class StepsDest(val source: StepsSource)
enum class StepsSource { PLANIFICADOR, NAVEGACION }
@Serializable data object NavigationDest
@Serializable data object RecordDest                       // pestaña «Rutas»: grabar un recorrido libre + historial
@Serializable data object RecordingDest                    // grabación en curso y, al terminar, su resumen
@Serializable data class TripDest(val tripId: String)      // resumen de un viaje guardado (TripHistoryRepository)
@Serializable data object SavedDest                        // pestaña Guardados (§9.8, F8a)
@Serializable data object SettingsDest                     // Ajustes (§9.9, mínimo F8a: D-46 + tipografía G.17)
// F8: AboutDest (si «Acerca de» se separa de Ajustes). Debug: ComponentsDest.

const val RESULT_PICKED_PLACE_ID = "picked_place_id"   // Search → Planner (previousBackStackEntry.savedStateHandle)
const val RESULT_CATEGORY = "category"                 // Search → Explore
const val RESULT_FOCUS_PLACE_ID = "focus_place_id"     // Guardados → Explorar: centrar y abrir la hoja del lugar (F8a)
const val RESULT_FOCUS_MARKER_ID = "focus_marker_id"   // Guardados (Marcadores) → Explorar: centrar y seleccionar el marcador (F8a)
