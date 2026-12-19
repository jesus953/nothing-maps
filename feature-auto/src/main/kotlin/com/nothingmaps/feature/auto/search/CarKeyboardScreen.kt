package com.nothingmaps.feature.auto.search

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import com.nothingmaps.feature.auto.R

/**
 * El teclado de Android Auto para Buscar: es lo único del coche que no podemos pintar nosotros (solo el host escribe).
 * Sin lista propia: al pulsar Intro devuelve el texto a [onDone] y se cierra; los resultados salen en nuestra tarjeta
 * de [CarSearchScreen].
 */
class CarKeyboardScreen(
    carContext: CarContext,
    private val initialText: String,
    private val onDone: (String) -> Unit,
) : Screen(carContext) {

    override fun onGetTemplate(): Template =
        SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = Unit

            override fun onSearchSubmitted(searchText: String) {
                onDone(searchText)
                screenManager.pop()
            }
        })
            .setSearchHint(carContext.getString(R.string.car_buscar_hint))
            .setInitialSearchText(initialText)
            .setShowKeyboardByDefault(true)
            .setHeaderAction(Action.BACK)
            .setItemList(ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_teclado_intro)).build())
            .build()
}
