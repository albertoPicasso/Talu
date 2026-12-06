package com.voz.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.voz.feature.principal.PrincipalRuta

@Composable
fun VozNavegacion(modifier: Modifier = Modifier) {
    val pila = rememberNavBackStack(RutaPrincipal)
    NavDisplay(
        backStack = pila,
        onBack = { pila.removeLastOrNull() },
        modifier = modifier,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<RutaPrincipal> { PrincipalRuta() }
        },
    )
}
