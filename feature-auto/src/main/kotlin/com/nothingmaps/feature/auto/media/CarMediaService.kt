package com.nothingmaps.feature.auto.media

import android.media.MediaDescription
import android.media.browse.MediaBrowser
import android.os.Bundle
import android.service.media.MediaBrowserService

/**
 * Llave de entrada al menú de Android Auto (17-oct) — NO es una función del producto.
 *
 * Android Auto clasifica cada paquete por lo que declara y le aplica reglas distintas: a las apps de multimedia
 * sí las cubre «orígenes desconocidos», a las de plantilla (Car App Library) no. Medido en el Phone (2):
 * declarar solo `<uses name="media"/>` en `automotive_app_desc.xml` NO basta — hace falta además este
 * `MediaBrowserService`. Con él, Nothing Maps aparece en «Personalizar menú de apps»; sin él, desaparece.
 *
 * Contrapartida conocida: la entrada que Android Auto pone en el menú es entonces la de MULTIMEDIA, así que
 * tocarla abre el navegador de medios y no las plantillas de navegación. Por eso el árbol no se deja vacío:
 * una raíz sin hijos dejaba al host dando vueltas para siempre (spinner eterno, visto el 17-oct). Devolvemos
 * un único elemento no reproducible que explica qué pasa, para que al menos no parezca que la app está rota.
 *
 * Si algún día la app se instala desde Play (Internal App Sharing), esto sobra: BORRAR este fichero, su
 * `<service>` del manifiesto y el `<uses name="media"/>`.
 */
class CarMediaService : MediaBrowserService() {

    private var session: android.media.session.MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // Sin un MediaSession con su token, el cliente de multimedia de Android Auto no termina de conectar y se
        // queda con la rueda de carga. La sesión no reproduce nada: «reproducir» significa «abre el mapa».
        session = android.media.session.MediaSession(this, "NothingMapsLlave").also { s ->
            s.setPlaybackState(
                android.media.session.PlaybackState.Builder()
                    .setState(android.media.session.PlaybackState.STATE_STOPPED, 0L, 0f)
                    .setActions(android.media.session.PlaybackState.ACTION_PLAY or android.media.session.PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                    .build(),
            )
            s.setCallback(object : android.media.session.MediaSession.Callback() {
                override fun onPlay() = openMap("reproducir")
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = openMap("elemento $mediaId")
            })
            s.isActive = true
            sessionToken = s.sessionToken
        }
        com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: servicio creado")
    }

    override fun onDestroy() {
        session?.release()
        session = null
        com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: servicio destruido")
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: onGetRoot de $clientPackageName")
        return BrowserRoot(ROOT_ID, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: onLoadChildren($parentId)")
        if (parentId != ROOT_ID) {
            result.sendResult(mutableListOf())
            return
        }
        // Visto en un coche real (24-nov): el coche SÍ arranca la app como navegador cuando es la última que se usó, pero al
        // tocar su icono la abre por esta cara de «app de música». Si la sesión de navegación está viva, se le pide
        // que pase a primer plano: el icono acaba abriendo el mapa.
        openMap("lista abierta")
        val description = MediaDescription.Builder()
            .setMediaId(INFO_ID)
            .setTitle(getString(com.nothingmaps.feature.auto.R.string.car_media_titulo))
            .setSubtitle(getString(com.nothingmaps.feature.auto.R.string.car_media_subtitulo))
            .build()
        // Un elemento que se puede «reproducir»: tocarlo vuelve a intentar abrir el mapa.
        result.sendResult(mutableListOf(MediaBrowser.MediaItem(description, MediaBrowser.MediaItem.FLAG_PLAYABLE)))
    }

    /** Pide a la sesión de navegación viva que ocupe la pantalla del coche. */
    private fun openMap(why: String) {
        val car = com.nothingmaps.feature.auto.CarSessionHolder.carContext
        if (car == null) {
            com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: abrir mapa ($why) → no hay sesión de navegación viva")
            return
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setComponent(android.content.ComponentName(this, com.nothingmaps.feature.auto.NothingCarAppService::class.java))
        runCatching { car.startCarApp(intent) }
            .onSuccess { com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: abrir mapa ($why) → pedido al coche") }
            .onFailure { com.nothingmaps.feature.auto.CarDiag.log(this, "multimedia: abrir mapa ($why) → FALLO: $it") }
    }

    private companion object {
        const val ROOT_ID = "nothing_maps_root"
        const val INFO_ID = "nothing_maps_info"
    }
}
