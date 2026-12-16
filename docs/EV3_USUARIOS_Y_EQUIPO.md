# CMQ Salud 1.13.2-ev3

## Cuentas y alcance de la evaluación

La contraparte enumera los cinco perfiles del MVP en la sección 1.3 de **Respuestas MVP**. Las secciones 1.1 y 1.2 sitúan la habilitación de cuentas en un administrador designado por RR. HH. Las secciones 2.1 a 2.3 delimitan la consulta y el trabajo documental por titular, dependencia, categoría y autorización. El **Panel de administración** permite gestionar cuentas, roles y ámbitos. El cargo opcional describe el puesto. [Contraste de requisitos y decisiones del Hito 2](HITO_2_VCM.md).

IT3 pide conectar una función real de la app a un endpoint GET y mostrar carga, datos y error. El docente da usuarios como uno de los ejemplos válidos. El proyecto puede demostrar el GET del catálogo y ahora también la consulta autenticada del equipo. IT4 pide reglas comprobables con JUnit, evidencia y commits descriptivos. [Integración del catálogo y pruebas de EA3](EA3_CATALOGO_Y_PRUEBAS.md).

## Recorrido desde el APK de prueba

1. Configura la administración del piloto en una instalación vacía. Crea dos cuentas ficticias y completa **Cargo (opcional)** cuando aporte contexto.
2. Entra en **Equipo → Funcionarios**. El punto verde indica **En línea** y el gris acompaña **Desconectado** o **Sin confirmar**. El panel de administración muestra **Habilitada** o **Bloqueada** como estado de acceso.
3. En **Equipo → Chat general**, envía un mensaje y escribe el siguiente con el teclado abierto. El campo se vacía al aceptar el envío. Si falla, se ofrece reintentar desde el aviso que aparece sobre el campo. Las conversaciones se dividen por día y la flecha de cada mensaje abre una respuesta con cita. En el grupo compartido, los puntos animados indican que otro integrante está escribiendo. La flecha junto al título **Equipo** abre las opciones del grupo.
4. En **Mi perfil**, el botón de cámara permite elegir, cambiar o quitar la foto. Su miniatura se muestra en Inicio, en el directorio de funcionarios y junto a los mensajes. **Cerrar sesión** está al final de Mi perfil y pide confirmación.
5. En **Mi perfil → Preferencias**, activa el interruptor **Acceso biométrico**, acepta el consentimiento, confirma tu contraseña y completa el diálogo de Android. **Bloquear aplicación** vuelve al ingreso. **Usar contraseña** para la cuenta recordada abre un único campo. **Olvidar acceso rápido** retira la habilitación biométrica de CMQ Salud y abre el ingreso por correo y contraseña. Volver a la misma cuenta requiere una nueva activación voluntaria para usar la biometría.
6. Las cuentas nuevas requieren al menos ocho caracteres, una mayúscula, una minúscula y un número. En **¿Has olvidado tu contraseña?** quedó la propuesta de enviar al correo registrado un código temporal de un solo uso para restablecerla. La cuenta se autentica con su contraseña registrada mientras el servicio de recuperación está pendiente.
7. En **Nuevo → Adjuntos**, puedes combinar fotos de cámara, imágenes y PDF en cualquier orden. El catálogo se consulta al abrir el formulario. En una sala con acceso documental, **Guardar documento** registra el original en el grupo y aparece en **Documentos** de las cuentas autorizadas. El detalle permite abrir los archivos, exportar PDF y consultar las versiones.
8. En el primer ingreso de la cuenta, elige si quieres recibir avisos. Puedes cambiarlo con el interruptor **Notificaciones** de **Mi perfil → Preferencias**. El aviso del chat muestra autor, texto y hora del mensaje más reciente y abre **Equipo**.
9. En **Panel de administración → Administrar esta cuenta → Cambiar correo**, el administrador puede corregir el correo de ingreso de otra cuenta. El cambio mantiene su identificador y queda registrado en el historial de cuentas. **Mi perfil → Editar contacto** permite editar los teléfonos.
10. El administrador puede corregir nombre, RUT ficticio, región y comuna desde **Editar datos** en el panel. Los cambios se guardan en las cuentas de esa instalación y quedan en el historial de cuentas. En **Mi perfil**, estos datos son de consulta.
11. **Seguimiento y avisos** permite saltar entre **Por revisar**, **Plazos**, **Avisos**, **Movimientos**, **Correcciones** y **Resultados**. La búsqueda y el rango de fechas se aplican a la sección abierta. Los rangos incluyen ambos días y usan la hora del dispositivo. En Correcciones, el filtro considera la fecha de solicitud y la de revisión. Movimientos permite consultar el historial disponible para la cuenta según su rol.
12. En **Inicio → Seguimiento y avisos → Plazos**, cada perfil documental ve los registros con fecha límite a los que tiene acceso completo. **Por vencer** incluye hoy y los próximos 30 días. **Vencidos** reúne las fechas anteriores. Todos los tipos registrables admiten una fecha opcional al crear el documento o al solicitar una corrección. Cada pestaña mantiene su búsqueda y periodo. **Calendario mensual** también permite consultar fechas posteriores a los 30 días.
13. En **Nuevo**, el bloque **Antes de enviar** muestra los campos exigidos y el respaldo sugerido por tipo. La aplicación conserva en el dispositivo el borrador y sus adjuntos para cada cuenta y sala. Se elimina del borrador tras confirmar el registro o elegir **Descartar borrador**.
14. Al registrar o corregir un anexo puedes vincular un contrato disponible del mismo funcionario. El detalle permite abrir el contrato o sus anexos autorizados. Al tocar un aviso documental, la aplicación abre el registro autorizado. Un registro que dejó de estar disponible lleva a Seguimiento.
15. En **Nuevo**, las cuentas de Administrativo y RR. HH. con permiso pueden marcar **Antecedente personal sensible** después de elegir el tipo. Un certificado marcado conserva su tipo y aplica acceso restringido al documento, sus adjuntos y sus movimientos. Las licencias médicas tienen acceso restringido por su categoría. Los registros históricos de tipo Antecedente personal sensible conservan su protección.

