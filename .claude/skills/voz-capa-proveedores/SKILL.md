---
name: voz-capa-proveedores
description: Convenciones de los adaptadores de proveedores de Voz (app Android, Clean/hexagonal): :core:providers-api con TtsProvider, SttProvider, LlmProvider, ErrorProveedor y factories; un módulo :provider:* por proveedor (ElevenLabs, OpenAI, TTS de Android, SpeechRecognizer); red con OkHttp, Retrofit y kotlinx.serialization; audio PCM; registro con Hilt. Úsala SIEMPRE que vayas a tocar o crear un proveedor de voz, reconocimiento o LLM, una llamada a una API externa, un WebSocket, el interceptor de dominios, o cuando Alberto diga «añadir otro TTS», «cambiar a Deepgram», «ElevenLabs», «OpenAI», «el reconocedor», aunque no diga «proveedor».
---

# Capa de proveedores de Voz

Requisito de partida: todo es agnóstico. La app sólo ve `TtsProvider`, `SttProvider` y `LlmProvider`; cada proveedor es un adaptador en su propio módulo y nada suyo (identificadores, formatos, errores, protocolo) sale de ahí. Añadir un proveedor es añadir un módulo y registrarlo; cambiarlo no toca dominio ni pantallas. Las reglas de dependencias están en `voz-comunicacion-capas`.

Los nombres y firmas de los ejemplos son orientativos hasta la spec de diseño; si la spec dice otra cosa, manda la spec.

## Módulos

| Módulo | Qué es | Depende de |
|---|---|---|
| `:core:providers-api` | Puertos de proveedor, sus tipos, `ErrorProveedor`, interfaces de factory. Kotlin puro. | nada |
| `:core:network` | `OkHttpClient` compartido, interceptor de dominios, `Json` configurado | nada interno |
| `:provider:elevenlabs` | TTS (WebSocket `stream-input`) | providers-api, network |
| `:provider:openai` | LLM `gpt-6-luna` (Retrofit, streaming) | providers-api, network |
| `:provider:android-tts` | `TextToSpeech` del sistema: el respaldo sin red | providers-api |
| `:provider:android-stt` | `SpeechRecognizer` en el dispositivo (API 31) | providers-api |

Un `:provider:*` nunca depende de `:core:domain`, `:core:data`, `:core:audio` ni de otro `:provider:*`. Sólo conoce el contrato que implementa.

## El contrato (`:core:providers-api`)

```kotlin
@JvmInline value class ProviderId(val valor: String)

interface TtsProvider {
    val id: ProviderId
    fun sintetizar(texto: String, voz: VozId): Flow<EventoTts>
    suspend fun voces(): List<Voz>
}
sealed interface EventoTts {
    data class Audio(val pcm: TrozoPcm) : EventoTts
    data class Fin(val consumo: Consumo) : EventoTts
}

interface SttProvider {
    val capacidades: CapacidadesStt          // si abre el micro él mismo, quién cierra el turno
    fun escuchar(): Flow<EventoStt>           // Parcial(texto), TurnoCerrado(texto), Fin(consumo)
    fun pausar()                              // excluir la propia voz mientras suena el TTS
    fun reanudar()
}

interface LlmProvider {
    fun sugerir(peticion: PeticionSugerencias): Flow<EventoLlm>  // rápidas primero, luego completas, Fin(consumo)
}

interface TtsAdapterFactory {
    val dominios: Set<String>                 // hosts a los que puede ir su credencial
    fun crear(credencial: Credencial?, ajustes: AjustesProveedor): TtsProvider
}

sealed class ErrorProveedor(causa: Throwable? = null) : Exception(causa) {
    class SinRed(causa: Throwable?) : ErrorProveedor(causa)
    class CredencialInvalida : ErrorProveedor()
    class LimiteSuperado : ErrorProveedor()
    class NoDisponible(causa: Throwable?) : ErrorProveedor(causa)
    class Desconocido(causa: Throwable?) : ErrorProveedor(causa)
}
```

- Hablan en eventos de negocio, no en audio crudo ni en JSON: el STT emite turnos, el LLM emite sugerencias, el TTS emite PCM y consumo.
- El consumo sale siempre en el evento final; el dominio lo guarda en la tabla `uso`.
- `SttProvider` se diseña con especial cautela: el primer adaptador es el reconocedor de Android porque el STT de pago es caro, y tiene que poder cambiarse por uno en la nube sin tocar nada fuera de su módulo.

## Cómo se escribe un adaptador

```kotlin
internal class ElevenLabsTts(
    private val cliente: OkHttpClient,
    private val json: Json,
    private val credencial: Credencial,
    private val ajustes: AjustesProveedor,
) : TtsProvider {
    override val id = ProviderId("elevenlabs")

    override fun sintetizar(texto: String, voz: VozId): Flow<EventoTts> = callbackFlow {
        val ws = cliente.newWebSocket(peticion(voz), oyente(this))
        enviar(ws, texto)
        awaitClose { ws.cancel() }
    }.catch { throw it.comoErrorProveedor() }
}

internal class ElevenLabsTtsFactory @Inject constructor(
    private val cliente: OkHttpClient,
    private val json: Json,
) : TtsAdapterFactory {
    override val dominios = setOf("api.elevenlabs.io")
    override fun crear(credencial: Credencial?, ajustes: AjustesProveedor) =
        ElevenLabsTts(cliente, json, requireNotNull(credencial), ajustes)
}

@Module @InstallIn(SingletonComponent::class)
internal abstract class ElevenLabsModule {
    @Binds @IntoMap @StringKey("elevenlabs")
    abstract fun tts(f: ElevenLabsTtsFactory): TtsAdapterFactory
}
```

