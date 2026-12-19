package com.nothingmaps.core.map.location

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Si la ubicación se puede usar ahora: permiso de ubicación concedido y ubicación del sistema activada. Es de lo que
 * cuelga [FusedLocationProvider.fixes]: al cambiar, el flujo se reengancha solo (antes se cerraba para siempre si
 * faltaba el permiso en el primer arranque, y no se enteraba si se activaba la ubicación con la app abierta).
 *
 * La ubicación del sistema se sigue con `PROVIDERS_CHANGED_ACTION` (llega también al activarla desde los ajustes
 * rápidos, sin pasar por `onResume`). El permiso no tiene broadcast: lo refrescan [refresh] el callback del lanzador
 * de permisos (MainActivity, Explorar) y `MainActivity.onResume` (vuelta de los ajustes de la app).
 */
@Singleton
class LocationAvailability @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Status(val permissionGranted: Boolean, val systemLocationEnabled: Boolean) {
        val usable: Boolean get() = permissionGranted && systemLocationEnabled
    }

    private val _status = MutableStateFlow(read())
    val status: StateFlow<Status> = _status.asStateFlow()

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        // Singleton de aplicación: el receptor vive lo que el proceso, no hace falta darlo de baja.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Relee permiso y ubicación del sistema. Barato; llámalo sin miedo al volver a la app. */
    fun refresh() {
        _status.value = read()
    }

    private fun read(): Status {
        val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val enabled = manager?.let { LocationManagerCompat.isLocationEnabled(it) } ?: false
        return Status(permissionGranted = permission, systemLocationEnabled = enabled)
    }
}
