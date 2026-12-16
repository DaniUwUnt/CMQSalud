# CMQ Salud EA3 catálogo documental y pruebas

Equipo 7 de DSY1105. En **Nuevo**, el formulario solicita al catálogo de prueba los tipos documentales y sus descripciones. Consulta también la [guía de CMQ Salud 1.13.0](MEJORAS_1_13.md) para probar el calendario, los avisos y los informes.

## Qué solicita la app

El endpoint es **`GET /tipos-documento`**. El servicio responde con un objeto JSON que contiene una lista llamada `tipos`. Este ejemplo muestra una fila de [la respuesta de prueba](../api_demo/tipos-documento.json).

```json
{
  "tipos": [
    {
      "codigo": "CERTIFICADO",
      "descripcion": "Constancias y certificados laborales.",
      "activo": true
    }
  ]
}
```

La API entrega los metadatos del catálogo. El formulario muestra los tipos activos que el perfil tiene permiso de registrar. En la demostración local, los documentos se guardan en Room.

## Recorrido de la solicitud

| Archivo | Responsabilidad |
|---|---|
| `RegistroDocumentoScreen.kt` y `TipoDocumentoSelector.kt` | Al abrir el formulario, llamar a `cargar()`, observar `uiState` con `collectAsStateWithLifecycle` y mostrar el estado del catálogo. |
| `CatalogoViewModel.kt` | Iniciar la consulta en `viewModelScope`, emitir `Cargando` y luego publicar `Datos` o `Error` en un `StateFlow` de solo lectura. |
| `CatalogoRepository.kt` | Pedir los tipos, conservar el orden de la respuesta y excluir opciones inactivas, desconocidas o repetidas. Traduce un error HTTP, de red o de formato a un mensaje útil para la pantalla. |
| `CatalogoApiService.kt` | Declarar `@GET("tipos-documento")`. Usa `CatalogoDto` para el objeto JSON y `TipoDocumentoDto` para cada fila. |
| `RetrofitCatalogo.kt` | Configurar la URL base, realizar la solicitud HTTP con OkHttp y convertir JSON en Kotlin con Gson. |

## Cómo demostrarlo en Android Studio

1. Abre la carpeta **CMQSalud** en Android Studio, sincroniza Gradle y ejecuta la variante `debug` en un emulador Android. La compilación de ensayo usa el identificador `cl.duoc.cmqsalud.ea3`.
2. Desde la raíz del proyecto abre la terminal e inicia la API simulada con Python 3.

   ```powershell
   py -3 api_demo/servidor.py --demora 3
   ```

   El navegador del computador puede consultar `http://127.0.0.1:8765/tipos-documento`. El emulador accede al mismo servicio mediante `http://10.0.2.2:8765/`. El puerto solo está abierto en la interfaz local del computador. [Documentación del emulador de Android](https://developer.android.com/studio/run/emulator-networking-address#networkaddressspace)

3. Si el emulador tiene otra dirección guardada, elige **Emulador Android** en **Configurar servidor de Equipo**, disponible en la pantalla de ingreso. En una instalación nueva, usa **Configurar administración del piloto** y crea una cuenta de prueba. Desde su panel habilita una cuenta de ensayo de **Recursos Humanos**. Entra con esa cuenta y pulsa **Nuevo**. Verás **Cargando tipos de documento** y después **Catálogo en línea**.
4. Para ver **Error**, detén el servidor con Ctrl+C y vuelve a levantarlo con `py -3 api_demo/servidor.py --escenario error`. Sal del formulario y vuelve a abrir **Nuevo**. El servicio devolverá HTTP 503 y la pantalla mostrará el mensaje de error y **Catálogo local disponible**.
5. Vuelve al escenario normal y abre **Nuevo** otra vez para ver **Catálogo en línea**. Como ejercicio, cambia la descripción de **Certificado** en el JSON y vuelve a abrir el formulario para identificar el dato que vino del servicio. Restaura la descripción al terminar.

La URL de ensayo usa HTTP solo en la variante `debug`. Una URL de servicio configurable debe ser HTTPS y se indica con `-PcmqCatalogoUrl=https://…/`. La variante de producción funciona con el catálogo local cuando no se configura un servicio.

## Pruebas JUnit

Ejecuta `ReglasProyectoEa3Test` con el triángulo verde junto al nombre de la clase. En el panel **Run** puedes expandir cada caso y mostrar la entrada, la función que se ejecutó y el resultado.

| Función | Entrada | Comprobación |
|---|---|---|
| `ValidacionRut.valido` | RUT de ejemplo con dígito verificador correcto | `assertTrue` exige que la entrada se acepte. |
| `ValidacionRut.valido` | Mismo número con dígito incorrecto o con letras agregadas antes del número | El resultado esperado es `false`. |
| `ReglasRevision.errorRevision` | Rechazo con una observación compuesta solo por espacios | `assertEquals` comprueba que se solicite un motivo. |
| `ReglasRevision.errorRevision` | Aprobación con observación vacía | `assertNull` comprueba que la regla permita aprobar. |
| `PapeleraRetencion.vencido` | Un milisegundo antes y justo al cumplirse 20 días | `assertFalse` y `assertTrue` trazan el límite exacto. |

**Fallo encontrado y corregido.** Se repitió el caso `rechazaRutQueContieneTextoAjenoAlFormato` con la entrada `abc12.345.678-5`. La versión anterior devolvía `true` porque la normalización borraba las letras. La corrección valida primero el formato y después calcula el dígito verificador. El formateo al abandonar el campo conserva una entrada inválida para que se pueda señalar el error.

`CatalogoRepositoryTest` comprueba el filtrado y hace llamadas HTTP controladas con **MockWebServer**. El servidor dentro de las pruebas fija el cuerpo JSON y el código de respuesta. Esto permite verificar el GET sin depender de un servicio público. Un mock con Mockito de `CatalogoApiService` serviría para probar el Repository aislando también HTTP.

Para practicar una modificación sencilla, ejecuta `ContrasenaRegistroTest`. Cambia temporalmente `clave.length >= 8` a `clave.length >= 9` en `ContrasenaRegistro.kt`. La prueba de `Clave123` queda roja porque `assertTrue` esperaba que los ocho caracteres fueran suficientes. Restaura el 8 y ejecuta la prueba otra vez. Verde indica que se cumplieron las comprobaciones.

Para repetir todas las pruebas desde la terminal de Android Studio:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

El informe se genera en `app/build/reports/tests/testDebugUnitTest/index.html`. La evaluación se puede explicar con un caso válido, uno inválido y uno de borde de las funciones anteriores.

## APK firmado e historial

- **Debug** es la variante de desarrollo con firma automática de Android. **Release** se prepara para la entrega y se firma con una clave del equipo. La firma permite a Android verificar la integridad del APK y la identidad de su firmante. El *keystore* contiene la clave y el *alias* identifica la entrada que se utilizará.
- En Android Studio, abre **Build → Generate Signed Bundle/APK**, elige **APK**, selecciona el keystore y el alias y luego elige **release** y una carpeta de destino. Puedes abrir la carpeta generada desde la notificación de Android Studio. Instala el APK en un dispositivo de prueba y abre **Nuevo** para verificar el funcionamiento. [Firma de aplicaciones Android](https://developer.android.com/studio/publish/app-signing#sign_release)
- En la rama `ev3/usuarios-y-equipo`, usa `git show 02dc9ce` para localizar la integración del catálogo y `git show 26173df` para la corrección de RUT. Antes de la defensa, identifica en el historial los commits que puedes explicar como aportes propios.
