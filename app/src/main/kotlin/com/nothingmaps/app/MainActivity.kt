package com.nothingmaps.app

import com.nothingmaps.core.ui.theme.NColors
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nothingmaps.core.map.LocalShowBusinesses
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.UserFontsRepository
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.core.ui.theme.userNFontFamilies
import com.nothingmaps.core.map.location.LocationAvailability
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * T4.0: edge-to-edge, fondo negro puro (§3.3), permiso de ubicación al arrancar y el NavHost real. El resultado del
 * permiso y cada vuelta a la app releen [LocationAvailability]: de eso cuelga el flujo de ubicación, que así se
 * reengancha al conceder el permiso o activar la ubicación (antes el puck no salía hasta reiniciar).
 *
 * Las fuentes de usuario (G.17, Ajustes §9.9) se leen aquí, en la raíz, y se inyectan en
 * [NothingTheme] vía [userNFontFamilies]: como [com.nothingmaps.core.ui.theme.LocalNFonts] las
 * reparte por `CompositionLocalProvider`, cambiar de fuente en Ajustes recompone toda la app en
 * caliente, sin reiniciar.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var locationAvailability: LocationAvailability
    @Inject lateinit var userFonts: UserFontsRepository
    @Inject lateinit var preferences: AppPreferences

    override fun onResume() {
        super.onResume()
        locationAvailability.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CrashReporter.showPendingReport(this)
        // Estilo (Ajustes): el acento se fija antes de pintar nada y, si cambia, en caliente: la interfaz lo lee como
        // estado de Compose y se repinta; el mapa lo toma al crearse (al volver de Ajustes). Recrear la Activity sacaba
        // de Ajustes a otra pestaña.
        val essential = runBlocking { runCatching { preferences.essentialStyle.first() }.getOrDefault(false) }
        NColors.usarEssential(essential)
        lifecycleScope.launch {
            preferences.essentialStyle.drop(1).distinctUntilChanged().collect { NColors.usarEssential(it) }
        }
        // La skin del mapa elegida en Ajustes (Nothing, Neon Coast…) también en el móvil.
        com.nothingmaps.feature.auto.map.PhoneSkins.install(lifecycleScope, preferences)
        setContent {
            val fontPaths by userFonts.fontPaths().collectAsStateWithLifecycle(initialValue = emptyMap())
            val fonts = remember(fontPaths) { userNFontFamilies(fontPaths) }
            // «Mostrar negocios en el mapa» (Ajustes): lo leen todos los NothingMap y aplican el filtro en caliente.
            val showBusinesses by preferences.showBusinesses.collectAsStateWithLifecycle(initialValue = true)
            CompositionLocalProvider(LocalShowBusinesses provides showBusinesses) {
            NothingTheme(fonts = fonts) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    val locationPermissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions(),
                    ) { locationAvailability.refresh() }
                    LaunchedEffect(Unit) {
                        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                            PackageManager.PERMISSION_GRANTED
                        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                            PackageManager.PERMISSION_GRANTED
                        if (!fine || !coarse) {
                            locationPermissionLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                            )
                        }
                    }
                    NothingNavHost()
                }
            }
            }
        }
    }
}
