package com.nothingmaps.feature.auto

import java.net.URLDecoder

/**
 * Destino de «Ok Google, navega a … con Nothing Maps» (el Asistente o el botón del volante mandan
 * `androidx.car.app.action.NAVIGATE` al coche con un `geo:`). Puro, con tests.
 * - [Point]: «geo:40.42,-3.70» o «geo:40.42,-3.70?q=40.42,-3.70(Gasolinera)» → coordenadas (y nombre si viene).
 * - [Query]: «geo:0,0?q=gasolinera» o «google.navigation:q=Toledo» → texto que hay que buscar.
 */
sealed interface NavigateRequest {
    data class Point(val lat: Double, val lon: Double, val label: String?) : NavigateRequest
    data class Query(val text: String) : NavigateRequest

    companion object {
        fun parse(uri: String?): NavigateRequest? {
            if (uri.isNullOrBlank()) return null
            return when {
                uri.startsWith("geo:", ignoreCase = true) -> parseGeo(uri.substring(4))
                uri.startsWith("google.navigation:", ignoreCase = true) -> parseQueryOnly(uri.substringAfter(':'))
                else -> null
            }
        }

        private fun parseGeo(rest: String): NavigateRequest? {
            val path = rest.substringBefore('?')
            val q = param(rest, "q")
            // «q=lat,lon(Nombre)»: el punto manda sobre la ruta del geo.
            if (q != null) {
                coords(q.substringBefore('('))?.let { (lat, lon) ->
                    val label = q.substringAfter('(', "").substringBefore(')').takeIf { it.isNotBlank() }
                    return Point(lat, lon, label)
                }
                if (q.isNotBlank()) return Query(q.trim())
            }
            val (lat, lon) = coords(path.substringBefore(';')) ?: return null
            if (lat == 0.0 && lon == 0.0) return null // «geo:0,0» sin q: no dice nada
            return Point(lat, lon, null)
        }

        private fun parseQueryOnly(rest: String): NavigateRequest? {
            val q = param("?$rest", "q") ?: return null
            coords(q)?.let { (lat, lon) -> return Point(lat, lon, null) }
            return q.trim().takeIf { it.isNotEmpty() }?.let(::Query)
        }

        private fun param(rest: String, name: String): String? {
            val query = rest.substringAfter('?', "")
            if (query.isEmpty()) return null
            return query.split('&')
                .firstOrNull { it.substringBefore('=').equals(name, ignoreCase = true) }
                ?.substringAfter('=', "")
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        }

        private fun coords(text: String): Pair<Double, Double>? {
            val parts = text.split(',')
            if (parts.size != 2) return null
            val lat = parts[0].trim().toDoubleOrNull() ?: return null
            val lon = parts[1].trim().toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return lat to lon
        }
    }
}
