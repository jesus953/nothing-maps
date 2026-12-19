package com.nothingmaps.app

import android.app.Application
import com.nothingmaps.feature.auto.CarDiag
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class NothingMapsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        // Con solo abrir la app queda escrito de dónde está instalada y qué declara el manifiesto, que es
        // lo que decide si Android Auto la lista en el coche (CarDiag).
        CarDiag.snapshot(this)
    }
}
