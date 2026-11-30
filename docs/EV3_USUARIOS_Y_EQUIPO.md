# CMQ Salud 1.12.4-ev3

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
11. **Seguimiento y avisos** permite saltar entre **Por revisar**, **Movimientos**, **Correcciones** y **Resultados**. La búsqueda y el rango de fechas se aplican a la sección abierta. Los rangos incluyen ambos días y usan la hora del dispositivo. En Correcciones, el filtro considera la fecha de solicitud y la de revisión. Movimientos permite consultar el historial disponible para la cuenta según su rol.
12. Desde **Inicio → Seguimiento y avisos → Plazos**, Jefatura ve los permisos pendientes. RR. HH. ve primero **Por vencer**, con los contratos aprobados que vencen hoy o dentro de los próximos 30 días. Debajo aparece **Vencidos**. La fecha se declara en el registro o se propone mediante una corrección. El filtro de fechas de **Plazos** se guarda aparte del historial.
13. En **Nuevo**, el bloque **Antes de enviar** muestra los campos exigidos y el respaldo sugerido por tipo. La aplicación conserva en el dispositivo el borrador y sus adjuntos para cada cuenta y sala. Se elimina del borrador tras confirmar el registro o elegir **Descartar borrador**.
14. Al registrar o corregir un anexo puedes vincular un contrato disponible del mismo funcionario. El detalle permite abrir el contrato o sus anexos autorizados. Al tocar un aviso documental, la aplicación abre el registro autorizado. Un registro que dejó de estar disponible lleva a Seguimiento.
15. En **Nuevo**, las cuentas de Administrativo y RR. HH. con permiso pueden marcar **Antecedente personal sensible** después de elegir el tipo. Un certificado marcado conserva su tipo y aplica acceso restringido al documento, sus adjuntos y sus movimientos. Las licencias médicas tienen acceso restringido por su categoría. Los registros históricos de tipo Antecedente personal sensible conservan su protección.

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

**Enviar a papelera** permite a RR. HH. retirar un documento activo en su ámbito y registrar el motivo. La flecha en **Papelera documental** muestra el nombre, el motivo y las fechas y horas de creación y eliminación. Si el documento ya estaba en la papelera antes de registrar motivos, el detalle indica **Sin motivo registrado**. La restauración recupera estado, adjuntos e historial. Los documentos pendientes sin solicitudes de corrección tienen 20 días de retención y admiten borrado definitivo. Las decisiones resueltas y las versiones con historial de cambios se conservan en la papelera hasta que se restauren.

**Seguimiento y avisos** incluye documentos pendientes para los revisores autorizados y una sección de movimientos. RR. HH. recibe avisos de revisión, rectificación, retiro, restauración y eliminación definitiva en su ámbito, además de las cargas y correcciones pendientes. Jefatura recibe avisos de los permisos de su unidad. El titular y quien registró un documento reciben las decisiones y los movimientos que les corresponden. El servidor filtra los avisos con el rol, la unidad y la autorización de acceso a antecedentes sensibles.

## Catálogo y grupo compartido de prueba

La APK preparada para una sala incluye su dirección. Cada participante elige **Iniciar sesión** con su correo y contraseña. Las cuentas habilitadas por el administrador funcionan también en una instalación nueva cuando se usa el servidor actualizado. Desde la pantalla de acceso se puede configurar otra dirección y elegir **Iniciar sesión con Equipo**. Los permisos de los documentos en línea se leen de la cuenta publicada.

El administrador puede usar **Entrar en modo local** para acceder al panel con la cuenta que administra ese dispositivo. Usa **Publicar cuentas en Equipo** cuando incorpora cuentas o cambia sus datos o permisos. En el modo de prueba, el servidor muestra el código privado de administración al iniciarse. La [instalación permanente](../despliegue/README.md) conserva un código privado en el host y lo reutiliza en cada reinicio. Las cuentas, los documentos y la papelera se conservan al reutilizar la base SQLite de la sala.

Para preparar esa modalidad, inicia el servidor con `--administrar-cuentas --acceso-directo` y la base SQLite de la sala. Empaqueta la app con `-PcmqSalaEquipoUrl=<dirección HTTPS de la sala>`. El servidor valida la cuenta en **POST /equipo/sesiones** y emite el vínculo de acceso con su rol publicado. La APK preparada usa la dirección durante la vigencia del servidor y su enlace HTTPS.

