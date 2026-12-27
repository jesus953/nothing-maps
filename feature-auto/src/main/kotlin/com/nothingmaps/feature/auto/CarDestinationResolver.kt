package com.nothingmaps.feature.auto

import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.feature.auto.voice.CarVoicePick
import com.nothingmaps.feature.auto.voice.CarVoiceQuery
import com.nothingmaps.feature.auto.voice.CarVoiceResultRow
import com.nothingmaps.feature.auto.voice.CarVoiceVocabulary
import kotlinx.coroutines.flow.first
import java.text.Normalizer

/**
 * El sitio al que llevar con un texto del Asistente («navega a Toledo / a casa / a la gasolinera más cercana con Nothing
 * Maps»): Casa y Trabajo de los guardados; si no, la misma búsqueda que la voz del coche (categoría por cercanía o
 * texto) y la fila más indicada ([CarVoicePick]). null si no hay nada (o no hay red).
 */
class CarDestinationResolver(
    private val geocoder: GeocoderRepository,
    private val location: LocationProvider,
    private val savedPlaces: SavedPlacesRepository?,
) {
    suspend fun resolve(text: String): Place? {
        special(savedPlaces, text)?.let { return it }
        val query = CarVoiceQuery.parse(text)
        val near = runCatching { location.lastKnown()?.position }.getOrNull()
        val byCategory = query.category != null && near != null
        val results = (
            if (byCategory) {
                geocoder.searchCategory(query.category!!, near!!, limit = LIMIT)
            } else {
                geocoder.search(query.text, near, limit = LIMIT)
            }
            ).getOrNull().orEmpty()
        if (results.isEmpty()) return null
        val rows = results.map {
            CarVoiceResultRow(
                placeId = it.place.id,
                title = it.place.name,
                categoryLabel = it.place.categoryLabel,
                locality = it.place.locality,
                position = it.place.position,
                distanceM = it.distanceM,
            )
        }
        val best = CarVoicePick.bestIndex(query.text, rows, byDistance = byCategory) ?: return null
        return results[best].place
    }

    companion object {
        private const val LIMIT = 6
        private val HOME = Regex("^(a |hasta )?(mi )?casa$")
        private val WORK = Regex("^(al |a mi |hasta el |el )?trabajo$")

        /**
         * Casa o Trabajo de los guardados si [text] es «casa» / «trabajo», con o sin «llévame a», «mi», «al»… (la
         * voz del coche lo buscaba en Photon como texto: «llévame a casa» → «Sin resultados», coche real 8-oct).
         */
        suspend fun special(savedPlaces: SavedPlacesRepository?, text: String): Place? {
            val candidates = listOf(fold(text), fold(CarVoiceQuery.parse(text).text))
            // En inglés o portugués valen también «take me home», «o meu trabalho»… (en español, solo las expresiones).
            val homeExtra = CarVoiceVocabulary.homeExtra()
            val workExtra = CarVoiceVocabulary.workExtra()
            val special = when {
                candidates.any { it.matches(HOME) || it in homeExtra } -> SpecialPlace.CASA
                candidates.any { it.matches(WORK) || it in workExtra } -> SpecialPlace.TRABAJO
                else -> return null
            }
            return runCatching { savedPlaces?.special()?.first()?.get(special)?.place }.getOrNull()
        }

        private fun fold(text: String): String =
            Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    }
}
