package com.nothingmaps.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Solo en builds depurables: guarda la traza del último cierre inesperado y la muestra al volver a abrir,
 * con opción de compartirla. Sin emulador ni adb, es la única forma de que el usuario nos pase el error.
 */
object CrashReporter {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        if (!isDebuggable(context)) return
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText("Hilo: ${thread.name}\n\n${error.stackTraceToString()}") }
            previous?.uncaughtException(thread, error)
        }
    }

    fun showPendingReport(activity: Activity) {
        if (!isDebuggable(activity)) return
        val file = File(activity.filesDir, FILE)
        if (!file.exists()) return
        val report = runCatching { file.readText() }.getOrDefault("")
        file.delete()
        AlertDialog.Builder(activity)
            .setTitle("La app se cerró")
            .setMessage(report.take(4000))
            .setPositiveButton("Compartir") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                activity.startActivity(Intent.createChooser(send, "Compartir error"))
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun isDebuggable(context: Context) =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}
