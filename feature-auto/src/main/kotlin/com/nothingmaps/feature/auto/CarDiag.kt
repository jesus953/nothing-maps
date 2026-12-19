package com.nothingmaps.feature.auto

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnóstico de por qué la app NO sale en el menú de aplicaciones de Android Auto en el coche real
 * (en el DHU sí sale). Escribe en logcat (etiqueta [TAG]) **y** en un fichero, porque en el coche no hay
 * ADB: el viaje se lee después con
 *
 * ```
 * adb pull /sdcard/Android/data/com.nothingmaps.app/files/diagnostico/coche.txt
 * ```
 *
 * El APK que se instala es *release* (no depurable), así que `run-as` no vale y el fichero tiene que ir
 * al directorio externo de la app, que ADB sí puede leer.
 *
 * Qué contesta cada cosa:
 * - **No aparece ninguna línea del viaje** → el host de Android Auto ni siquiera se ha enlazado con el
 *   servicio: la app está filtrada antes de arrancar (lista del lanzador, orígenes desconocidos, nivel de
 *   API del coche…). El problema NO está en nuestro código.
 * - `servicio creado` pero no `sesión creada` → el host se enlazó y lo rechazó [HostValidator]
 *   (en release solo se admiten los hosts de la lista oficial).
 * - `sesión creada` → el coche abrió la app de verdad; entonces lo que falla es solo que no esté marcada
 *   en «Personalizar el lanzador» de Android Auto.
 */
object CarDiag {

    const val TAG = "NothingCarDiag"

    private const val DIR = "diagnostico"
    private const val FILE = "coche.txt"
    private const val MAX_BYTES = 512L * 1024
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)

    /** Apunta una línea con la hora, en logcat y en el fichero. */
    fun log(context: Context, message: String) {
        Log.i(TAG, message)
        append(context, "${stamp.format(Date())}  $message")
    }

    /**
     * Vuelca de una vez todo lo que decide si Android Auto lista la app: de dónde viene instalada, qué
     * declara el manifiesto ya fusionado dentro del APK y qué versión del host hay en el móvil.
     * Se escribe al abrir la app (`NothingMapsApp`) y al crear el servicio del coche.
     *
     * El dato que más importa es `iniciador`: Android Auto exige que las apps hechas con la Car App
     * Library vengan de un origen de confianza (Play), y `adb install -i com.android.vending` solo
     * falsea «instalador». Con Internal App Sharing, `iniciador` pasa a ser `com.android.vending`.
     */
    fun snapshot(context: Context) {
        val pm = context.packageManager
        val pkg = context.packageName
        log(context, "────────── diagnóstico de Android Auto ──────────")
        log(context, "móvil: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")

        // 1. De dónde viene instalada la app. Android Auto esconde del lanzador las apps que no vienen de
        //    Play salvo que «Orígenes desconocidos» esté activado en sus ajustes de desarrollador.
        //    `adb install -i com.android.vending` solo cambia «instalador»; «iniciador» delata el apaño.
        runCatching {
            @Suppress("DEPRECATION")
            val installer = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
            else pm.getInstallerPackageName(pkg)
            val initiating = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).initiatingPackageName else null
            log(context, "instalación: instalador=$installer iniciador=$initiating")
        }.onFailure { log(context, "instalación: no se ha podido leer ($it)") }

        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        log(context, "APK: versión=${versionName(pm, pkg)} depurable=$debuggable")

        // 2. Lo que declara el manifiesto fusionado DENTRO del APK instalado (no el del repo).
        runCatching {
            val appInfo = pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
            val meta = appInfo.metaData
            log(context, "manifiesto: minCarApiLevel=${meta?.get("androidx.car.app.minCarApiLevel")}")
            log(context, "manifiesto: automotive_app_desc=${meta?.getInt("com.google.android.gms.car.application", 0) != 0}")
        }.onFailure { log(context, "manifiesto: no se ha podido leer ($it)") }

        runCatching {
            val component = ComponentName(pkg, NothingCarAppService::class.java.name)
            val enabled = pm.getComponentEnabledSetting(component)
            val exported = pm.getServiceInfo(component, 0).exported
            log(context, "servicio: habilitado=$enabled (0=por defecto, 1=sí, 2=no) exportado=$exported")
        }.onFailure { log(context, "servicio: no se ha podido leer ($it)") }

        runCatching {
            val media = ComponentName(pkg, com.nothingmaps.feature.auto.media.CarMediaService::class.java.name)
            val state = pm.getComponentEnabledSetting(media)
            log(context, "llave multimedia: ${if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) "APAGADA" else "encendida"}")
        }.onFailure { log(context, "llave multimedia: no se ha podido leer ($it)") }

        // 3. ¿Resuelve el filtro que usa el lanzador del coche para listar apps de navegación?
        runCatching {
            val intent = Intent(CAR_APP_SERVICE).addCategory(CATEGORY_NAVIGATION).setPackage(pkg)
            val matches = pm.queryIntentServices(intent, 0).map { it.serviceInfo.name }
            log(context, "filtro CarAppService+NAVIGATION resuelve a: $matches")
        }.onFailure { log(context, "filtro: no se ha podido consultar ($it)") }

        // 4. Versión del host. Es el mismo en el DHU y en el coche, así que si aquí sale uno solo, la
        //    diferencia DHU/coche no es de versión sino de ajustes (lanzador / orígenes desconocidos).
        listOf(HOST_PHONE, HOST_AUTOMOTIVE).forEach { host ->
            val version = versionName(pm, host)
            log(context, "host $host: ${version ?: "no instalado"}")
        }
        log(context, "─────────────────────────────────────────────────")
    }

    private fun versionName(pm: PackageManager, pkg: String): String? = runCatching {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(pkg, 0).versionName
    }.getOrNull()

    private fun append(context: Context, line: String) {
        runCatching {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, DIR).apply { mkdirs() }
            val file = File(dir, FILE)
            if (file.length() > MAX_BYTES) file.delete()
            file.appendText(line + "\n")
        }.onFailure { Log.w(TAG, "no se ha podido escribir el diagnóstico: $it") }
    }

    const val CAR_APP_SERVICE = "androidx.car.app.CarAppService"
    const val CATEGORY_NAVIGATION = "androidx.car.app.category.NAVIGATION"
    private const val HOST_PHONE = "com.google.android.projection.gearhead"
    private const val HOST_AUTOMOTIVE = "com.google.android.apps.automotive.templates.host"
}