Para una sala pública de prueba, usa una base nueva y añade `--solo-cuentas-ficticias`. Crea los perfiles del piloto con datos inventados y correos como `funcionario@cmq.test`. Al usar un Quick Tunnel, la app limita el ingreso y la publicación a esos correos.

### Sala con invitación

En el directorio del proyecto, con Python 3.11 o posterior, inicia una sala de ensayo con un código privado de administración y una invitación común para tres cuentas.

```powershell
py -3 api_demo/servidor.py --equipo-db sala_ev3.sqlite3 --administrar-cuentas --cupo 3
```

1. Configura la dirección de la sala en la flecha de **Equipo**. Usa el dispositivo donde el administrador mantiene las cuentas ficticias del piloto.
2. Abre **Panel de administración → Publicar cuentas en Equipo**. Usa el código privado que imprime la consola. Se publican nombre, correo, cargo, habilitación, rol y ámbito, junto a los verificadores de contraseña. La contraseña se comprueba al autenticar. Si cambia algún rol, correo o estado de habilitación, publica de nuevo desde el mismo dispositivo.
3. Cada participante que ya tiene su cuenta del piloto en el celular elige **Iniciar sesión con Equipo** con sus credenciales habituales. En **Equipo → Unirse a grupo compartido** usa la misma invitación común. Una sesión local que estaba abierta puede confirmar su contraseña durante la primera conexión con la sala.

La invitación vence en 20 minutos y reserva un cupo por cuenta. El servidor obtiene el nombre, el rol y los permisos de la cuenta autenticada. Si la misma cuenta se conecta desde otro teléfono, pasa a usar el vínculo de ese dispositivo. Al cerrar sesión o pasar la app a segundo plano se intenta avisar la desconexión. Si se interrumpe la red antes de que llegue, la última presencia vence a los 35 segundos. Con la app abierta, el directorio y el chat se consultan aproximadamente cada 2,5 segundos más el tiempo de respuesta de la red.

CMQ Salud publica avisos cuando detecta mensajes nuevos o novedades documentales. Con la app abierta, usa las consultas de Equipo y Documentos. En segundo plano, Android programa una consulta al salir y revisiones periódicas con WorkManager. El intervalo periódico mínimo es de 15 minutos y Android puede demorar la ejecución según la conexión y el ahorro de batería. Al cerrar sesión se cancelan las comprobaciones programadas.

En un teléfono, **Nuevo → Tipo de documento** abre el catálogo local de inmediato. Si se pierde la conexión a un servidor configurado, el formulario muestra el error y presenta automáticamente las opciones locales permitidas para el rol.

En **Configurar servidor** se puede guardar una URL base HTTPS que exponga `/tipos-documento` y las rutas de `/equipo`. La demo del emulador usa `10.0.2.2:8765`. Para probar con el APK de ensayo en el teléfono conectado por USB, inicia el servidor en el computador y ejecuta lo siguiente con Android Platform-Tools.

```powershell
adb reverse tcp:8765 tcp:8765
```

Después, elige **Teléfono por USB** dentro de **Configurar servidor**. Si conectas varios teléfonos al mismo equipo, usa `adb -s SERIAL reverse tcp:8765 tcp:8765` en cada uno. Para uso entre teléfonos sin USB se requiere un servicio HTTPS compartido y el servidor actualizado. Si ya hay una sala en el equipo, la opción `--puerto` permite iniciar otra con su propio archivo `--equipo-db`. El túnel debe apuntar al puerto que imprime el servidor.

Para demostrar el flujo, entra con una cuenta **Administrativo** en el primer teléfono, **RR. HH.** en el segundo y **Funcionario** de la misma unidad en el tercero. Usa la invitación común en los tres. Desde el primero registra un certificado de prueba asignado al funcionario. El segundo lo recibe en **Documentos** sin actualizar la pantalla y puede aprobarlo, rechazarlo o enviarlo a papelera según su estado. El tercero puede ver su certificado y la decisión. El historial usa la identidad de sala de quien realizó cada acción. Cada versión admite hasta 8 archivos y 8 MB de adjuntos en total.

La sala en línea comienza con su propio registro documental. Los documentos anteriores de Room se consultan en modo local. Dentro de la sala, una pérdida de conexión se muestra en **Documentos** y el formulario puede reintentar el guardado. La confirmación aparece cuando el servidor registra el documento.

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
