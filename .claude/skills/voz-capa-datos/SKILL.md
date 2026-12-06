---
name: voz-capa-datos
description: Convenciones de la capa de datos de Voz (app Android, Clean): módulo :core:data con Room (SQLite), DataStore para ajustes, Tink + Android Keystore para credenciales, implementación de los repositorios del dominio, mapeo entidad-modelo, exportar, borrar todo, cifrado y backup. También :core:audio como adaptador de plataforma. Úsala SIEMPRE que vayas a crear o tocar una tabla, una entidad, un DAO, una migración, un repositorio, un ajuste, las credenciales, la tabla de uso o de trazas, el exportar/borrar datos o el reproductor de audio, aunque Alberto no diga «datos».
---

# Capa de datos de Voz

Los datos implementan los puertos que define el dominio con la tecnología concreta: Room, DataStore, Tink, `AudioTrack`. El dominio no sabe que existen; ellos sí conocen al dominio y se adaptan a su forma. Las reglas de dependencias están en `voz-comunicacion-capas`.

Los nombres y firmas de los ejemplos son orientativos hasta la spec de diseño; si la spec dice otra cosa, manda la spec.

## Módulos

- `:core:data`: base de datos, ajustes, credenciales, exportar y borrar. Depende de `:core:domain`.
- `:core:audio`: implementa `ReproductorAudio` con `AudioTrack`. Depende de `:core:domain`.

Ninguno de los dos depende de un `:feature` ni de un `:provider:*`. Nadie fuera de `:app` depende de ellos.

## Cómo se escribe un repositorio

```kotlin
internal class RoomFrasesRepository @Inject constructor(
    private val dao: FraseDao,
) : FrasesRepository {

    override fun observarTodas(): Flow<List<Frase>> =
        dao.observarTodas().map { filas -> filas.map(FraseEntity::aModelo) }

    override suspend fun guardar(frase: Frase) = dao.insertar(frase.aEntidad())
}

@Module @InstallIn(SingletonComponent::class)
internal abstract class DatosModule {
    @Binds abstract fun frases(impl: RoomFrasesRepository): FrasesRepository
}
```

- La clase implementa el puerto del dominio y es `internal`: fuera del módulo sólo se ve la interfaz.
- Nombre: `<Tecnología><Puerto>`, como pide la guía de Google (`RoomFrasesRepository`, `DataStoreAjustesRepository`, `TinkCredencialesRepository`).
- Entidades, DAOs y DTOs son `internal`. Ninguno sale del módulo: se traducen con funciones `aModelo()` / `aEntidad()` en el borde.
- Seguro para el hilo principal: los DAO `suspend` y los `Flow` de Room ya lo son. Cualquier otra operación bloqueante (ficheros, Tink, ZIP) va dentro de `withContext(io)` con el dispatcher inyectado, no `Dispatchers.IO` a pelo, para poder sustituirlo en los tests.
- Lo que la pantalla debe ver actualizado se expone como `Flow` desde el DAO, no como lista leída una vez.

## Base de datos (Room sobre SQLite)

- Entidades `XxxEntity` con `@Entity`, DAOs `XxxDao`, una clase `VozDatabase`.
- `exportSchema = true` y el esquema en el repositorio. Cada cambio de esquema lleva su migración explícita y un test de migración. Nada de `fallbackToDestructiveMigration`: borraría las frases de la persona.
- Tablas que ya están decididas:
  - `uso(fecha, capacidad, proveedor, modelo, unidad, cantidad)`: tokens de LLM y caracteres o segundos de TTS y STT. Alimenta la pantalla de consumo con `GROUP BY`.
  - `traza(fecha, evento, ms)`: tiempos de latencia, **sólo en builds de depuración**. El p95 se saca con SQL.
  - El hilo de turnos de conversación, que se limpia a los 30 días al abrir la app.
  - El banco de frases.

## Ajustes (DataStore)

- Los ajustes van en DataStore, no en SQLite: proveedor elegido por capacidad, voz, modo, opciones de la app.
- Se exponen como `Flow` desde `DataStoreAjustesRepository`; el dominio no ve claves ni `Preferences`.

## Credenciales (Tink + Keystore)

- Cifradas con Tink (`tink-android`, `AndroidKeysetManager`) con la clave maestra en Android Keystore (en el TEE, sin autenticación de la persona) y guardadas en DataStore.
- El keyset y las credenciales quedan **fuera del backup**.
- `TinkCredencialesRepository` devuelve la credencial ya descifrada sólo al `ResolutorProveedores`; nunca se escribe en un log ni en una excepción.

## Privacidad y cifrado

- Se confía en el cifrado de archivos de Android. Sin SQLCipher.
- La base de datos está **fuera del backup** (`data_extraction_rules.xml` y `full_backup_content`).
- **El audio nunca se guarda en disco**: ni para depurar ni como caché. «Repetir» usa el último PCM en memoria.
- Logs redactados: nada de textos dichos, transcripciones, prompts ni credenciales.

## Exportar y borrar

- **Exportar**: ZIP con JSON elegido por la persona con el selector de ficheros del sistema. Los DTOs del JSON son `@Serializable` e `internal` en `:core:data`, separados de las entidades de Room, para que el formato del fichero no cambie al cambiar una tabla.
- **Borrar todo**: base de datos, DataStore y claves de Keystore. Sin registro de consentimiento en la app.

## Reproductor (`:core:audio`)

- `AudioTrackReproductor` implementa `ReproductorAudio` con `AudioTrack` en `MODE_STREAM` y PCM.
- Escribe los `TrozoPcm` según llegan, con un colchón de 100-200 ms para que no haya cortes si la red se retrasa.
- `parar()` es inmediato (`pause` + `flush`). Cancelar la corrutina que reproduce también para.
- Guarda en memoria el PCM de la última frase para «Repetir».
- No sabe de proveedores: recibe PCM. Descomprimir MP3 u Opus es trabajo del adaptador que los recibe.

## Pruebas

- Repositorios de Room: base de datos en memoria (`Room.inMemoryDatabaseBuilder`) con Turbine para los `Flow`.
- Migraciones: `MigrationTestHelper` contra los esquemas exportados.
- DataStore: fichero temporal por test.
- El reproductor se prueba en el teléfono; en los tests del dominio se usa un `FakeReproductorAudio`.

## Antes de dar por bueno un cambio

- [ ] Entidades, DAOs y DTOs son `internal` y no aparecen en ninguna firma pública.
- [ ] Si cambió el esquema, hay migración y test de migración.
- [ ] Nada de audio, transcripciones ni credenciales a disco o a logs.
- [ ] Lo nuevo con datos personales queda fuera del backup.
- [ ] El repositorio está enlazado con `@Binds` a su puerto.
