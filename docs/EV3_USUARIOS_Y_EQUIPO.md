# CMQ Salud 1.9.2-ev3

## Cuentas y alcance de la evaluación

RR. HH. designa al administrador del piloto. Desde **Panel de administración**, el administrador crea, habilita y bloquea cuentas y asigna el perfil de acceso. El cargo permite describir la función de una persona y queda en la auditoría de gestión cuando se edita. Los permisos dependen del perfil y de las reglas de alcance documental. [Respuestas de la contraparte y decisiones del piloto](HITO_2_VCM.md).

IT3 pide conectar una función real de la app a un endpoint GET y mostrar carga, datos y error. El docente da usuarios como uno de los ejemplos válidos. El proyecto puede demostrar el GET del catálogo y ahora también la consulta autenticada del equipo. IT4 pide reglas comprobables con JUnit, evidencia y commits descriptivos. [Integración del catálogo y pruebas de EA3](EA3_CATALOGO_Y_PRUEBAS.md).

## Recorrido desde el APK de prueba

1. Configura la administración del piloto en una instalación vacía. Crea dos cuentas ficticias y completa **Cargo (opcional)** cuando aporte contexto.
2. Entra en **Equipo → Funcionarios**. En el modo local, la cuenta que está usando esta instalación figura **En línea** y las otras cuentas habilitadas figuran **Desconectado**. El panel de administración muestra **Habilitada** o **Bloqueada** como estado de acceso.
3. En **Equipo → Chat general**, envía un mensaje de prueba. Cierra sesión e ingresa con otra cuenta de la misma instalación para verlo. El historial local se guarda en Room y se muestran los últimos 100 mensajes.
4. En **Mi perfil → Añadir foto**, selecciona una imagen del dispositivo. Puedes cambiarla o quitarla. La foto se guarda para esa cuenta y esa instalación.
5. En **Mi perfil → Activar acceso biométrico**, acepta el uso de la biometría en el dispositivo, confirma tu contraseña y completa el diálogo de Android. **Bloquear aplicación** vuelve al ingreso. Desde ahí puedes entrar con la biometría o con contraseña. Al iniciar la app de nuevo tras terminar el proceso también se exige autenticación para la cuenta que activó este acceso. Puedes desactivarlo desde el perfil o elegir **Olvidar acceso rápido** desde el ingreso.
6. En **Panel de administración → Crear cuenta → Ver propuesta de verificación** se muestra la propuesta de enviar un código de un solo uso al correo registrado después del alta administrativa. El flujo de demostración crea cuentas sin ese servicio.

El acceso rápido requiere biometría fuerte compatible y ya configurada. Android verifica la huella u otra modalidad fuerte enrolada. La app usa una clave de Android Keystore que requiere esa comprobación para cada operación. Cualquier biometría fuerte inscrita en el dispositivo puede autorizarla, por lo que se ofrece con consentimiento para un equipo personal.

## Grupo compartido de prueba

En el directorio del proyecto, con Python 3.11 o posterior, inicia el servicio de ensayo.

```powershell
py -3 api_demo/servidor.py --invitaciones 2
```

En dos emuladores Android Studio que tengan acceso al mismo equipo anfitrión, abre **Equipo → Unirse a grupo compartido**. Usa un alias ficticio y una invitación distinta en cada cuenta. Los códigos de grupo caducan después de 20 minutos y se consumen al usarse. Conserva la consola durante la prueba. Cada integrante envía y recibe mensajes, y el directorio refleja las conexiones. Al salir de la app se intenta avisar al servidor. Si se corta la conexión antes de enviar ese aviso, la última señal de presencia vence a los 35 segundos. La lista se actualiza cada cinco segundos mientras la app está visible. Si el cliente pierde acceso al servicio, la interfaz marca la presencia como sin confirmar.

La API usa `127.0.0.1:8765` en el anfitrión y el APK de prueba usa `10.0.2.2:8765` desde el emulador. Para dispositivos físicos, el proyecto admite construir con `-PcmqCatalogoUrl` apuntando a un servicio HTTPS que exponga el catálogo y el grupo. El piloto distribuye un APK de prueba y un servicio local. Los perfiles, las fotos y los documentos siguen guardados por instalación. La sala compartida intercambia alias, cargo y mensajes de texto entre las personas invitadas.

## Qué mostrar en el código

| Evidencia | Componentes |
| --- | --- |
| Directorio y estados del grupo | `EquipoScreen` observa `EquipoViewModel`. El ViewModel actualiza su `StateFlow` a partir de `EquipoRepository`. |
| Conexión GET de usuarios y chat | `EquipoApiService.consultar` define `GET /equipo`. Retrofit convierte el JSON con listas de integrantes y mensajes a `GrupoEquipo`. |
| Persistencia local | `EquipoDao` lee y guarda `MensajeEquipo`. La migración Room 6→7 agrega la tabla de mensajes y conserva las tablas documentales. |
| Validación de acceso | `AuthRepository` comprueba que la cuenta esté habilitada. El servidor autoriza a integrantes del grupo por token y determina el autor del mensaje. |
| Biometría y foto | `AccesoBiometrico` usa el cifrado de Android Keystore y la ventana nativa de `BiometricPrompt`. `FotosPerfil` copia la imagen seleccionada a almacenamiento privado. |

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
py -3 -m unittest discover -s api_demo -v
```

El APK que se genera con `assembleDebug` sirve para el ensayo. Para la actividad de Semana 15, genera e instala un APK Release firmado con el almacén de claves del equipo.
