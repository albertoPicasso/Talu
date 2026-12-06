---
name: voz-comunicacion-capas
description: Cómo se comunican las capas de Voz (app Android, MVVM + Clean): mapa de módulos Gradle, qué módulo puede depender de cuál, qué tipos cruzan cada frontera y dónde se traducen, errores, hilos, cancelación, inyección con Hilt y el recorrido completo de «Decir» y de un turno de conversación. Úsala SIEMPRE antes de crear un módulo, añadir una dependencia en un build.gradle.kts, añadir un import entre módulos, pasar un dato de una capa a otra, o cuando una función nueva toque más de una capa, y cuando Alberto pregunte «dónde va esto», «quién llama a quién» o «cómo llega X a la pantalla».
---

# Comunicación entre capas en Voz

Voz sigue MVVM en la pantalla y Clean en el resto: las dependencias apuntan hacia el dominio y el dominio no depende de nadie. La diferencia con la guía de Google es quién es dueño de las interfaces: aquí las define el dominio (o `:core:providers-api`) y las implementan datos y proveedores, no al revés. El compilador lo vigila porque cada capa es un módulo de Gradle.

El detalle de cada capa está en `voz-capa-presentacion`, `voz-capa-dominio`, `voz-capa-datos` y `voz-capa-proveedores`. Los nombres de esta skill son orientativos hasta la spec de diseño; si la spec dice otra cosa, manda la spec.

## Mapa de módulos

```
                         :app  (Activity, NavDisplay, une todo con Hilt)
                          │ depende de todos
        ┌─────────────────┼───────────────────────────────┐
        ▼                 ▼                               ▼
 :feature:principal   :feature:ajustes …            :core:ui
        │                 │                               ▲
        └────────┬────────┴──────────────► :core:ui ──────┘
                 ▼
           :core:domain ──api──► :core:providers-api
             ▲      ▲                   ▲       ▲
             │      │                   │       │
      :core:data  :core:audio   :provider:elevenlabs  :provider:openai
                                :provider:android-tts :provider:android-stt
                                        │
                                        ▼
                                  :core:network
```

## Quién puede depender de quién

| Módulo | Puede depender de | Nunca de |
|---|---|---|
| `:app` | todos | — |
| `:feature:*` | `:core:domain`, `:core:ui` | `:core:data`, `:core:audio`, `:core:network`, `:provider:*`, otro `:feature` |
| `:core:ui` | Compose y Material 3 | cualquier módulo de Voz |
| `:core:domain` (Kotlin puro) | `:core:providers-api` (con `api`) | todo lo de Android y cualquier otro módulo |
| `:core:providers-api` (Kotlin puro) | nada | todo |
| `:core:data`, `:core:audio` | `:core:domain` | `:feature:*`, `:provider:*` |
| `:provider:*` | `:core:providers-api`, `:core:network` | `:core:domain`, `:core:data`, `:core:audio`, `:feature:*`, otro `:provider` |
| `:core:network` | OkHttp, `kotlinx.serialization` | cualquier módulo de Voz |

Si una tarea te pide romper esta tabla, no añadas la dependencia: casi siempre falta un puerto en el dominio o un caso de uso. Si de verdad parece necesario, pregunta a Alberto antes.

## Qué cruza cada frontera

| Frontera | Viaja | Se traduce en | Nunca cruza |
|---|---|---|---|
| Pantalla ↔ ViewModel | `UiState` hacia abajo, llamadas `onAlgo()` hacia arriba | el ViewModel | modelos de Room, DTOs, `ErrorProveedor` sin traducir |
| ViewModel ↔ caso de uso | modelos del dominio, `Flow`, `ErrorProveedor` | el ViewModel (a `UiState` y mensaje) | `UiState`, `Context`, recursos de Android |
| Dominio ↔ datos | modelos del dominio | `:core:data` (`aModelo()` / `aEntidad()`) | entidades `@Entity`, `Preferences`, claves de DataStore |
| Dominio ↔ proveedor | tipos de `:core:providers-api` (`TrozoPcm`, `EventoTts`, `PeticionSugerencias`) | el adaptador | DTOs de la API, JSON, `IOException`, códigos del reconocedor |
| Dominio ↔ audio | `Flow<TrozoPcm>` | `:core:audio` | `AudioTrack`, MP3, Opus |

Regla práctica: cada capa traduce lo suyo en su borde. Si un tipo con `@Entity`, `@Serializable` o de una librería aparece en una firma pública fuera de su módulo, algo se ha escapado.

