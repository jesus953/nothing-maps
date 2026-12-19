package com.nothingmaps.feature.search.data

import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import kotlinx.coroutines.delay
import retrofit2.HttpException

/**
 * Reintenta [block] con espera creciente (400 ms, 1,2 s) ante fallos pasajeros de los servidores públicos: tiempo de
 * espera agotado, corte de conexión, 429 (límite de peticiones) y 502/503/504. Sin conexión (host no resuelto o
 * conexión rechazada) y los errores 4xx se devuelven a la primera: reintentar no los arregla y solo haría esperar.
 */
internal suspend fun <T> withRetry(delaysMs: List<Long> = DEFAULT_BACKOFF_MS, block: suspend () -> T): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (attempt >= delaysMs.size || !isTransient(e)) throw e
            delay(delaysMs[attempt])
            attempt++
        }
    }
}

internal fun isTransient(e: Throwable): Boolean = when (e) {
    is HttpException -> e.code() == 429 || e.code() in 502..504
    is UnknownHostException, is ConnectException -> false
    is IOException -> true
    else -> false
}

internal val DEFAULT_BACKOFF_MS = listOf(400L, 1_200L)
