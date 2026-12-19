package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.RouteSelection
import com.nothingmaps.core.model.RouteSelectionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ruta elegida en el planificador para Pasos (9.7) e Iniciar; en memoria, caduca al matar el proceso. */
@Singleton
class InMemoryRouteSelectionStore @Inject constructor() : RouteSelectionStore {
    private val _selection = MutableStateFlow<RouteSelection?>(null)
    override val selection: StateFlow<RouteSelection?> = _selection.asStateFlow()

    override fun set(selection: RouteSelection) {
        _selection.value = selection
    }
}
