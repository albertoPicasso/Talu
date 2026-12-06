---
name: voz-capa-presentacion
description: Convenciones de la capa de presentación de Voz (app Android en Kotlin + Jetpack Compose con MVVM): pantallas @Composable, ViewModel, UiState, eventos, efectos de una sola vez, navegación con Navigation 3, ciclo de vida de la escucha y accesibilidad. Úsala SIEMPRE que vayas a crear o tocar una pantalla, un ViewModel, un UiState, un módulo :feature:*, el tema de Material 3 o :core:ui, o cuando Alberto pida «una pantalla», «un botón», «que se vea X», «el ViewModel de…», aunque no diga «presentación».
---

# Capa de presentación de Voz

La presentación es lo único que sabe que existe una pantalla. Muestra el estado y avisa de lo que hace la persona; no decide nada de negocio. Las reglas de qué puede importar y cómo viajan los datos entre capas están en la skill `voz-comunicacion-capas`; esta cubre cómo se escribe el código de dentro.

Los nombres y firmas de los ejemplos son orientativos hasta que exista la spec de diseño; si la spec dice otra cosa, manda la spec.

## Dónde vive

- `:feature:<función>`: una función de la app (`:feature:principal` con los modos simple y conversación en la misma pantalla, `:feature:ajustes`…). Cada uno lleva sus pantallas, sus ViewModels y sus UiState.
- `:core:ui`: el tema (`VozTheme` sobre `MaterialTheme`) y componentes compartidos entre funciones.
- `:app`: la `Activity`, el `NavDisplay` de Navigation 3 y nada de lógica.

Un `:feature` depende sólo de `:core:domain` y `:core:ui`. Nunca de `:core:data`, `:core:audio`, `:core:network` ni de un `:provider:*`: si necesitas algo de ahí, falta un caso de uso.

## Las cuatro piezas de una pantalla

### 1. UiState: la foto de la pantalla

```kotlin
data class PrincipalUiState(
    val texto: String = "",
    val modo: Modo = Modo.Simple,
    val hablando: Boolean = false,
    val escuchando: Boolean = false,
    val sugerencias: List<SugerenciaUi> = emptyList(),
    val aviso: AvisoUi? = null,
)
```

- Una sola `data class` inmutable por pantalla, con valores por defecto para que el estado inicial sea `PrincipalUiState()`.
- Contiene datos ya preparados para pintar: textos formateados, flags, listas recortadas. La pantalla no calcula nada.
- Si un modelo del dominio no encaja tal cual, crea un tipo `XxxUi` en el propio módulo en vez de pasar el modelo del dominio con campos que la pantalla no usa.

### 2. ViewModel: controller y presenter a la vez

```kotlin
@HiltViewModel
class PrincipalViewModel @Inject constructor(
    private val decirTexto: DecirTexto,
    private val pedirSugerencias: PedirSugerencias,
) : ViewModel() {

    private val _estado = MutableStateFlow(PrincipalUiState())
    val estado: StateFlow<PrincipalUiState> = _estado.asStateFlow()

    fun onTextoCambiado(texto: String) = _estado.update { it.copy(texto = texto) }

    fun onDecir() {
        val texto = _estado.value.texto
        viewModelScope.launch {
            _estado.update { it.copy(hablando = true) }
            try {
                decirTexto(texto)
            } catch (e: ErrorProveedor) {
                _estado.update { it.copy(aviso = e.comoAviso()) }
            } finally {
                _estado.update { it.copy(hablando = false) }
            }
        }
    }

    fun onAvisoMostrado() = _estado.update { it.copy(aviso = null) }
}
```

- Un `MutableStateFlow` privado y un `StateFlow` público de sólo lectura. Nada más sale hacia la pantalla.
- Si el estado se deriva de `Flow` que vienen de casos de uso (las frases guardadas, los ajustes), se construye con `combine(...).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrincipalUiState())`, como recomienda Google.
- Sin `Context`, `Activity` ni `Resources` en el ViewModel, y nunca `AndroidViewModel`. Los textos los resuelve la pantalla desde `strings.xml`; el ViewModel pasa identificadores (`AvisoUi.SinRed`), no cadenas.
- Una función pública `onAlgo()` por cada cosa que puede hacer la persona. Así la pantalla sólo tiene que llamar y el test sólo tiene que llamar.
- Sólo llama a casos de uso. Si te ves inyectando un repositorio o un proveedor, el caso de uso que falta se crea en `:core:domain`.
- Hace de presenter: convierte lo que devuelve el caso de uso en `UiState` (formato, recorte, qué aviso toca ante cada error; el texto del aviso sale de `strings.xml` en la pantalla).
- Todo trabajo asíncrono va en `viewModelScope`, que se cancela solo al cerrar la pantalla para siempre.
- Los errores se capturan por tipo (`ErrorProveedor`, errores del dominio). No captures `Exception` ni `Throwable` a secas: te comerías la `CancellationException` y el «Parar» dejaría de cortar.

### 3. Pantalla sin estado

