package com.voz.feature.principal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.voz.core.ui.theme.VozTheme

@Composable
fun PrincipalRuta(modifier: Modifier = Modifier, viewModel: PrincipalViewModel = hiltViewModel()) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    PrincipalPantalla(
        estado = estado,
        onTextoCambiado = viewModel::onTextoCambiado,
        onDecir = viewModel::onDecir,
        modifier = modifier,
    )
}

@Composable
fun PrincipalPantalla(
    estado: PrincipalUiState,
    onTextoCambiado: (String) -> Unit,
    onDecir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier) { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = estado.texto,
                onValueChange = onTextoCambiado,
                label = { Text(stringResource(R.string.principal_campo_texto)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onDecir,
                enabled = estado.puedeDecir,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.principal_decir))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PrincipalPantallaPreview() {
    VozTheme {
        PrincipalPantalla(
            estado = PrincipalUiState(texto = "Hola"),
            onTextoCambiado = {},
            onDecir = {},
        )
    }
}
