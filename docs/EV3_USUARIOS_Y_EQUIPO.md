# CMQ Salud 1.9.6-ev3

## Cuentas y alcance de la evaluación

La contraparte enumera los cinco perfiles del MVP en la sección 1.3 de **Respuestas MVP**. Las secciones 1.1 y 1.2 sitúan la habilitación de cuentas en un administrador designado por RR. HH. Las secciones 2.1 a 2.3 delimitan la consulta y el trabajo documental por titular, dependencia, categoría y autorización. El **Panel de administración** permite gestionar cuentas, roles y ámbitos. El cargo opcional describe el puesto. [Contraste de requisitos y decisiones del Hito 2](HITO_2_VCM.md).

IT3 pide conectar una función real de la app a un endpoint GET y mostrar carga, datos y error. El docente da usuarios como uno de los ejemplos válidos. El proyecto puede demostrar el GET del catálogo y ahora también la consulta autenticada del equipo. IT4 pide reglas comprobables con JUnit, evidencia y commits descriptivos. [Integración del catálogo y pruebas de EA3](EA3_CATALOGO_Y_PRUEBAS.md).

## Recorrido desde el APK de prueba

1. Configura la administración del piloto en una instalación vacía. Crea dos cuentas ficticias y completa **Cargo (opcional)** cuando aporte contexto.
2. Entra en **Equipo → Funcionarios**. El punto verde indica **En línea** y el gris acompaña **Desconectado** o **Sin confirmar**. El panel de administración muestra **Habilitada** o **Bloqueada** como estado de acceso.
3. En **Equipo → Chat general**, envía un mensaje y escribe el siguiente con el teclado abierto. El campo se vacía al aceptar el envío. Si falla, se ofrece reintentar desde el aviso que aparece sobre el campo. Las conversaciones se dividen por día y la flecha de cada mensaje abre una respuesta con cita. En el grupo compartido, los puntos animados indican que otro integrante está escribiendo. La flecha junto al título **Equipo** abre las opciones del grupo.
4. En **Mi perfil → Añadir foto**, selecciona una imagen del dispositivo. Puedes cambiarla o quitarla. Su miniatura se muestra en Inicio, en el directorio de funcionarios y junto a los mensajes.
5. En **Mi perfil → Activar acceso biométrico**, acepta el uso de la biometría en el dispositivo, confirma tu contraseña y completa el diálogo de Android. **Bloquear aplicación** vuelve al ingreso. **Usar contraseña** para la cuenta recordada abre un único campo. **Olvidar acceso rápido** retira la habilitación biométrica de CMQ Salud y abre el ingreso por correo y contraseña. Volver a la misma cuenta requiere una nueva activación voluntaria para usar la biometría.
6. Las cuentas nuevas requieren al menos ocho caracteres, una mayúscula, una minúscula y un número. En **¿Has olvidado tu contraseña?** quedó la propuesta de enviar al correo registrado un código temporal de un solo uso para restablecerla. La cuenta se autentica con su contraseña registrada mientras el servicio de recuperación está pendiente.
7. En **Nuevo → Adjuntos**, puedes combinar fotos de cámara, imágenes y PDF en cualquier orden. Se pueden quitar por separado. El detalle permite abrir cada archivo y exportar cada PDF. El historial de las correcciones conserva los adjuntos de cada versión.
8. En el primer ingreso de la cuenta, elige si quieres recibir avisos. Puedes cambiarlo en **Mi perfil → Notificaciones**. El aviso del chat muestra autor, texto y hora del mensaje más reciente y abre **Equipo**. El aviso documental abre **Seguimiento y avisos**.
9. En **Panel de administración → Administrar esta cuenta → Cambiar correo**, el administrador puede corregir el correo de ingreso de otra cuenta. El cambio mantiene su identificador y queda registrado en el historial de cuentas. **Mi perfil → Editar contacto** permite editar los teléfonos.

El acceso rápido requiere biometría fuerte compatible y ya configurada. Android verifica la huella u otra modalidad fuerte enrolada. La app usa una clave de Android Keystore que requiere esa comprobación para cada operación. Cualquier biometría fuerte inscrita en el dispositivo puede autorizarla, por lo que se ofrece con consentimiento para un equipo personal.

## Permisos documentales del piloto

| Perfil | Ámbito y acciones implementadas |
| --- | --- |
| Funcionario | Consulta sus documentos y puede solicitar correcciones. Registra solicitudes de tipo **Permiso** a su nombre. |
| Jefatura | Consulta documentos ordinarios de su unidad y el estado de sus licencias médicas. Resuelve y rectifica decisiones de permisos de esa unidad. |
| Administrativo | Registra contratos, anexos laborales, certificados y permisos para su unidad y solicita correcciones. La autorización de antecedentes sensibles amplía los tipos permitidos dentro de la misma unidad. |
| Recursos Humanos | Registra, revisa, rectifica y gestiona la papelera dentro de su ámbito. Los antecedentes sensibles requieren autorización explícita. |
| Administrador del sistema | Gestiona cuentas, perfiles y auditoría operativa con referencias a los registros. |

**Resolver corrección** aplica RF12 (secciones 3.2 a 3.4 de Respuestas MVP). Al rechazar, se conserva la versión vigente y se registra el motivo en la solicitud. **Rectificar decisión** cambia el estado del documento vigente de Aprobado a Rechazado o viceversa, con motivo obligatorio y registro de la transición. Se resuelve primero cualquier corrección pendiente. El titular y quien registró el documento pueden consultar la nueva decisión en **Seguimiento y avisos**.

