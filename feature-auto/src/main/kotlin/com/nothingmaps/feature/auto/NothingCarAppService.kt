package com.nothingmaps.feature.auto

import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Punto de entrada de Android Auto (D-30). `@AndroidEntryPoint` para que Hilt inyecte [CarDeps]
 * desde el mismo grafo singleton que `:app` (una sola sesion de navegacion, D-31).
 */
@AndroidEntryPoint
class NothingCarAppService : CarAppService() {

    @Inject
    lateinit var deps: CarDeps

    override fun onCreate() {
        super.onCreate()
        // Si en el coche NO aparece esta línea, el host ni se enlazó: la app está filtrada antes de
        // arrancar (ver CarDiag).
        CarDiag.log(this, "servicio creado: el host de Android Auto se ha enlazado")
        CarDiag.snapshot(this)
    }

    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            CarDiag.log(this, "validador: APK depurable → se admite cualquier host")
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            CarDiag.log(this, "validador: APK de release → solo los hosts de la lista oficial")
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session {
        // Solo se llega aquí si el validador aceptó al host.
        CarDiag.log(this, "sesión creada: host aceptado")
        return NothingCarSession(deps)
    }

    override fun onDestroy() {
        CarDiag.log(this, "servicio destruido")
        super.onDestroy()
    }
}
