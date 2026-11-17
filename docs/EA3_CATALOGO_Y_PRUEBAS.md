# CMQ Salud EA3 catálogo documental y pruebas

Equipo 7 de DSY1105. La actividad se aplicó sobre la versión del Hito 2. En **Nuevo**, el formulario necesita los tipos documentales que la persona puede seleccionar y una descripción breve de cada tipo. Antes obtenía todas las opciones de una lista fija de Kotlin. La versión 1.9.1-ea3 consulta un catálogo de prueba.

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

La API solo entrega metadatos del catálogo. El formulario combina los tipos activos con los permisos del perfil. Por ejemplo, un funcionario continúa viendo **Permiso** aunque el servicio ofrezca **Contrato**. Los documentos siguen guardándose en Room en este ejercicio.

## Recorrido de la solicitud

| Archivo | Responsabilidad |
|---|---|
| `RegistroDocumentoScreen.kt` y `TipoDocumentoSelector.kt` | Abrir el formulario, observar `uiState` con `collectAsStateWithLifecycle` y mostrar el catálogo y sus acciones. |
| `CatalogoViewModel.kt` | Iniciar la consulta en `viewModelScope`, emitir `Cargando` y luego publicar `Datos` o `Error` en un `StateFlow` de solo lectura. |
| `CatalogoRepository.kt` | Pedir los tipos, conservar el orden de la respuesta y excluir opciones inactivas, desconocidas o repetidas. Traduce un error HTTP, de red o de formato a un mensaje útil para la pantalla. |
| `CatalogoApiService.kt` | Declarar `@GET("tipos-documento")`. Usa `CatalogoDto` para el objeto JSON y `TipoDocumentoDto` para cada fila. |
| `RetrofitCatalogo.kt` | Configurar la URL base, realizar la solicitud HTTP con OkHttp y convertir JSON en Kotlin con Gson. |

## Cómo demostrarlo en Android Studio

1. Abre la carpeta **CMQSalud** en Android Studio, sincroniza Gradle y ejecuta la variante `debug` en un emulador Android. La compilación de ensayo usa el identificador `cl.duoc.cmqsalud.ea3`.
2. Desde la raíz del proyecto abre la terminal e inicia la API simulada con Python 3.

   ```powershell
   python api_demo/servidor.py --demora 3
   ```

   El navegador del computador puede consultar `http://127.0.0.1:8765/tipos-documento`. El emulador accede al mismo servicio mediante `http://10.0.2.2:8765/`. El puerto solo está abierto en la interfaz local del computador. [Documentación del emulador de Android](https://developer.android.com/studio/run/emulator-networking-address#networkaddressspace)

3. En una instalación nueva, usa **Configurar administración del piloto** en el ingreso y crea una cuenta de prueba. Desde su panel habilita una cuenta ficticia de **Recursos Humanos** o **Funcionario**. Entra con esa cuenta y pulsa **Nuevo**. Verás **Cargando tipos de documento** y después **Catálogo en línea**.
4. Para ver **Error**, detén el servidor con Ctrl+C y vuelve a levantarlo con `python api_demo/servidor.py --escenario error`. En **Nuevo**, pulsa **Consultar catálogo**. El servicio devolverá HTTP 503. **Reintentar** vuelve a consultar la API y **Usar catálogo local** deja continuar con las opciones permitidas del piloto.
5. Vuelve al escenario normal y pulsa **Consultar catálogo** o **Reintentar**. Comprueba que vuelve a **Catálogo en línea**. Puedes cambiar la descripción de **Certificado** en el JSON y consultar otra vez para comprobar qué dato proviene del servicio.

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

Para repetir todas las pruebas desde la terminal de Android Studio:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

El informe se genera en `app/build/reports/tests/testDebugUnitTest/index.html`. La evaluación se puede explicar con un caso válido, uno inválido y uno de borde de las funciones anteriores.
