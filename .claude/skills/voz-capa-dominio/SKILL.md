---
name: voz-capa-dominio
description: Convenciones de la capa de dominio de Voz (app Android, Clean): módulo :core:domain en Kotlin puro con modelos, puertos (interfaces de repositorios y servicios), casos de uso, el resolutor de proveedores, el respaldo de TTS y el registro de consumo. Úsala SIEMPRE que vayas a crear o tocar un caso de uso, un modelo de negocio, una interfaz de repositorio, la lógica de la conversación o de las sugerencias, el prompt del LLM o cualquier regla de negocio, y cuando Alberto diga «la lógica de…», «qué pasa cuando…», «caso de uso», aunque no diga «dominio».
---

# Capa de dominio de Voz

El dominio es el centro: dice qué hace la app sin saber cómo se pinta, dónde se guarda ni qué proveedor suena. Todo lo demás depende de él y él no depende de nadie salvo de `:core:providers-api`. Es lo que hace que cambiar ElevenLabs, OpenAI o el reconocedor no toque ni una línea de aquí. Las reglas de dependencias entre módulos están en `voz-comunicacion-capas`.

Los nombres y firmas de los ejemplos son orientativos hasta la spec de diseño; si la spec dice otra cosa, manda la spec.

## El módulo `:core:domain`

- Módulo **Kotlin puro** (`kotlin("jvm")`), no `com.android.library`. Así el compilador impide que se cuele algo de Android y los tests corren en la JVM, sin emulador.
- Dependencias permitidas: `kotlinx-coroutines-core`, `javax.inject` (sólo para `@Inject` en constructores) y `api(project(":core:providers-api"))`.
- Prohibido: `android.*`, `androidx.*`, Room, DataStore, OkHttp, Retrofit, anotaciones de `kotlinx.serialization` en los modelos, cualquier `:provider:*` o `:core:data`.

Si para escribir algo necesitas una de esas cosas, ese algo no es dominio: define un puerto aquí y que lo implemente otro módulo.

## Qué contiene

### Modelos

```kotlin
@JvmInline value class FraseId(val valor: Long)

data class Frase(val id: FraseId, val texto: String, val usos: Int)

enum class Modo { Simple, Conversacion }
```

- `data class` inmutables con nombres de negocio en castellano.
- `value class` para identificadores, para que el compilador no deje pasar un `FraseId` donde va un `TurnoId`.
- Sin campos de base de datos (claves ajenas, columnas técnicas) ni de API.

### Puertos

Interfaces que el dominio necesita y que otros implementan. Se nombran por lo que el dominio pide, no por la tecnología.

```kotlin
interface FrasesRepository {
    fun observarTodas(): Flow<List<Frase>>
    suspend fun guardar(frase: Frase)
}

interface ReproductorAudio {
    suspend fun reproducir(trozos: Flow<TrozoPcm>)
    fun parar()
}

interface UsoRepository {
    suspend fun registrar(consumo: Consumo, capacidad: Capacidad, proveedor: ProviderId)
}
```

- Firmas sólo con tipos del dominio o de `:core:providers-api`.
- `suspend` para una operación que termina; `Flow` para algo que se observa o que llega a trozos.
- Los puertos de proveedores (`TtsProvider`, `SttProvider`, `LlmProvider`) no van aquí: viven en `:core:providers-api` para que un `:provider:*` pueda implementarlos sin ver el resto del dominio.

### Casos de uso

```kotlin
class DecirTexto @Inject constructor(
    private val proveedores: ResolutorProveedores,
    private val reproductor: ReproductorAudio,
    private val uso: UsoRepository,
) {
    suspend operator fun invoke(texto: String) { /* … */ }
}
```

- Una clase por acción, nombrada con un verbo en infinitivo y sin sufijo: `DecirTexto`, `PedirSugerencias`, `GuardarFrase`, `BorrarTodo`.
- Una única función pública, `operator fun invoke`, para que se llame como una función: `decirTexto(texto)`.
- Sin estado propio. Lo que dura más que una llamada (la sesión de conversación, el texto que se escribe) vive en el ViewModel, que es lo decidido.
- Dependen de puertos y, si hace falta, de otros casos de uso. Nunca de implementaciones.
- No cambian de hilo. Cada implementación de un puerto se encarga de no bloquear el hilo principal, así que el caso de uso puede llamarse desde cualquier sitio.

## Reglas de negocio que viven aquí

### Elegir proveedor

`ResolutorProveedores` recibe el `Map<String, TtsAdapterFactory>` (y los de STT y LLM) que Hilt rellena con lo que aporta cada `:provider:*`, lee qué proveedor tiene configurado la persona (`AjustesRepository`) y su credencial (`CredencialesRepository`), y devuelve el `TtsProvider` listo. Se resuelve en cada uso, no una vez al arrancar, para que cambiar de proveedor en Ajustes funcione sin reiniciar.

### Respaldo de TTS

`DecirTexto` intenta con el proveedor configurado y, si falla con `ErrorProveedor.SinRed` u otro error del proveedor, dice la frase con el TTS de Android (`ProviderId("android-tts")`). La spec exige respaldo sin red el 100 % de las veces, así que esta regla no se puede saltar ningún camino que diga algo en voz alta.

### Registrar el consumo

Los proveedores emiten su `Consumo` (caracteres de TTS, tokens de LLM, segundos de STT) al terminar. El caso de uso lo guarda con `UsoRepository`. Es lo que alimenta la pantalla de consumo; no hay métricas de uso aparte.

### Contenido del prompt del LLM

Qué se le pide al LLM (instrucciones, perfil de contexto, últimos turnos, cuántas rápidas y cuántas completas) es negocio y es igual para cualquier proveedor: se monta aquí como un `PeticionSugerencias` con tipos propios. El formato de red (mensajes, JSON, parámetros del modelo) lo pone el adaptador. Mantén un prefijo estable al principio (instrucciones + perfil) para que el proveedor pueda cachearlo.

## Errores

- Los errores de proveedor son `ErrorProveedor` (en `:core:providers-api`): `SinRed`, `CredencialInvalida`, `LimiteSuperado`, `NoDisponible`, `Desconocido`.
- Las reglas propias del dominio que pueden fallar tienen su `sealed class` aquí.
- Un caso de uso deja pasar los errores que no sabe resolver para que el ViewModel los traduzca a un mensaje. Nunca captures `CancellationException`.

## Pruebas

- JUnit 4 + `kotlinx-coroutines-test` (`runTest`) + Turbine para los `Flow`.
- Fakes de los puertos (implementaciones en memoria: `FakeFrasesRepository`, `FakeTtsProvider`) antes que MockK. Un fake se reutiliza en los tests del ViewModel y se lee mejor.
- Es la capa más barata de probar: aquí van los tests de las reglas (respaldo de TTS, qué se registra como consumo, qué turnos entran en el prompt).

## Antes de dar por bueno un cambio

- [ ] Ningún `import android` ni `androidx` en `:core:domain`.
- [ ] El caso de uso tiene una sola función pública `invoke` y no guarda estado.
- [ ] Los puertos nuevos usan tipos del dominio en sus firmas.
- [ ] Todo lo que suena en voz alta pasa por la regla de respaldo.
- [ ] Hay test con fakes.
