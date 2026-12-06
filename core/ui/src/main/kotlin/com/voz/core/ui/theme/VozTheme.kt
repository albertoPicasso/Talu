package com.voz.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ESQUEMA_CLARO = lightColorScheme(
    primary = PRIMARIO_CLARO,
    secondary = SECUNDARIO_CLARO,
)

private val ESQUEMA_OSCURO = darkColorScheme(
    primary = PRIMARIO_OSCURO,
    secondary = SECUNDARIO_OSCURO,
)

@Composable
fun VozTheme(oscuro: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (oscuro) ESQUEMA_OSCURO else ESQUEMA_CLARO,
        content = content,
    )
}