```kotlin
@Composable
fun PrincipalPantalla(
    estado: PrincipalUiState,
    onTextoCambiado: (String) -> Unit,
    onDecir: () -> Unit,
    onSugerenciaTocada: (SugerenciaId) -> Unit,
    onSugerenciaMantenida: (SugerenciaId) -> Unit,
    modifier: Modifier = Modifier,
)
```

- Recibe el estado y lambdas. No conoce el ViewModel, así se puede previsualizar y probar con cualquier estado.
- No guarda estado de negocio con `remember`. Sólo estado puramente visual (si un desplegable está abierto, la posición de scroll).

### 4. Ruta: une ViewModel y pantalla

```kotlin
@Composable
fun PrincipalRuta(viewModel: PrincipalViewModel = hiltViewModel()) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    PrincipalPantalla(
        estado = estado,
        onTextoCambiado = viewModel::onTextoCambiado,
        onDecir = viewModel::onDecir,
        // …
    )
}
```

`collectAsStateWithLifecycle` deja de escuchar el flujo cuando la app pasa a segundo plano. No uses `collectAsState` a secas.

## Efectos de una sola vez

Un aviso, un «vuelve atrás tras guardar», abrir el editor. Decidido: **van en el estado con una marca de consumido**, no en un `Channel` ni en un `SharedFlow`.

- El estado lleva el efecto como campo anulable (`aviso: AvisoUi?`, `navegarAtras: Boolean`).
- La pantalla lo ejecuta en un `LaunchedEffect(estado.aviso)` y llama a `onAvisoMostrado()`.
- El ViewModel lo pone a `null`/`false` en ese `onXMostrado()`.

Así el efecto sobrevive a girar el móvil y no se pierde si llega mientras la pantalla no está escuchando.

## Navegación (Navigation 3)

- Cada destino es una clave `@Serializable` (`data object Principal`, `data class EditarFrase(val id: FraseId)`).
- La pila es una lista que vive en `:app`. Los `:feature` exponen sus rutas y reciben lambdas de navegación (`onAbrirAjustes: () -> Unit`); no tocan la pila directamente.
- Navegar sin lógica previa (pulsar «Ajustes») es una lambda directa desde la pantalla. Navegar después de algo que puede fallar (guardar y volver) es un efecto de una sola vez en el estado.

## Escucha y ciclo de vida

Decidido: la sesión de conversación vive en `PrincipalViewModel` y **sólo se escucha con la pantalla principal visible**. No hay servicio en primer plano.

- La ruta avisa al ViewModel con `LifecycleStartEffect`: `onPantallaVisible()` al empezar y `onPantallaOculta()` al parar. Eso cubre ir a Ajustes, apagar la pantalla y cambiar de app.
- Mientras `estado.escuchando` sea `true`, la pantalla se mantiene encendida (`LocalView.current.keepScreenOn = estado.escuchando` dentro de un `DisposableEffect`). Equivale a `FLAG_KEEP_SCREEN_ON`.
- La exclusión de la propia voz (semidúplex) no se resuelve aquí: la hace el caso de uso con `pausar`/`reanudar` del `SttProvider`.

## Aspecto y accesibilidad

- Material 3 tal cual. Sólo los colores son propios (`ColorScheme` en `:core:ui`); tipografía y formas, las de Material. Sin color dinámico ni Material 3 Expressive.
- Colores, tipografías y espaciados siempre desde `MaterialTheme`, nunca valores sueltos en una pantalla.
- Objetivos táctiles de al menos 48 dp y textos que crecen con el tamaño de letra del sistema (`sp`, nunca tamaños fijos en `dp` para texto).
- Toda imagen o icono con significado lleva `contentDescription`.
- Tocar = decir, mantener = llevar al editor. El tiempo de pulsación larga es el del sistema: usa `combinedClickable` sin cambiar `ViewConfiguration`. Los complementos (acción «Editar» para TalkBack, antirrebote, vibración) están sin decidir: pregunta antes de añadirlos.
- Textos en `strings.xml`, sólo castellano.

## Pruebas

- **ViewModel**: JUnit 4 + `kotlinx-coroutines-test` + Turbine, con una regla que sustituye `Dispatchers.Main`. Usa los casos de uso reales con puertos falsos (fakes) por debajo; MockK sólo cuando un fake no compense.
- **Pantalla**: Compose UI tests sobre `XxxPantalla` con estados fijos. Busca nodos por semántica (texto, `contentDescription`), que es lo mismo que usa TalkBack.
- Prueba los comportamientos que importan a la persona: tocar dice, mantener edita, las sugerencias no se mueven bajo el dedo, «Parar» corta.

## Antes de dar por buena una pantalla

- [ ] La pantalla recibe estado y lambdas; la ruta es la única que ve el ViewModel.
- [ ] El ViewModel sólo inyecta casos de uso.
- [ ] No hay `catch (e: Exception)` ni `Throwable` en el ViewModel.
- [ ] Los efectos de una vez están en el estado con su `onXMostrado()`.
- [ ] Nada de `android.*` de datos, red o audio importado en el `:feature`.
- [ ] Hay test del ViewModel con Turbine.
