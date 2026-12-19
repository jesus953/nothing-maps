package com.nothingmaps.core.map.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * `LocationProvider` (plan §2.1) con Fused Location a 1 Hz y alta precision, y rumbo con
 * `TYPE_ROTATION_VECTOR` para el cono del puck (brief §7.3). La app no lo usa directamente: pasa por
 * [SwitchingLocationProvider] en builds depurables (ubicación simulada, D-13).
 *
 * [fixes] cuelga de [LocationAvailability]: sin permiso o sin ubicación del sistema no emite nada, pero no se cierra;
 * en cuanto se conceden/activan se reengancha solo (antes, en la primera instalación, el puck no salía hasta reiniciar).
 */
@Singleton
class FusedLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: FusedLocationProviderClient,
    private val availability: LocationAvailability,
) : LocationProvider {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun fixes(intervalMs: Long): Flow<LocationFix> = availability.status
        .map { it.usable }
        .distinctUntilChanged()
        .flatMapLatest { usable -> if (usable) updates(intervalMs) else emptyFlow() }

    private fun updates(intervalMs: Long): Flow<LocationFix> = callbackFlow {
        if (!availability.status.value.permissionGranted) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(priorityFor(intervalMs), intervalMs).build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it.toFix()) }
            }
        }
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            // Permiso retirado entre la comprobación y la petición: se reengancha cuando vuelva.
            close()
            return@callbackFlow
        }
        awaitClose { client.removeLocationUpdates(callback) }
    }

    override fun compassHeading(): Flow<Float> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensorManager == null || sensor == null) {
            close()
            return@callbackFlow
        }
        val rotationMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var smoothed: Float? = null
        var lastSent: Float? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                val raw = (Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f
                // Filtro paso bajo circular: sin él el cono del puck va a tirones.
                val prev = smoothed
                val next = if (prev == null) raw else {
                    val delta = ((raw - prev + 540f) % 360f) - 180f
                    (prev + delta * 0.2f + 360f) % 360f
                }
                smoothed = next
                if (prev == null || kotlin.math.abs(((next - (lastSent ?: next) + 540f) % 360f) - 180f) >= 1f || lastSent == null) {
                    lastSent = next
                    trySend(next)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sensorManager.unregisterListener(listener) }
    }

    override suspend fun lastKnown(): LocationFix? {
        if (!availability.status.value.permissionGranted) return null
        return suspendCancellableCoroutine { continuation ->
            client.lastLocation
                .addOnSuccessListener { location -> continuation.resume(location?.toFix()) }
                .addOnFailureListener { continuation.resume(null) }
        }
    }

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}

private fun Location.toFix(): LocationFix = LocationFix(
    position = LatLng(latitude, longitude),
    accuracyM = accuracy,
    bearingDeg = if (hasBearing()) bearing else null,
    speedMps = if (hasSpeed()) speed else null,
    timeMs = time,
)

/** Intervalos a partir de los que basta la precisión equilibrada (p. ej. la grabación en pausa pide cada 10 s). */
internal const val BALANCED_PRIORITY_MIN_INTERVAL_MS = 5_000L

/**
 * Prioridad de Fused según el intervalo: por debajo de 5 s (navegación, grabación, puck) GPS a toda precisión; desde
 * 5 s, `PRIORITY_BALANCED_POWER_ACCURACY`, que ahorra batería (wifi/antenas, GPS solo si hace falta).
 */
internal fun priorityFor(intervalMs: Long): Int =
    if (intervalMs >= BALANCED_PRIORITY_MIN_INTERVAL_MS) Priority.PRIORITY_BALANCED_POWER_ACCURACY else Priority.PRIORITY_HIGH_ACCURACY
