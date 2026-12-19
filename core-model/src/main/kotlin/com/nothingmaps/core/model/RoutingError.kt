package com.nothingmaps.core.model

sealed interface RoutingError {
    data object SinConexion : RoutingError
    data object SinRuta : RoutingError
    data object Tiempo : RoutingError
    data class Servidor(val code: Int) : RoutingError
}
class RoutingException(val error: RoutingError) : Exception()