**Enviar a papelera** permite a RR. HH. retirar un documento activo en su ámbito. La restauración recupera estado, adjuntos e historial. Los documentos pendientes sin solicitudes de corrección tienen 20 días de retención y admiten borrado definitivo. Las decisiones resueltas y las versiones con historial de cambios se conservan en la papelera hasta que se restauren. La delimitación de la carga de permisos para Funcionario, la rectificación y las condiciones de papelera son decisiones de esta versión del piloto.

**Seguimiento y avisos** incluye documentos pendientes para los revisores autorizados. RR. HH. recibe avisos de los registros y correcciones dentro de su ámbito. Jefatura recibe los de permisos de su unidad. El titular y la cuenta que registra o solicita una corrección reciben el resultado que les corresponde. Los avisos documentales usan los datos de Room de esa instalación. Cuando se cambia de cuenta en el mismo dispositivo, los avisos pendientes se muestran en la sesión autorizada.

## Catálogo y grupo compartido de prueba

En el directorio del proyecto, con Python 3.11 o posterior, inicia el servicio de ensayo.

```powershell
py -3 api_demo/servidor.py --invitaciones 3
```

En dos emuladores Android Studio que tengan acceso al mismo equipo anfitrión, abre la flecha de **Equipo** y elige **Unirse a grupo compartido**. Usa un alias ficticio y una invitación distinta en cada cuenta. Los códigos de grupo caducan después de 20 minutos y se consumen al usarse. Conserva la consola durante la prueba. Cada integrante envía y recibe mensajes, y el directorio refleja las conexiones. Al cerrar sesión o pasar la app a segundo plano, se envía una señal de desconexión. Si se interrumpe la red antes de que llegue, la última presencia vence a los 35 segundos. Con la app abierta, el directorio y el chat se consultan aproximadamente cada 2,5 segundos más el tiempo de respuesta de la red.

Al activar las notificaciones y unirse a un grupo, Android mantiene visible el indicador **Avisos del chat activos**. El servicio consulta los mensajes del grupo en segundo plano aproximadamente cada cinco segundos y avisa al recibir mensajes de otros integrantes. Si Android agrupa los avisos, despliega el grupo de notificaciones y toca **Chat de CMQ Salud** para abrir la conversación. El directorio indica quién está usando la app en primer plano. Al cerrar sesión se detiene la recepción de avisos de esa cuenta.

En un teléfono, **Nuevo → Tipo de documento** abre el catálogo local de inmediato. Si se pierde la conexión a un servidor configurado, el formulario muestra el error y presenta automáticamente las opciones locales permitidas para el rol.

En **Configurar servidor** se puede guardar una URL base HTTPS que exponga `/tipos-documento` y las rutas de `/equipo`. La demo del emulador usa `10.0.2.2:8765`. Para probar con el APK de ensayo en el teléfono conectado por USB, inicia el servidor en el computador y ejecuta lo siguiente con Android Platform-Tools.

```powershell
adb reverse tcp:8765 tcp:8765
```

Después, elige **Teléfono por USB** dentro de **Configurar servidor**. Si conectas varios teléfonos al mismo equipo, usa `adb -s SERIAL reverse tcp:8765 tcp:8765` en cada uno. Para uso entre teléfonos sin USB se requiere un servicio HTTPS compartido y el servidor actualizado. Si ya hay una sala en el equipo, la opción `--puerto` permite iniciar otra con su propio archivo `--equipo-db`. El túnel debe apuntar al puerto que imprime el servidor.

Desde el detalle de un documento propio o registrado por tu cuenta, **Compartir con el grupo → Compartir copia** publica el nombre, tipo, descripción, estado al compartir y adjuntos de prueba. Los integrantes invitados la pueden abrir desde **Equipo → Compartidos**. La publicación admite contratos, anexos laborales, certificados y permisos con hasta 8 archivos y 8 MB en total. El autor de la publicación puede retirar la copia desde la misma pestaña. Los originales, el flujo de revisión y la auditoría se gestionan en el celular donde se registraron.

## Qué mostrar en el código

| Evidencia | Componentes |
| --- | --- |
| Directorio y estados del grupo | `EquipoScreen` observa `EquipoViewModel`. El ViewModel actualiza su `StateFlow` a partir de `EquipoRepository`. |
| Conexión GET de usuarios y chat | `EquipoApiService.consultar` define `GET /equipo`. Retrofit convierte el JSON con listas de integrantes y mensajes a `GrupoEquipo`. |
| Persistencia local | `EquipoDao` lee y guarda `MensajeEquipo`. La migración 8→9 agrega citas a los mensajes y conserva el historial anterior. |
| Copias de documentos | `DocumentosGrupoApiService` usa el mismo token de equipo. El servidor almacena copias con adjuntos y permite retirar una copia a la cuenta del grupo que la publicó. |
| Validación de acceso | `AuthRepository` comprueba que la cuenta esté habilitada. El servidor autoriza a integrantes del grupo por token y determina el autor del mensaje. |
| Biometría y foto | `AccesoBiometrico` usa el cifrado de Android Keystore y la ventana nativa de `BiometricPrompt`. `FotosPerfil` copia la imagen seleccionada a almacenamiento privado. |

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
py -3 -m unittest discover -s api_demo -v
```

El APK que se genera con `assembleDebug` sirve para el ensayo. Para la actividad de Semana 15, genera e instala un APK Release firmado con el almacén de claves del equipo.
