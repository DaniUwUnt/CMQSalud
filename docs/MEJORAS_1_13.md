# CMQ Salud 1.13.2

## Instalación

La versión 46 conserva las dos aplicaciones del piloto. La variante de entrega usa el identificador cl.duoc.cmqsalud y la variante de pruebas usa cl.duoc.cmqsalud.ea3. Actualiza la que tengas instalada sin desinstalarla. Los datos locales de cada variante permanecen separados.

En el PC de demostración, usa el servidor de esta versión cuando abras la próxima sala. Conserva el proceso de publicación desde Administración y las invitaciones por cuenta. En una sala anterior pueden faltar el historial de ingresos, los tamaños de archivos antiguos y el detalle de los errores de invitación.

## Comprobar la contraseña

Toca el ojo a la derecha de la contraseña para leer lo que escribiste. Toca el ojo tachado para volver a ocultarlo. Al salir de la app, la contraseña vuelve a ocultarse. En el registro puedes revisar la contraseña y su confirmación por separado. El mismo control aparece al conectar con Equipo y al activar el acceso biométrico.

## Recorrido para comprobar los cambios

1. En **Inicio**, comprueba si trabajas en el dispositivo o en la sala. Pulsa **Pendientes**, **Aprobados** o **Rechazados**. La lista se abre con el filtro elegido. El botón **Documentos** del panel muestra el total.
2. En **Nuevo**, busca un funcionario por nombre o unidad, elige el tipo y la fecha. El calendario usa español incluso si el teléfono está en inglés. Toca el lápiz para escribir una fecha en formato **DD/MM/AAAA**. Por ejemplo, el 5 de abril de 2027 se escribe **05/04/2027**. Si corriges el tipo, revisa que el plazo siga siendo el adecuado. Un permiso usa la fecha como límite de revisión. Solo un anexo admite vincular un contrato.
3. En línea puedes adjuntar hasta 8 archivos que sumen 8 MB por versión. Comprueba el espacio libre, abre **Vista previa** y revisa los adjuntos. Vuelve al formulario para guardar.
4. En **Seguimiento y avisos**, cada pestaña guarda su búsqueda y rango de fechas por separado. En **Filtrar por fechas**, elige un día o completa **Desde** y **Hasta**. Deja **Hasta** vacío para filtrar por un solo día. En **Avisos**, abre una novedad o toca **Marcar como leído**. Las demás mantienen su estado. La lectura se guarda por cuenta en el dispositivo.
5. **Plazos** incluye los vencidos, hoy y los próximos 30 días. **Calendario mensual** permite desplazarse a otros meses. Toca un día para consultar los documentos de esa fecha. Las tarjetas indican urgencia también mediante texto. Los registros en papelera o de solo estado quedan fuera.
6. En **Documentos**, filtra y pulsa **Informe PDF**. Elige un destino privado. El informe incluye los documentos visibles de la selección salvo las licencias, los antecedentes sensibles y los registros de solo estado. No incorpora adjuntos. La descarga individual de PDF en el detalle se mantiene.
7. En **Mi perfil → Apariencia**, enciende el interruptor para usar el tema oscuro y apágalo para usar el tema claro. Si antes usabas **Sistema**, la actualización selecciona **Claro**. Puedes elegir entre tres tamaños de texto. Las preferencias se guardan en el dispositivo y respetan la escala de Android.
8. **Mi perfil → Sesiones y dispositivos** muestra los últimos 20 ingresos locales y, si estás conectado, los últimos 20 ingresos de tu cuenta en esa sala. El historial comienza en esta versión. Registra fecha y modelo declarado por el dispositivo. No incluye ubicaciones, contraseñas ni códigos. La lista identifica accesos pasados, no conexiones simultáneas. Para consultar presencia, abre **Equipo → Funcionarios**.
9. En **Administración**, comprueba las cuentas que figuran pendientes de publicar. Al bloquear o editar una cuenta local, vuelve a publicar en la sala. El indicador compara los datos publicables con el último envío confirmado desde ese teléfono para esa dirección. En una sala nueva vuelve a publicar. En salas de prueba públicas siguen vigentes las restricciones de correo.
10. Si falla la entrada, revisa si el código venció, si ya se usaron los cupos o si corresponde a otra sala. **Cambiar invitación** permite ingresar otro código sin borrar el correo.

## Entrega de avisos

Con los permisos de notificación activos, se consultan recordatorios a 30, 15, 7 y 1 día, el día del vencimiento y al día siguiente. Solo corresponden a documentos con acceso completo. El sistema usa la fecha del dispositivo. Los recordatorios se calculan durante el día correspondiente, sin enviar en bloque avisos de días anteriores. En la sala, el grupo debe estar conectado y disponible.

Con la app abierta se observan los cambios de la sala. Al minimizarla hay una ventana de escucha rápida de hasta dos minutos. Después Android gestiona las consultas periódicas y puede retrasarlas según la batería o la red. Los avisos locales también utilizan el trabajo periódico del dispositivo. No se garantiza una hora exacta de entrega.

## Comprobación con dos cuentas

1. Conecta una cuenta de Administrativo y una de Recursos Humanos a la misma sala. Activa los avisos en la segunda.
2. Como Administrativo, registra para un mismo titular un anexo vencido hace dos días, un certificado que venza en 30 días, un contrato que venza en 31 días y un certificado sin fecha.
3. En Recursos Humanos, abre **Seguimiento y avisos → Plazos**. Debes ver el anexo vencido y el certificado a 30 días. Busca el contrato en el mes de su vencimiento. El certificado sin fecha se consulta en **Documentos**.
4. Con la notificación de documentos visible en Android, marca un aviso como leído dentro de **Avisos**. El contador debe bajar en uno y la bandeja debe actualizarse sin volver a sonar. Si ya descartaste la notificación, la lectura no la vuelve a mostrar.
5. Pulsa **Pendientes** en Inicio, abre **Informe PDF** y comprueba que la selección coincide con los registros exportables. Para volver al listado completo, quita el filtro con la ×.

## Pruebas automatizadas

Ejecuta las pruebas de Android en un emulador de ensayo. Mantén los datos del piloto separados de los de pruebas.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
.\gradlew.bat :app:connectedDebugAndroidTest
py -3 -m unittest discover -s api_demo -v
```

El APK de entrega se firma con el almacén de claves privado tras compilar. Las claves y las bases de datos del piloto permanecen fuera de Git.