El acceso rápido requiere biometría fuerte compatible y ya configurada. Android verifica la huella u otra modalidad fuerte enrolada. La app usa una clave de Android Keystore que requiere esa comprobación para cada operación. Cualquier biometría fuerte inscrita en el dispositivo puede autorizarla, por lo que se ofrece con consentimiento para un equipo personal.

## Permisos documentales del piloto

| Perfil | Ámbito y acciones implementadas |
| --- | --- |
| Funcionario | Consulta sus documentos y puede solicitar correcciones. Registra solicitudes de tipo **Permiso** a su nombre. |
| Jefatura | Consulta documentos ordinarios de su unidad y el estado de las licencias médicas de esa unidad. Resuelve revisiones y rectifica decisiones de permisos de su unidad. |
| Administrativo | Registra contratos, anexos laborales, certificados y permisos para su unidad y solicita correcciones. La autorización de antecedentes sensibles amplía los tipos permitidos dentro de la misma unidad. |
| Recursos Humanos | Registra, revisa, rectifica y gestiona la papelera dentro de su ámbito. Los antecedentes sensibles requieren autorización explícita. |
| Administrador del sistema | Gestiona cuentas, perfiles y auditoría operativa con referencias a los registros. |

**Resolver corrección** aplica RF12 (secciones 3.2 a 3.4 de Respuestas MVP). Al rechazar, se conserva la versión vigente y se registra el motivo en la solicitud. **Rectificar decisión** cambia el estado del documento vigente de Aprobado a Rechazado o viceversa, con motivo obligatorio y registro de la transición. Se resuelve primero cualquier corrección pendiente. El titular y quien registró el documento pueden consultar la nueva decisión en **Seguimiento y avisos**.

**Enviar a papelera** permite a RR. HH. retirar un documento activo en su ámbito y registrar el motivo. La flecha en **Papelera documental** muestra el nombre, el motivo y las fechas y horas de creación y eliminación. Si el documento ya estaba en la papelera antes de registrar motivos, el detalle indica **Sin motivo registrado**. La restauración recupera estado, adjuntos e historial. Los documentos pendientes sin solicitudes de corrección tienen 20 días de retención y admiten borrado definitivo. Las decisiones resueltas y las versiones con historial de cambios se conservan en la papelera hasta que se restauren.

**Seguimiento y avisos** incluye documentos pendientes para los revisores autorizados y una sección de movimientos. RR. HH. recibe avisos de revisión, rectificación, retiro, restauración y eliminación definitiva en su ámbito, además de las cargas y correcciones pendientes. Jefatura recibe avisos de los permisos de su unidad. El titular y quien registró un documento reciben las decisiones y los movimientos que les corresponden. El servidor filtra los avisos con el rol, la unidad y la autorización de acceso a antecedentes sensibles.

## Sala compartida con URL e invitación

