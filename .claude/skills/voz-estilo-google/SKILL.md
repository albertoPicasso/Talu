---
name: voz-estilo-google
description: Guías de estilo de Google aplicadas a Voz (app Android en Kotlin + Compose) - guía de estilo de Kotlin para Android, guías de API de Jetpack Compose, buenas prácticas de corrutinas y recomendaciones de arquitectura, con lo que Voz adopta, adapta o deja fuera y cómo lo vigilan Spotless, ktlint, detekt y Lint. Úsala SIEMPRE que vayas a escribir, formatear, nombrar o revisar código Kotlin de Voz, configurar .editorconfig, ktlint o detekt, o cuando Alberto pregunte «cómo se llama esto», «cómo se formatea», «qué dice Google de…», aunque no diga «estilo».
---

# Estilo de código de Voz (guías de Google)

Voz sigue las guías oficiales de Google. Esta skill las resume en castellano y dice qué se adapta. Las fuentes, por si hay que consultar un detalle:

- Guía de estilo de Kotlin para Android: https://developer.android.com/kotlin/style-guide
- Guías de API de Compose: https://android.googlesource.com/platform/frameworks/support/+/androidx-main/compose/docs/compose-api-guidelines.md y la de componentes, `compose-component-api-guidelines.md` en la misma carpeta
- Buenas prácticas de corrutinas: https://developer.android.com/kotlin/coroutines/coroutines-best-practices
- Recomendaciones de arquitectura: https://developer.android.com/topic/architecture/recommendations

Lo que es formato lo aplica Spotless con ktlint; no lo corrijas a mano si la herramienta lo puede hacer. Lo que es nombrar y diseñar sí depende de quien escribe el código.

## Herramientas (decidido)

- **Spotless + ktlint** con `ktlint_code_style = android_studio` y `max_line_length = 100` en `.editorconfig`. `./gradlew spotlessApply` antes de dar algo por terminado.
- **detekt** para olores de código (funciones largas, complejidad, `catch` genéricos).
- **Android Lint** con los avisos de accesibilidad y de Compose activados.
- No hay CI: se ejecutan en local.

## Formato (guía de Kotlin para Android)

- UTF-8; sólo espacios, nunca tabuladores; **4 espacios** por nivel.
- **100 columnas**. Se salvan las líneas de `package` e `import` y las que no se pueden partir (una URL larga).
- Al partir una línea: por el nivel sintáctico más alto; después de un operador; **antes** de `.`, `?.` y `::`; el nombre de la función pegado a su `(`; la coma pegada a lo anterior; `->` pegado a la lista de parámetros.
- Firma que no cabe: un parámetro por línea con +4 y el `)` con el tipo de retorno en su propia línea.
- Llaves estilo K&R. Obligatorias en `if`, `for`, `when`, `do` y `while`, salvo un `if` o una rama de `when` que quepan enteros en una línea (`if (texto.isEmpty()) return`).
- Una sentencia por línea, sin `;`.
- Imports en una sola lista ordenada; **prohibidos los imports con `*`**.
- Orden del archivo: licencia (si hay), anotaciones `@file:`, `package`, imports, declaraciones; una línea en blanco entre cada bloque.
- Un archivo por tema: una clase pública, o extensiones de la misma operación. Las declaraciones siguen un orden lógico que se pueda explicar, no «lo nuevo al final».
- Cuerpo de expresión (`fun nombre() = …`) cuando la función es una sola expresión. Tipos implícitos cuando son evidentes.
- Anotaciones en su propia línea encima de lo anotado, salvo una sola sin argumentos (`@Test fun …`).
- Una línea en blanco entre miembros de una clase.

## Nombres

### Reglas generales (guía de Kotlin)

- **Sólo ASCII** en identificadores. En Voz los nombres van en castellano sin tildes ni eñes: `Conversacion`, `anio`, `Cancion`. Los textos que ve la persona sí llevan tildes, en `strings.xml`.
- Paquetes en minúsculas sin guiones bajos.
- Tipos en `PascalCase`, sustantivos. Funciones en `camelCase`, verbos. Propiedades en `camelCase`, sustantivos.
- Constantes (`const val` o `val` profundamente inmutable en un `object` o a nivel de archivo) en `UPPER_SNAKE_CASE`. Las guías de Compose permiten `PascalCase` en apps; en Voz se usa `UPPER_SNAKE_CASE` para tener un solo criterio.
- Propiedad de respaldo con `_` delante: `_estado` respalda a `estado`. Ningún otro prefijo ni sufijo (`mNombre`, `sNombre`, no).
- Siglas como palabras: `TtsProvider`, `SttProvider`, `LlmProvider`, `idVoz`, no `TTSProvider`.
- Tests: `<Clase>Test`. Nombres de test con guiones bajos para separar partes (`decir_sinRed_usaRespaldo`) y **sin espacios ni comillas invertidas**, que Android no admite en tests instrumentados.

### Composables (guías de Compose)

- Un `@Composable` que devuelve `Unit` va en `PascalCase` y es un **sustantivo**: `PrincipalPantalla`, `TarjetaSugerencia`. Nunca un verbo (`MostrarSugerencia`, no).
- Un `@Composable` que devuelve un valor va en `camelCase`: `colorDeAviso()`.
- Si su función es crear y recordar un objeto, empieza por `remember`: `rememberEstadoEditor()`.
- Un composable **o pinta o devuelve un valor**, nunca las dos cosas.
- Los `CompositionLocal` se llaman `LocalAlgo`, nunca `AlgoCompositionLocal`.
- Callbacks: `onAlgo` (`onDecir`, `onSugerenciaMantenida`).

### Clases de las capas (recomendaciones de arquitectura)

