package com.voz.feature.principal

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@HiltViewModel
class PrincipalViewModel @Inject constructor() : ViewModel() {

    private val _estado = MutableStateFlow(PrincipalUiState())
    val estado: StateFlow<PrincipalUiState> = _estado.asStateFlow()

    fun onTextoCambiado(texto: String) = _estado.update { it.copy(texto = texto) }

    // Pendiente: llamará al caso de uso DecirTexto.
    fun onDecir() = Unit
}
