package com.voz.feature.principal

data class PrincipalUiState(val texto: String = "") {
    val puedeDecir: Boolean get() = texto.isNotBlank()
}