La demostración remota usa el servidor de prueba en el PC y un túnel TLS de Pinggy. Todos los celulares usan la misma URL base HTTPS. Cada cuenta usa su propia invitación. El código de invitación lleva también el pase de conexión de la sala.

1. En **Configurar servidor de Equipo**, elige **Escribir URL**, pega la dirección y la invitación completa y pulsa **Guardar**. Con sesión abierta, esta opción está en **Equipo → flecha → Configurar servidor**.
2. En el celular que administra las cuentas, elige **Entrar en modo local**. Desde **Panel de administración → Publicar cuentas en Equipo**, usa el código privado de administración de esa sala. Publica otra vez si creas cuentas o cambias sus datos, rol, ámbito o habilitación.
3. Cada participante pulsa **Iniciar sesión** y usa el correo registrado y la contraseña de su cuenta de CMQ Salud. El servidor asigna el rol de la cuenta publicada. La presencia se consulta en **Equipo → Funcionarios**.

La invitación se canjea dentro de los primeros 20 minutos y se vincula a la cuenta que la usa. Si pruebas cuentas distintas en el mismo celular, guarda el código correspondiente a la cuenta con la que entrarás. El código privado de administración se destina a publicar cuentas desde el panel.

El enlace gratuito de Pinggy dura hasta 60 minutos por sesión y depende de que el PC siga encendido y conectado. Al abrir otro túnel se genera una URL diferente. Reutilizar el mismo archivo SQLite de la sala permite recuperar las cuentas publicadas, el chat, los documentos y la papelera. [Duración de los túneles gratuitos de Pinggy](https://pinggy.io/#pricing).

Para demostrar la sincronización, entra con cuentas distintas de **Administrativo**, **RR. HH.** y **Funcionario**. Asigna al Administrativo y al Funcionario la misma unidad. El Administrativo registra un certificado de ensayo para el Funcionario. RR. HH. lo ve en **Documentos** y resuelve la revisión. El Funcionario ve su certificado y la decisión. El historial registra cada acción. Cada versión admite hasta ocho archivos con un máximo de 8 MB en total.

El chat y el directorio se actualizan aproximadamente cada dos segundos más el tiempo de red. La presencia vence a los 35 segundos si se interrumpe la comunicación. La app consulta los documentos y muestra los cambios autorizados de la sala. Si se corta la red al guardar, conserva el borrador para reintentar.

Al pasar a segundo plano, la app solicita a Android hasta dos minutos de recepción rápida de mensajes y movimientos. Luego WorkManager vuelve a consultarlos periódicamente. Android decide cuándo ejecuta esas consultas según la conexión y la batería.

### Catálogo en el emulador

Para la defensa puedes ejecutar la demo de catálogo en la variante **debug** con Python y el emulador. La API de ensayo responde en `http://127.0.0.1:8765/tipos-documento` desde el PC. La APK de ensayo usa **Emulador Android** en el diálogo del servidor. Sigue [la demostración de Cargando, Datos y Error](EA3_CATALOGO_Y_PRUEBAS.md). El modo local guarda documentos en Room. La sala remota guarda su propio registro compartido.

## Qué mostrar en el código

| Evidencia | Componentes |
| --- | --- |
| Directorio y estados del grupo | `EquipoScreen` observa `EquipoViewModel`. El ViewModel actualiza su `StateFlow` a partir de `EquipoRepository`. |
| Conexión GET de usuarios y chat | `EquipoApiService.consultar` define `GET /equipo`. Retrofit convierte el JSON con listas de integrantes y mensajes a `GrupoEquipo`. |
| Persistencia local | `EquipoDao` lee y guarda `MensajeEquipo`. La migración 8→9 agrega citas a los mensajes y conserva el historial anterior. |
| Documentos en línea | `DocumentosEnLineaApi` usa el token de equipo con alcance documental. `GET /documentos` espera una nueva versión del registro y entrega solo lo autorizado para esa cuenta. El servidor valida cada carga, revisión, corrección o acción de papelera y registra la auditoría en la misma transacción. |
| Validación de acceso | `AuthRepository` comprueba que la cuenta esté habilitada. El servidor autoriza a integrantes del grupo por token y determina el autor del mensaje. |
| Biometría y foto | `AccesoBiometrico` usa el cifrado de Android Keystore y la ventana nativa de `BiometricPrompt`. `FotosPerfil` copia la imagen seleccionada a almacenamiento privado. |

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
py -3 -m unittest discover -s api_demo -v
```

El APK que se genera con `assembleDebug` sirve para el ensayo. Para la actividad de Semana 15, genera e instala un APK Release firmado con el almacén de claves del equipo.
