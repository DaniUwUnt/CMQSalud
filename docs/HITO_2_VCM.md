# Actualización de CMQ Salud para el Hito 2 VcM

Proyecto académico DSY1105 de Duoc UC. Equipo 7, Daniela Salinas y Benjamín Bravo. La versión de demostración propuesta es `1.9.0-vcm`. La compilación de ensayo usa el paquete `cl.duoc.cmqsalud.vcm`, que se instala en paralelo con la versión presentada en la defensa.

Las decisiones se contrastaron con las secciones 1 a 3 de «Respuestas MVP» y con el caso académico de gestión documental. La [página institucional de CMQ](https://www.cmq.cl/nuestra-institucion/) y su [directorio de áreas](https://www.cmq.cl/departamentos/) sitúan el proyecto en la gestión de Salud y de Personas de la Corporación Municipal de Quilpué.

| Definición de la contraparte | Ajuste en la aplicación |
|---|---|
| RR. HH. designa quién crea y habilita cuentas (1.1 a 1.3) | El registro público se retiró. Una instalación vacía tiene un alta inicial del administrador del piloto. Desde su panel crea, habilita o bloquea cuentas, asigna uno de los cinco perfiles y configura unidad, tipo de contrato y acceso autorizado a categorías sensibles. |
| Los documentos se consultan según titular, dependencia y tipo (2.1 a 2.3) | El funcionario accede a sus registros. La jefatura consulta su unidad y revisa permisos. El administrativo trabaja en su unidad asignada. RR. HH. gestiona expedientes laborales y requiere permiso explícito para antecedentes sensibles. Jefatura ve el estado de una licencia de su unidad con datos mínimos. El administrador del sistema dispone de cuentas y auditoría operativa, con los datos de contenido documental omitidos. |
| Los campos de contacto habilitados se modifican directamente (3.1) | Correo y teléfonos se validan y se guardan en el perfil. La auditoría indica quién, cuándo y qué campos cambió. El identificador del titular se conserva aunque cambie su correo. |
| Los datos oficiales y los documentos validados esperan revisión (3.2 a 3.4) | Nombre y RUT se envían a RR. HH. La corrección de un documento guarda una propuesta con su estado aparte, manteniendo la versión vigente. Aprobar publica la corrección. Rechazar conserva la vigente y exige registrar un motivo. Las propuestas, las versiones previas y sus adjuntos quedan en el historial. |
| Las decisiones se notifican y admiten corrección o reenvío (3.3) | La bandeja «Seguimiento y avisos» muestra el resultado, el motivo, el revisor y la fecha. «Corregir y reenviar» recupera la propuesta anterior para una solicitud nueva vinculada a la rechazada. Los avisos se consultan dentro de la aplicación. |

## Pruebas de esta versión

La compilación de Android y las 12 pruebas unitarias finalizaron correctamente. Se ejecutaron cinco pruebas en un emulador Android 15 (API 35), que cubren:

- Gestión de cuentas, alcance documental, acceso a licencias y bloqueo de inicio de sesión.
- Solicitud de corrección, rechazo con motivo, conservación de la vigencia, reenvío y aprobación.
- Cambio inmediato del contacto, revisión de datos oficiales y conservación del titular.
- Migración Room 5 a 6 que conserva documentos y auditoría.
- CRUD existente de Room.

## Uso del piloto

En Android Studio, abre la carpeta raíz y selecciona un dispositivo con Android 8.0 o posterior. Usa JDK 17 o superior compatible con el proyecto y Android SDK 35. El wrapper de Gradle está incluido. Para compilar y ejecutar las pruebas unitarias en Windows:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

En un dispositivo de prueba conectado, `.\gradlew.bat :app:connectedDebugAndroidTest` ejecuta los casos de emulador. La preparación de datos de video es una tarea separada dentro de `src/androidTest`, habilitada solo con el argumento `cmqDemo=si` y una instalación de ensayo vacía.

En una instalación nueva, abre **Configurar administración del piloto** en el ingreso y registra una cuenta ficticia. Desde **Panel de administración**, crea una cuenta de **Recursos Humanos** y una de **Funcionario**. RR. HH. puede registrar un contrato para el funcionario y aprobarlo. Desde el detalle de ese contrato el funcionario puede solicitar una corrección. El resultado se consulta en **Seguimiento y avisos**.

Los registros migrados de 1.8.12 conservan su titular textual a la espera de que RR. HH. los vincule a una cuenta mediante una solicitud revisada. Un nombre histórico por sí solo no otorga acceso.

## Alcance institucional pendiente

Esta es una demostración local con datos ficticios. El modelo de asignación contempla una unidad por cuenta y categorías fijas del MVP. Los vencimientos y reportes de cumplimiento institucionales, la parametrización de categorías, los circuitos excepcionales de TI/Ciberseguridad y supervisión, y la integración con servicios externos quedan fuera de esta entrega. Los permisos y circuitos del piloto deben contrastarse con las atribuciones reales antes de un uso institucional.
