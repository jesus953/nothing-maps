package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SpecialPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SaveToast {
    data class GuardadoEn(val listName: String) : SaveToast
    data object Quitado : SaveToast
}

data class SaveTargets(
    val place: Place,
    val lists: List<SavedList>,
    val checked: Set<Long>,
    val home: Boolean,
    val work: Boolean,
)

/**
 * Hoja «Guardar en» compartida por la ficha de lugar, el planificador y Guardados (§2.4): la estrella alterna
 * Favoritos con un toque ([quickToggle]); «CAMBIAR» abre la hoja completa ([open]) con las listas, Casa y Trabajo.
 */
class SaveToListController(
    private val repo: SavedPlacesRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SaveTargets?>(null)
    val state: StateFlow<SaveTargets?> = _state.asStateFlow()

    private val _toast = MutableSharedFlow<SaveToast>(extraBufferCapacity = 1)
    val toast: SharedFlow<SaveToast> = _toast.asSharedFlow()

    fun quickToggle(place: Place) {
        scope.launch {
            val saved = repo.toggleSaved(place)
            _toast.emit(if (saved) SaveToast.GuardadoEn(tr("Favoritos", "Favorites", "Favoritos")) else SaveToast.Quitado)
        }
    }

    fun open(place: Place) {
        scope.launch {
            val existing = repo.match(place)
            val lists = repo.lists().first()
            _state.value = SaveTargets(
                place = existing?.place ?: place,
                lists = lists,
                checked = existing?.listIds ?: emptySet(),
                home = existing?.special == SpecialPlace.CASA,
                work = existing?.special == SpecialPlace.TRABAJO,
            )
        }
    }

    fun toggleList(id: Long) {
        _state.update { current -> current?.let { it.copy(checked = if (id in it.checked) it.checked - id else it.checked + id) } }
    }

    fun toggleSpecial(kind: SpecialPlace) {
        _state.update { current ->
            current?.let {
                when (kind) {
                    SpecialPlace.CASA -> it.copy(home = !it.home)
                    SpecialPlace.TRABAJO -> it.copy(work = !it.work)
                }
            }
        }
    }

    fun newList(name: String) {
        scope.launch {
            val id = repo.createList(name)
            _state.update { current ->
                current?.let {
                    it.copy(lists = it.lists + SavedList(id, name, SavedListKind.PROPIA, 0, it.lists.size), checked = it.checked + id)
                }
            }
        }
    }

    fun confirm() {
        val targets = _state.value ?: return
        scope.launch {
            repo.setMembership(targets.place, targets.checked)
            applySpecial(SpecialPlace.CASA, targets.home, targets.place)
            applySpecial(SpecialPlace.TRABAJO, targets.work, targets.place)
            _toast.emit(SaveToast.GuardadoEn(primaryListName(targets)))
            _state.value = null
        }
    }

    fun dismiss() {
        _state.value = null
    }

    private suspend fun applySpecial(kind: SpecialPlace, wanted: Boolean, place: Place) {
        val current = repo.special().first()[kind]
        if (wanted) {
            if (current?.place?.id != place.id) repo.setSpecial(kind, place)
        } else if (current?.place?.id == place.id) {
            repo.setSpecial(kind, null)
        }
    }

    private fun primaryListName(targets: SaveTargets): String = when {
        targets.home -> tr("Casa", "Home", "Casa")
        targets.work -> tr("Trabajo", "Work", "Trabalho")
        else -> targets.lists.firstOrNull { it.id in targets.checked }?.name
            ?: tr("Guardados", "Saved", "Salvos", ptPt = "Guardados")
    }
}