- Todo `internal` salvo lo que exige Hilt. DTOs de la API `@Serializable` e `internal`, traducidos a tipos de `:core:providers-api` dentro del módulo.
- Las APIs de callbacks (WebSocket, `SpeechRecognizer`, `TextToSpeech`) se envuelven con `callbackFlow` y se liberan en `awaitClose`. Así, cuando el ViewModel cancela («Parar», salir de la pantalla), se cierra el socket o se para el reconocedor sin código extra.
- Todo error de librería (`IOException`, `HttpException`, códigos de error del reconocedor, mensajes de error del WebSocket) se traduce a `ErrorProveedor` antes de salir. La `CancellationException` se deja pasar tal cual.
- Seguro para el hilo principal: el trabajo bloqueante (decodificar base64, `MediaCodec`) va con `flowOn` o `withContext` y el dispatcher inyectado.

## Red

- Corrutinas y `Flow`. OkHttp para WebSocket; Retrofit sobre el mismo OkHttp para REST; `kotlinx.serialization` para JSON.
- **Sin SDKs de proveedor**: meterían sus tipos y su manera de autenticar. Se habla con la API directamente.
- El `OkHttpClient` compartido de `:core:network` lleva un **interceptor de dominios**: cada petición con credencial sólo sale si el host está en los `dominios` que declara su factory. Es lo que garantiza que la clave de un proveedor no viaja a otro sitio.
- Sin certificate pinning. Sin tráfico en claro (lo por defecto desde Android 9).
- Logs redactados: ni la cabecera con la clave, ni el texto, ni el audio, ni el prompt.

## Audio

- El TTS entrega **PCM**. ElevenLabs por WebSocket lo da en base64 dentro de mensajes JSON: se decodifica y se emite como `TrozoPcm`. Punto de partida: `pcm_24000`.
- `eleven_v3` no funciona por WebSocket: para streaming, modelos Flash, Turbo o Multilingual.
- Si un proveedor sólo da MP3 u Opus, se descomprime a PCM con `MediaCodec` **dentro del adaptador**. El reproductor nunca ve otro formato.
- La frecuencia de muestreo no se toca: `AudioTrack` remuestrea.

## Reconocedor de Android (`:provider:android-stt`)

- `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 31): el audio no sale del teléfono. Comprobar que está el modelo de español y cómo pedir su descarga está por verificar.
- El reconocedor abre él mismo el micrófono: lo declara en `capacidades`.
- Se para tras cada frase: el adaptador lo rearranca para escuchar seguido. Los huecos, pitidos y errores propios de `SpeechRecognizer` se quedan dentro del módulo.
- `pausar()` cancela el reconocedor y `reanudar()` lo rearranca: así se excluye la propia voz mientras suena el TTS (semidúplex).

## LLM (`:provider:openai`)

- Modelo `gpt-6-luna` con razonamiento desactivado.
- Salida en streaming: las respuestas rápidas se emiten en cuanto llegan, antes que las completas.
- El adaptador traduce `PeticionSugerencias` al formato de la API respetando el orden: el prefijo estable va primero para que el proveedor lo cachee.

## Añadir un proveedor

1. Módulo nuevo `:provider:<nombre>` con dependencias sólo de `:core:providers-api` (y `:core:network` si va por internet).
2. Adaptador y factory `internal`, con sus `dominios`.
3. Módulo de Hilt con `@IntoMap @StringKey("<nombre>")`.
4. Añadir el módulo a las dependencias de `:app`.
5. Que pase el test de contrato de su capacidad.

Si para añadirlo tienes que tocar `:core:domain`, un `:feature` o otro proveedor, el contrato está mal: para y revísalo con Alberto antes de seguir.

## Pruebas

- **Contrato**: una clase de test abstracta por capacidad (`TtsProviderContrato`) con los comportamientos que todo adaptador debe cumplir (emite `Fin` con consumo, cancela al dejar de recoger, traduce errores). Cada adaptador y cada fake la heredan.
- **Red**: MockWebServer con respuestas grabadas de la API real, incluidas las de error.
- Los adaptadores de Android (`TextToSpeech`, `SpeechRecognizer`) se prueban en el teléfono; la latencia y el audio también.

## Antes de dar por bueno un cambio

- [ ] Ningún tipo del proveedor aparece fuera de su módulo.
- [ ] Todo error sale como `ErrorProveedor`.
- [ ] Cancelar la recogida del `Flow` libera socket, reconocedor o motor.
- [ ] La factory declara sus `dominios`.
- [ ] El evento final lleva el consumo.
- [ ] Pasa el test de contrato.
