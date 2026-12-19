package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

enum class Units { KM, MI }

/** Rol de una fuente elegida por el usuario en Ajustes §9.9 (cambio del cliente 2026-09-27 §3, G.17): `UI` = texto
 *  de interfaz (sustituye a Space Grotesk), `MONO` = datos en mayúsculas (sustituye a Space Mono), `DOT` = matriz
 *  de puntos (sustituye a Doto). Las etiquetas del mapa no cambian (glifos SDF precompilados). */
enum class FontRole { UI, MONO, DOT }

interface AppPreferences {
    val routeOptions: Flow<RouteOptions>
    val units: Flow<Units>
    val houseNumbers: Flow<Boolean>
    /** Ajuste F8a (respuesta del cliente, D-46): activado → tocar un POI o un resultado de Buscar abre la hoja del
     *  lugar (estrella + «Cómo llegar»); desactivado → directo al planificador. Por defecto ACTIVADO. Aparece en
     *  Ajustes §9.9; `:app` lo persiste con DataStore Preferences (T8.4). */
    val openPlaceSheet: Flow<Boolean>
    suspend fun setOpenPlaceSheet(enabled: Boolean)

    /** Ajuste «Mostrar negocios en el mapa» (decisión del cliente): desactivado oculta SOLO los negocios (tiendas,
     *  bares, restaurantes, cafés, bancos, hoteles, servicios…); los emblemáticos (iglesias, castillos, museos,
     *  miradores, monumentos, playas, parques…) y los guardados del usuario siguen visibles. Por defecto ACTIVADO.
     *  Los valores por defecto de la interfaz (siempre activado, sin persistir) evitan romper a quien solo la
     *  implementa para tests; `:app` lo persiste con DataStore. */
    val showBusinesses: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setShowBusinesses(enabled: Boolean) {}

    /** Ajuste «Radares en el mapa» (decisión del cliente, F10): al navegar en coche los radares se ven y avisan
     *  siempre; en Explorar solo si este ajuste está activado. Por defecto DESACTIVADO. */
    val showRadars: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setShowRadars(enabled: Boolean) {}

    /** «Indicaciones por voz» (F10): giros, rotondas y llegada con la voz de Hera. Por defecto ACTIVADO. */
    val voiceGuidance: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setVoiceGuidance(enabled: Boolean) {}

    /** «Frases y avisos de Hera» (F10): «Vamos para allá», avisos de radar y respuestas de la búsqueda por voz.
     *  Por defecto ACTIVADO. */
    val heraPhrases: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setHeraPhrases(enabled: Boolean) {}

    /** Ajustes → Android Auto → «Voz en el coche»: qué dice Hera con el coche conectado. Por defecto [CarVoiceMode.TODO]. */
    val carVoiceMode: Flow<CarVoiceMode> get() = kotlinx.coroutines.flow.flowOf(CarVoiceMode.TODO)
    suspend fun setCarVoiceMode(mode: CarVoiceMode) {}

    /**
     * Skin del mapa (brief de skins §3): "nothing" (por defecto, MapLibre), "minimap" o "blocks" (motor propio).
     */
    val mapSkin: Flow<String> get() = kotlinx.coroutines.flow.flowOf("nothing")
    suspend fun setMapSkin(id: String) {}

    /** Variante de la ruta de la skin Minimapa: true = «Misión» (rosa), false = «Destino» (azul). */
    val skinRouteMission: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setSkinRouteMission(mission: Boolean) {}

    /** Hora fija de las skins dinámicas, 0..24; negativo = automática (la del sol de verdad). */
    val skinHour: Flow<Float> get() = kotlinx.coroutines.flow.flowOf(-1f)
    suspend fun setSkinHour(hour: Float) {}

    /** Clima fijo de las skins dinámicas: "auto", "clear", "cloudy", "rain", "fog", "snow" o "storm". */
    val skinWeather: Flow<String> get() = kotlinx.coroutines.flow.flowOf("auto")
    suspend fun setSkinWeather(weather: String) {}

    /** Ajustes del coche → «Micrófono»: con qué micro escucha la voz del coche. Por defecto [CarMicSource.COCHE]. */
    val carMicSource: Flow<CarMicSource> get() = kotlinx.coroutines.flow.flowOf(CarMicSource.COCHE)
    suspend fun setCarMicSource(source: CarMicSource) {}

    /** «Ir directo al buscar por voz» (F10): tras buscar por voz se marca la opción más indicada y, a los 10 s,
     *  se empieza a navegar a ella sola. Por defecto ACTIVADO. */
    val voiceAutoGo: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(true)
    suspend fun setVoiceAutoGo(enabled: Boolean) {}

    /** «Reconocer la voz con Google» (F10): por defecto DESACTIVADO = reconocedor del propio móvil, sin datos;
     *  activado, el de Google por red (más preciso con nombres de sitios). */
    val voiceOnline: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setVoiceOnline(enabled: Boolean) {}

    /** Ajustes → Estilo: «Nothing» (rojo) o «Essential» (todo lo rojo en #FCC700). Por defecto Nothing. */
    val essentialStyle: Flow<Boolean> get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun setEssentialStyle(enabled: Boolean) {}

    /** Ruta absoluta en `filesDir/fonts/` del fichero que el usuario eligió para [role] (§9.9, G.17); `null` =
     *  fuente de fábrica, también si la ruta guardada apunta a un fichero que ya no existe. [UserFontsRepository]
     *  es quien copia y valida el fichero antes de llamar a [setFontPath]; esta interfaz solo persiste la ruta ya
     *  validada, con DataStore Preferences en `:app` (T8.4). */
    fun fontPath(role: FontRole): Flow<String?>
    suspend fun setFontPath(role: FontRole, path: String?)
}