- La implementación de una interfaz se nombra por **cómo** funciona: `RoomFrasesRepository`, `DataStoreAjustesRepository`, `TinkCredencialesRepository`, `ElevenLabsTts`. Si no hay nada que la distinga, prefijo `Default`.
- Los fakes de test llevan prefijo `Fake`: `FakeFrasesRepository`, `FakeTtsProvider`.
- Google propone `getXxxStream()` para funciones que devuelven un `Flow`. Es opcional y en Voz se usa `observarXxx()` (`observarFrases()`), que se lee mejor en castellano. Lo que sí se mantiene: verbo para funciones, sustantivo para propiedades.

## Compose (guías de API)

- **Orden de parámetros**: obligatorios, después `modifier: Modifier = Modifier` como **primer** opcional, después el resto de opcionales y al final, si hay, el contenido `@Composable` (llamado `content`) como lambda final. Un `onClick` no va como lambda final.
- **Un solo `modifier`** por composable, aplicado una vez al elemento raíz y el primero de la cadena. Se pueden encadenar otros después, nunca antes. Sin estilos (padding) en su valor por defecto. Nada de `filaModifier` o `iconoModifier`: para eso, ranuras (slots).
- **Sin estado propio y controlado desde fuera**: recibe valores y callbacks. El estado lo tiene quien llama.
- Estado y eventos separados: el estado se puede saltar valores intermedios, los eventos no.
- No pases `MutableState<T>` ni `State<T>` como parámetro. Pasa `T` y un callback, o `() -> T` si la lectura debe retrasarse.
- `null` sólo significa «no hay» (un `contentDescription = null` es un icono decorativo), nunca «usa el valor por defecto».
- Prefiere ranuras (`content: @Composable () -> Unit`) a parámetros `String` o `Painter` cuando el contenido puede variar.
- Accesibilidad: usa los bloques de `foundation` (`clickable`, `Image`), que ya traen semántica. Si construyes con `Layout` o `pointerInput`, la semántica la pones tú.
- Previews: cada pantalla y componente se ve en su estado inicial en un `@Preview`, sin `LaunchedEffect` ni carga asíncrona para llegar a él.
- Lo que es de una librería (compatibilidad binaria, deprecar con `HIDDEN`, anotar `@Stable` en APIs publicadas) no aplica a Voz.

## Corrutinas

- **Dispatchers inyectados**, nunca `Dispatchers.IO` o `Default` escritos a mano en `withContext`. Se sustituyen en los tests.
- **Seguro para el hilo principal**: quien hace trabajo bloqueante cambia de hilo por dentro. Quien llama no elige dispatcher.
- **El ViewModel crea las corrutinas** en `viewModelScope`. La pantalla no lanza corrutinas de negocio; sólo de interfaz (una animación, por ejemplo).
- **No expongas tipos mutables**: `MutableStateFlow` privado y `StateFlow` público.
- Datos, dominio y proveedores exponen `suspend` para una operación y `Flow` para lo que cambia o llega a trozos.
- **Nunca `GlobalScope`.** Si algo debe sobrevivir a la pantalla, un `CoroutineScope` inyectado de ámbito de la app.
- **Cancelable**: los bucles largos llaman a `ensureActive()`.
- **Excepciones**: captura tipos concretos dentro de la corrutina. Nunca te tragues la `CancellationException`.
- **Tests**: `runTest`, un `TestDispatcher` inyectado y un único `TestCoroutineScheduler` compartido; `Dispatchers.setMain` para `viewModelScope`.

## Arquitectura (lo que Google marca como muy recomendado)

Ya está recogido en las skills de capas; aquí, en corto, para revisar:

- Flujo unidireccional; un `ViewModel` por pantalla, nunca en componentes reutilizables.
- El ViewModel no tiene `Context`, `Activity` ni `Resources`, y no se usa `AndroidViewModel`.
- **No se mandan eventos del ViewModel a la pantalla**: el resultado se expresa como estado. Es lo que Voz ya decidió con la marca de consumido.
- Un único `uiState` en `StateFlow`. Si se deriva de `Flow` de repositorios, con `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EstadoInicial())`.
- `collectAsStateWithLifecycle` para recoger; `LifecycleStartEffect` para lo que depende de que la pantalla esté visible.
- Una sola `Activity`; Navigation 3; Compose.
- Inyección por constructor con Hilt.
- Un modelo por capa en apps complejas.
- Fakes antes que mocks; tests de ViewModels con sus `Flow` y de repositorios.

### Lo que Google recomienda y Voz no ha decidido

Google marca como muy recomendados R8 en modo completo, Baseline Profiles, Macrobenchmark y tests de navegación en CI. Voz no tiene CI ni distribución por ahora. No los añadas sin preguntar a Alberto.

## Documentación

La guía de Kotlin pide KDoc en todo lo público. Voz es una app, no una librería, y sigue la skill `comentarios`: un comentario sólo cuando evita un bug. Excepción: las interfaces de `:core:providers-api` y los puertos del dominio llevan una línea de KDoc con el contrato que no se ve en la firma (si emite `Fin` siempre, qué pasa al cancelar). Formato de KDoc: `/** Resumen. */` en una línea si cabe; si no, `/**`, líneas con `*` alineado y `*/`.

## Antes de dar por bueno un cambio

- [ ] `./gradlew spotlessApply` y detekt sin avisos nuevos.
- [ ] Identificadores en ASCII, sin tildes.
- [ ] Composables que pintan: sustantivo en `PascalCase` con `modifier` como primer opcional.
- [ ] Ningún `Dispatchers.X` escrito a mano ni `GlobalScope`.
- [ ] Implementaciones nombradas por cómo funcionan y fakes con `Fake`.
