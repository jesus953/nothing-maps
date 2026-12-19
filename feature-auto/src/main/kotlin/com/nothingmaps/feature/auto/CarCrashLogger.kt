package com.nothingmaps.feature.auto

import android.content.Context

/** Deja en `coche.txt` cualquier excepción no capturada (con sus primeras líneas de traza) y sigue con el manejador de antes. */
internal class CarCrashLogger(
    private val context: Context,
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
        runCatching {
            val trace = error.stackTrace.take(12).joinToString(" | ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            CarDiag.log(context, "ERROR NO CAPTURADO en ${thread.name}: $error · $trace")
            error.cause?.let { CarDiag.log(context, "  causa: $it") }
        }
        previous?.uncaughtException(thread, error)
    }
}