## Errores

1. El adaptador o el repositorio captura la excepción de la librería y lanza `ErrorProveedor` (o el error del dominio que toque).
2. El caso de uso aplica las reglas que sepa (el respaldo de TTS ante `SinRed`) y deja pasar el resto.
3. El ViewModel captura por tipo y lo convierte en un mensaje para la persona dentro del `UiState`.

Nadie captura `Exception` ni `Throwable` sin relanzar la `CancellationException`: es la que hace que «Parar» y salir de la pantalla corten el trabajo en curso.

## Hilos y cancelación

- El ViewModel lanza en `viewModelScope`. Es el único que crea corrutinas de larga duración.
- Casos de uso: no cambian de hilo.
- Repositorios y adaptadores: seguros para el hilo principal. Cambian de dispatcher por dentro con uno inyectado (`@IoDispatcher`), nunca con `Dispatchers.IO` a pelo.
- Cancelar baja por toda la cadena sin código extra: el ViewModel cancela el `Job`, el caso de uso deja de recoger el `Flow` y el `callbackFlow` del adaptador cierra el WebSocket o para el reconocedor en su `awaitClose`.

## Inyección (Hilt)

- Casos de uso y clases del dominio: `@Inject constructor`, sin módulos de Hilt (el dominio no conoce Hilt, sólo `javax.inject`).
- Repositorios: `@Binds` en un módulo de Hilt dentro de `:core:data`.
- Proveedores: cada `:provider:*` aporta su factory con `@Binds @IntoMap @StringKey("<id>")`. Hilt junta todas en `Map<String, TtsAdapterFactory>` (y las de STT y LLM).
- `ResolutorProveedores` (dominio) recibe esos mapas, lee el proveedor elegido y su credencial y devuelve el adaptador. Se resuelve en cada uso, para que cambiar de proveedor en Ajustes no exija reiniciar.
- ViewModels: `@HiltViewModel` y `hiltViewModel()` en la ruta.

## Recorrido: tocar una frase y que se diga

```
PrincipalPantalla ──onSugerenciaTocada(id)──► PrincipalViewModel
                                                │ estado.hablando = true
                                                ▼
                                           DecirTexto(texto)
                                                │ ResolutorProveedores → TtsProvider configurado
                                                ▼
                       ElevenLabsTts.sintetizar() ──WebSocket──► Flow<EventoTts.Audio(TrozoPcm)>
                                                │
                                                ▼
                                 AudioTrackReproductor.reproducir(Flow<TrozoPcm>)
                                                │ EventoTts.Fin(consumo) → UsoRepository.registrar
                                                ▼
                                    vuelve al ViewModel ─► estado.hablando = false
                                                           (o aviso si hubo error;
                                                            si no hay red, habló android-tts)
```

## Recorrido: un turno de conversación

1. `PrincipalRuta` detecta pantalla visible (`LifecycleStartEffect`) → `viewModel.onPantallaVisible()`.
2. El ViewModel lanza la escucha con el caso de uso, que recoge `SttProvider.escuchar()`. El estado pasa a `escuchando = true` y la pantalla se mantiene encendida.
3. Cada `EventoStt.Parcial` actualiza el hilo en el `UiState` y puede adelantar la petición al LLM.
4. Con `EventoStt.TurnoCerrado`, `PedirSugerencias` monta la `PeticionSugerencias` (perfil + últimos turnos) y recoge `LlmProvider.sugerir()`. Las rápidas llegan primero y se pintan en cuanto llegan.
5. Al tocar una sugerencia se dice como en el recorrido anterior. Mientras suena, el caso de uso llama a `SttProvider.pausar()` y después a `reanudar()`.
6. Al ir a Ajustes, apagar la pantalla o cambiar de app → `onPantallaOculta()` cancela el `Job` de escucha y todo se cierra hacia abajo.

## Checklist para una función nueva

- [ ] ¿Qué hace la persona? → una función `onAlgo()` en el ViewModel.
- [ ] ¿Qué regla de negocio hay? → un caso de uso en `:core:domain`.
- [ ] ¿Qué necesita de fuera? → un puerto en el dominio (o en `:core:providers-api` si es un proveedor).
- [ ] ¿Con qué se implementa? → `:core:data`, `:core:audio` o un `:provider:*`, enlazado con Hilt.
- [ ] ¿Cada capa traduce sus tipos en su borde?
- [ ] ¿Ningún `build.gradle.kts` ha ganado una dependencia que la tabla prohíbe?
