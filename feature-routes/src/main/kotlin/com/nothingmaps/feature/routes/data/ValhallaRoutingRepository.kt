package com.nothingmaps.feature.routes.data

import com.nothingmaps.core.domain.CarEtaCorrection
import com.nothingmaps.core.domain.ElevationStatsUseCase
import com.nothingmaps.core.domain.ManeuverMerger
import com.nothingmaps.core.domain.ManeuverTextBuilder
import com.nothingmaps.core.domain.Polyline6
import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.domain.ValhallaManeuverMap
import com.nothingmaps.core.domain.navigation.TraceSimplifier
import com.nothingmaps.core.model.EdgeUse
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RouteSegmentInfo
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * `RoutingRepository` sobre Valhalla (brief SS2, D-10, D-25, T3.2). Costing `auto|pedestrian|bicycle`, alternativas
 * en coche, bici con `use_roads 0.2`/`use_hills`, maniobras 26+27 fusionadas con `exitNumber`, y textos propios en
 * espanol (nunca el `instruction` de Valhalla). Reintentos con espera creciente para fallos transitorios; sin
 * reintento en `SinConexion` (no hay red) ni en errores 4xx (no cambian al repetir).
 */
class ValhallaRoutingRepository @Inject constructor(
    private val api: ValhallaApi,
    private val json: Json,
) : RoutingRepository {

    private val maneuverTextBuilder = ManeuverTextBuilder()
    private val elevationStatsUseCase = ElevationStatsUseCase()
    private val idCounter = AtomicLong(0)

    override suspend fun routes(request: RouteRequest): Result<List<Route>> = try {
        val response = withRetry { api.route(buildRouteBody(request)) }
        val trip = response.trip ?: throw RoutingException(RoutingError.SinRuta)
        val main = mapTrip(trip, request, isAlternative = false)
        val alternates = response.alternates.orEmpty().map { mapTrip(it.trip, request, isAlternative = true) }
        Result.success(listOf(main) + alternates)
    } catch (e: Exception) {
        Result.failure(toRoutingException(e))
    }

    override suspend fun elevation(route: Route): Result<ElevationProfile> = height(route.geometry)

    /**
     * Altimetría de la traza realmente recorrida (resumen de fin de ruta). Una traza a 1 Hz de varias horas tiene
     * miles de puntos: se reduce a [MAX_TRACE_POINTS] antes de enviarla (Valhalla remuestrea a 20 m igualmente).
     */
    override suspend fun elevationFor(geometry: List<LatLng>): Result<ElevationProfile> =
        if (geometry.size < 2) {
            Result.failure(RoutingException(RoutingError.SinRuta))
        } else {
            height(TraceSimplifier.simplify(geometry, MAX_TRACE_POINTS))
        }

    private suspend fun height(geometry: List<LatLng>): Result<ElevationProfile> = try {
        // `range` lleva @EncodeDefault en el DTO: sin él no se envía y Valhalla no devuelve `range_height`.
        val body = ValhallaHeightRequestBody(
            encodedPolyline = Polyline6.encode(geometry),
            resampleDistance = ELEVATION_RESAMPLE_M,
        )
        val response = withRetry { api.height(body) }
        val samples = response.rangeHeight.orEmpty()
            .mapNotNull { pair -> if (pair.size >= 2) ElevationSample(pair[0], pair[1]) else null }
        Result.success(elevationStatsUseCase(samples))
    } catch (e: Exception) {
        Result.failure(toRoutingException(e))
    }

    override suspend fun attributes(route: Route): Result<RouteAttributes> = try {
        val body = ValhallaTraceAttributesRequestBody(
            encodedPolyline = Polyline6.encode(route.geometry),
            costing = costingFor(route.mode),
            filters = ValhallaAttributeFilters(attributes = TRACE_ATTRIBUTES),
        )
        val response = withRetry { api.traceAttributes(body) }
        Result.success(mapAttributes(response))
    } catch (e: Exception) {
        Result.failure(toRoutingException(e))
    }

    // ---- peticion ----

    private fun buildRouteBody(request: RouteRequest): ValhallaRouteRequestBody {
        val originHeading = request.headingDeg?.let { deg -> ((deg % 360f + 360f) % 360f).toInt() }
        val origin = ValhallaLocation(request.origin.position.lat, request.origin.position.lon, originHeading)
        val destination = ValhallaLocation(request.destination.position.lat, request.destination.position.lon)
        val costingOptions = when (request.mode) {
            TravelMode.BICI -> ValhallaCostingOptions(
                bicycle = ValhallaBicycleCostingOptions(
                    // El planificador prefiere carriles bici (brief SS9.4): use_roads bajo penaliza la carretera.
                    useRoads = if (request.options.preferCycleways) BICYCLE_USE_ROADS_PREFER_CYCLEWAYS else 0.5,
                    useHills = request.options.useHills,
                    useFerry = if (request.options.avoidFerries) 0.0 else 0.5,
                ),
            )
            TravelMode.COCHE -> ValhallaCostingOptions(
                auto = ValhallaAutoCostingOptions(
                    useHighways = if (request.options.avoidHighways) 0.0 else 1.0,
                    useTolls = if (request.options.avoidTolls) 0.0 else 0.5,
                    useFerry = if (request.options.avoidFerries) 0.0 else 0.5,
                ),
            )
            TravelMode.PIE -> if (request.options.avoidFerries) {
                ValhallaCostingOptions(pedestrian = ValhallaPedestrianCostingOptions(useFerry = 0.0))
            } else {
                null
            }
        }
        val alternates = if (request.mode == TravelMode.COCHE && request.alternates > 0) request.alternates else null
        return ValhallaRouteRequestBody(
            locations = listOf(origin, destination),
            costing = costingFor(request.mode),
            costingOptions = costingOptions,
            alternates = alternates,
        )
    }

    private fun costingFor(mode: TravelMode): String = when (mode) {
        TravelMode.COCHE -> "auto"
        TravelMode.PIE -> "pedestrian"
        TravelMode.BICI -> "bicycle"
    }

    // ---- respuesta: /route ----

    private fun mapTrip(trip: ValhallaTrip, request: RouteRequest, isAlternative: Boolean): Route {
        val leg = trip.legs.firstOrNull() ?: throw RoutingException(RoutingError.SinRuta)
        val geometry = Polyline6.decode(leg.shape)
        val routeGeometry = if (geometry.size >= 2) RouteGeometry(geometry) else null
        val fused = fuseRoundabouts(leg.maneuvers)
        val maneuvers = fused.mapIndexed { index, m -> toManeuver(m, geometry, routeGeometry, isFirst = index == 0) }
        val merged = ManeuverMerger.merge(maneuvers)
        val lengthM = trip.summary.length * KM_TO_M
        val durationS = trip.summary.time
        // Coche: tramos largos que Valhalla cuenta a menos de 45 km/h por no tener límite en OSM (CarEtaCorrection).
        return CarEtaCorrection.apply(Route(
            id = "valhalla-${costingFor(request.mode)}-${if (isAlternative) "alt" else "main"}-${idCounter.incrementAndGet()}",
            mode = request.mode,
            origin = request.origin,
            destination = request.destination,
            geometry = geometry,
            lengthM = lengthM,
            durationS = durationS,
            legs = listOf(Leg(lengthM, durationS, merged.indices)),
            maneuvers = merged,
            isAlternative = isAlternative,
        ))
    }

    /** Fusiona type 26 (entra en la rotonda, trae `roundabout_exit_count`) con el 27 que le sigue (D-10). */
    private fun fuseRoundabouts(raw: List<ValhallaManeuver>): List<ValhallaManeuver> {
        val result = mutableListOf<ValhallaManeuver>()
        var i = 0
        while (i < raw.size) {
            val current = raw[i]
            val next = raw.getOrNull(i + 1)
            if (current.type == ROUNDABOUT_ENTER && next != null && next.type == ROUNDABOUT_EXIT) {
                result += current.copy(
                    streetNames = next.streetNames ?: current.streetNames,
                    endShapeIndex = next.endShapeIndex,
                    length = current.length + next.length,
                    time = current.time + next.time,
                )
                i += 2
            } else {
                result += current
                i++
            }
        }
        return result
    }

    private fun toManeuver(m: ValhallaManeuver, geometry: List<LatLng>, routeGeometry: RouteGeometry?, isFirst: Boolean): Maneuver {
        val kind = ValhallaManeuverMap.kind(m.type)
        val street = m.streetNames?.firstOrNull()
        val isSteps = m.travelType == "steps" || m.travelType == "stairs"
        val instruction = maneuverTextBuilder.instruction(
            kind = kind,
            street = street,
            exit = m.roundaboutExitCount,
            isStart = isFirst,
            isSteps = isSteps,
            toward = street,
        )
        val index = m.beginShapeIndex.coerceIn(0, (geometry.size - 1).coerceAtLeast(0))
        val point = geometry.getOrNull(index) ?: LatLng(0.0, 0.0)
        val offsetM = routeGeometry?.project(point, fromIndexHint = index.coerceIn(0, (geometry.size - 2).coerceAtLeast(0)))?.alongM ?: 0.0
        return Maneuver(
            kind = kind,
            instruction = instruction,
            streetName = street,
            distanceM = m.length * KM_TO_M,
            durationS = m.time,
            point = point,
            offsetM = offsetM,
            shapeIndex = m.beginShapeIndex,
            bearingBefore = m.bearingBefore,
            bearingAfter = m.bearingAfter,
            exitNumber = m.roundaboutExitCount,
            isSteps = isSteps,
            roundaboutClockwise = false,   // Espana conduce por la derecha: la rotonda se recorre en sentido antihorario
        )
    }

    // ---- respuesta: /trace_attributes ----

    private fun mapAttributes(response: ValhallaTraceAttributesResponse): RouteAttributes {
        var cursor = 0.0
        val segments = response.edges.orEmpty().map { edge ->
            val lengthM = (edge.length ?: 0.0) * KM_TO_M
            val start = cursor
            cursor += lengthM
            RouteSegmentInfo(
                startM = start,
                endM = cursor,
                use = mapEdgeUse(edge.use),
                paved = mapPaved(edge.surface),
                // Valhalla no tiene un `surface` de adoquin propio; paved_rough es la aproximacion mas cercana.
                cobblestone = edge.surface == "paved_rough",
                speedLimitKmh = edge.maxSpeed,
            )
        }
        return RouteAttributes(segments)
    }

    private fun mapEdgeUse(use: String?): EdgeUse = when (use) {
        "footway", "sidewalk", "pedestrian_crossing" -> EdgeUse.ACERA
        "path" -> EdgeUse.SENDERO
        "track" -> EdgeUse.PISTA
        "steps" -> EdgeUse.ESCALERAS
        "cycleway" -> EdgeUse.CARRIL_BICI
        "ferry", "rail_ferry" -> EdgeUse.FERRY
        "road", "alley", "driveway", "parking_aisle", "drive_through", "service_road" -> EdgeUse.CARRETERA
        else -> EdgeUse.OTRO
    }

    private fun mapPaved(surface: String?): Boolean? = when (surface) {
        null -> null
        "paved_smooth", "paved", "paved_rough" -> true
        else -> false   // compacted, dirt, gravel...
    }

    // ---- red: reintentos y errores (brief: manejo serio de errores) ----

    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        var lastError: Exception? = null
        while (attempt < MAX_ATTEMPTS) {
            try {
                return block()
            } catch (e: UnknownHostException) {
                throw e   // sin conexion: reintentar no sirve de nada
            } catch (e: HttpException) {
                if (e.code() < 500) throw e   // error del cliente (incluye 400/442 SinRuta): no es transitorio
                lastError = e
            } catch (e: SocketTimeoutException) {
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
            attempt++
            if (attempt < MAX_ATTEMPTS) delay(backoffMs(attempt))
        }
        throw lastError ?: IllegalStateException("withRetry sin bloque ejecutado")
    }

    private fun backoffMs(attempt: Int): Long = RETRY_BASE_DELAY_MS * (1L shl (attempt - 1))

    private fun toRoutingException(e: Exception): RoutingException = when (e) {
        is RoutingException -> e
        is UnknownHostException -> RoutingException(RoutingError.SinConexion)
        is SocketTimeoutException -> RoutingException(RoutingError.Tiempo)
        is HttpException -> httpToRoutingException(e)
        is IOException -> RoutingException(RoutingError.SinConexion)
        else -> RoutingException(RoutingError.Servidor(-1))
    }

    private fun httpToRoutingException(e: HttpException): RoutingException {
        val code = e.code()
        val errorCode = runCatching {
            e.response()?.errorBody()?.string()?.let { json.decodeFromString<ValhallaErrorBody>(it).errorCode }
        }.getOrNull()
        return if (code == 400 && errorCode == VALHALLA_NO_PATH_ERROR_CODE) {
            RoutingException(RoutingError.SinRuta)
        } else {
            RoutingException(RoutingError.Servidor(code))
        }
    }

    private companion object {
        const val KM_TO_M = 1000.0
        const val ELEVATION_RESAMPLE_M = 20.0
        const val MAX_TRACE_POINTS = 2_000
        const val BICYCLE_USE_ROADS_PREFER_CYCLEWAYS = 0.2
        const val ROUNDABOUT_ENTER = 26
        const val ROUNDABOUT_EXIT = 27
        const val VALHALLA_NO_PATH_ERROR_CODE = 442
        const val MAX_ATTEMPTS = 3
        const val RETRY_BASE_DELAY_MS = 500L
        val TRACE_ATTRIBUTES = listOf(
            "edge.use", "edge.surface", "edge.travel_mode", "edge.speed", "edge.road_class",
            "edge.length", "edge.max_speed",
        )
    }
}
