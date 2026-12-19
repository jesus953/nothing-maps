package com.nothingmaps.feature.auto.settings

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.model.CarMicSource
import com.nothingmaps.core.model.CarVoiceMode
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.EngineSkinLayer
import com.nothingmaps.feature.auto.mirror.MirrorEntry
import kotlinx.coroutines.launch

/**
 * Ajustes del coche (el ⚙ de Inicio): «Voz en el coche» (el mismo ajuste del móvil; tocar pasa al siguiente modo),
 * «Micrófono» (del coche o del móvil, [CarMicSource]) y «Versión». Tocar «Versión» 7 veces seguidas, como las opciones
 * de desarrollador de Android, abre el espejo de pantalla (T8.11, gesto secreto) en la edición Completa ([MirrorEntry]);
 * en la básica «Versión» solo muestra el número.
 */
class CarSettingsScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
) : Screen(carContext) {

    private var voiceMode = CarVoiceMode.TODO
    private var micSource = CarMicSource.COCHE
    private var skin = EngineSkinLayer.SKIN_NOTHING
    private var skinHour = -1f
    private var mission = true
    private var skinWeather = "auto"
    private var versionTaps = 0
    private var lastTapMs = 0L

    init {
        lifecycleScope.launch {
            deps.prefs.carVoiceMode.collect {
                voiceMode = it
                invalidate()
            }
        }
        lifecycleScope.launch {
            deps.prefs.skinRouteMission.collect {
                mission = it
                invalidate()
            }
        }
        lifecycleScope.launch {
            deps.prefs.skinHour.collect {
                skinHour = it
                invalidate()
            }
        }
        lifecycleScope.launch {
            deps.prefs.skinWeather.collect {
                skinWeather = it
                invalidate()
            }
        }
        lifecycleScope.launch {
            deps.prefs.mapSkin.collect {
                skin = it
                invalidate()
            }
        }
        lifecycleScope.launch {
            deps.prefs.carMicSource.collect {
                micSource = it
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val voice = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_voz))
            .addText(voiceLabel(voiceMode))
            .setOnClickListener {
                val next = CarVoiceMode.entries[(voiceMode.ordinal + 1) % CarVoiceMode.entries.size]
                lifecycleScope.launch { deps.prefs.setCarVoiceMode(next) }
            }
            .build()
        val mic = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_micro))
            .addText(
                carContext.getString(
                    if (micSource == CarMicSource.COCHE) R.string.car_micro_coche else R.string.car_micro_movil,
                ),
            )
            .setOnClickListener {
                val next = if (micSource == CarMicSource.COCHE) CarMicSource.MOVIL else CarMicSource.COCHE
                lifecycleScope.launch { deps.prefs.setCarMicSource(next) }
            }
            .build()
        val skinRow = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_skin))
            .addText(skinLabel(skin))
            .setOnClickListener {
                val all = EngineSkinLayer.AVAILABLE
                val next = all[(all.indexOf(skin).coerceAtLeast(0) + 1) % all.size]
                lifecycleScope.launch { deps.prefs.setMapSkin(next) }
            }
            .build()
        // Skin dinámica (brief §7.2): hora y clima automáticos o fijos, para verlos sin esperar al tiempo real.
        val hourRow = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_hora))
            .addText(carContext.getString(HOURS.firstOrNull { it.first == skinHour }?.second ?: R.string.car_hora_auto))
            .setOnClickListener {
                val i = HOURS.indexOfFirst { it.first == skinHour }.coerceAtLeast(0)
                lifecycleScope.launch { deps.prefs.setSkinHour(HOURS[(i + 1) % HOURS.size].first) }
            }
            .build()
        val weatherRow = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_clima))
            .addText(carContext.getString(WEATHERS.firstOrNull { it.first == skinWeather }?.second ?: R.string.car_clima_auto))
            .setOnClickListener {
                val i = WEATHERS.indexOfFirst { it.first == skinWeather }.coerceAtLeast(0)
                lifecycleScope.launch { deps.prefs.setSkinWeather(WEATHERS[(i + 1) % WEATHERS.size].first) }
            }
            .build()
        val dynamic = skin != EngineSkinLayer.SKIN_NOTHING
        val variantRow = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_ruta))
            .addText(carContext.getString(if (mission) R.string.car_ruta_mision_larga else R.string.car_ruta_destino_larga))
            .setOnClickListener { lifecycleScope.launch { deps.prefs.setSkinRouteMission(!mission) } }
            .build()
        val demoRow = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_demo))
            .addText(carContext.getString(R.string.car_ajuste_demo_texto))
            .setOnClickListener {
                screenManager.pop()
                screenManager.push(com.nothingmaps.feature.auto.demo.CarSkinDemoScreen(carContext, deps, carMap))
            }
            .build()
        val version = Row.Builder()
            .setTitle(carContext.getString(R.string.car_ajuste_version))
            .addText(versionName())
            .apply { if (MirrorEntry.AVAILABLE) setOnClickListener(::onVersionTap) }
            .build()
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_ajustes))
            .setHeaderAction(Action.BACK)
            .setSingleList(ItemList.Builder().addItem(skinRow)
                    .apply { if (dynamic) addItem(demoRow).addItem(variantRow).addItem(hourRow).addItem(weatherRow) }
                    .addItem(voice).apply { if (!dynamic) addItem(mic) }.addItem(version).build())
            .build()
    }

    private fun onVersionTap() {
        val now = System.currentTimeMillis()
        versionTaps = if (now - lastTapMs > TAP_WINDOW_MS) 1 else versionTaps + 1
        lastTapMs = now
        val left = TAPS - versionTaps
        when {
            left <= 0 -> {
                versionTaps = 0
                MirrorEntry.screen(carContext, deps, carMap)?.let(screenManager::push)
            }
            left <= 3 -> CarToast.makeText(
                carContext,
                carContext.resources.getQuantityString(R.plurals.car_toques_faltan, left, left),
                CarToast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun voiceLabel(mode: CarVoiceMode): String = carContext.getString(
        when (mode) {
            CarVoiceMode.TODO -> R.string.car_voz_todo
            CarVoiceMode.SOLO_RADARES -> R.string.car_voz_radares
            CarVoiceMode.SOLO_MANIOBRAS -> R.string.car_voz_maniobras
            CarVoiceMode.PITIDO -> R.string.car_voz_pitido
            CarVoiceMode.NADA -> R.string.car_voz_nada
        },
    )

    private fun skinLabel(id: String): String = carContext.getString(
        when (id) {
            EngineSkinLayer.SKIN_MINIMAP -> R.string.car_skin_minimapa
            EngineSkinLayer.SKIN_BLOCKS -> R.string.car_skin_bloques
            else -> R.string.car_skin_nothing
        },
    )

    private fun versionName(): String = runCatching {
        carContext.packageManager.getPackageInfo(carContext.packageName, 0).versionName
    }.getOrNull() ?: "—"

    companion object {
        private const val TAPS = 7

        /** Horas que se pueden fijar (las de las capturas del brief §10) y su texto. */
        val HOURS = listOf(
            -1f to R.string.car_hora_auto, 7f to R.string.car_hora_amanecer, 12f to R.string.car_hora_dia,
            19.17f to R.string.car_hora_atardecer, 23f to R.string.car_hora_noche,
        )
        val WEATHERS = listOf(
            "auto" to R.string.car_clima_auto, "clear" to R.string.car_clima_despejado, "cloudy" to R.string.car_clima_nublado,
            "rain" to R.string.car_clima_lluvia, "fog" to R.string.car_clima_niebla,
        )
        /** Más de esto entre dos toques y la cuenta vuelve a empezar. */
        private const val TAP_WINDOW_MS = 1_500L
    }
}
