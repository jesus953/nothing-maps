package com.nothingmaps.core.domain.saved

/**
 * Píldora seleccionada en Guardados (brief §9.8, F8a): una lista propia (o Favoritos/Quiero ir, por
 * [com.nothingmaps.core.model.SavedListIds]), «Rutas» (rutas guardadas + historial, D-47) o «Marcadores» (los
 * propios de D-45; nombre pedido por el cliente el 2026-09-26, antes «Etiquetas»). Vive en `core-model` (y no en
 * `:feature-saved`) para que `core-ui/model/SavedUi.kt` (G.5) pueda referenciarla desde `SavedTabUi` sin invertir
 * la dependencia de módulos.
 */
sealed interface SavedTab {
    data class Lista(val id: Long) : SavedTab
    data object Rutas : SavedTab
    data object Marcadores : SavedTab
}
