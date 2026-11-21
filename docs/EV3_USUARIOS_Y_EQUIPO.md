# CMQ Salud 1.9.3-ev3

## Cuentas y alcance de la evaluación

RR. HH. designa al administrador del piloto. Desde **Panel de administración**, el administrador crea, habilita y bloquea cuentas y asigna el perfil de acceso. El cargo permite describir la función de una persona y queda en la auditoría de gestión cuando se edita. Los permisos dependen del perfil y de las reglas de alcance documental. [Respuestas de la contraparte y decisiones del piloto](HITO_2_VCM.md).

IT3 pide conectar una función real de la app a un endpoint GET y mostrar carga, datos y error. El docente da usuarios como uno de los ejemplos válidos. El proyecto puede demostrar el GET del catálogo y ahora también la consulta autenticada del equipo. IT4 pide reglas comprobables con JUnit, evidencia y commits descriptivos. [Integración del catálogo y pruebas de EA3](EA3_CATALOGO_Y_PRUEBAS.md).

## Recorrido desde el APK de prueba

1. Configura la administración del piloto en una instalación vacía. Crea dos cuentas ficticias y completa **Cargo (opcional)** cuando aporte contexto.
2. Entra en **Equipo → Funcionarios**. En el modo local, la cuenta que está usando esta instalación figura **En línea** y las otras cuentas habilitadas figuran **Desconectado**. El panel de administración muestra **Habilitada** o **Bloqueada** como estado de acceso.
3. En **Equipo → Chat general**, envía un mensaje de prueba. Cierra sesión e ingresa con otra cuenta de la misma instalación para verlo. El historial local se guarda en Room. El nombre y el rol del autor aparecen en los mensajes.
4. En **Mi perfil → Añadir foto**, selecciona una imagen del dispositivo. Puedes cambiarla o quitarla. Su miniatura se muestra en Inicio, en el directorio de funcionarios y junto a los mensajes.
5. En **Mi perfil → Activar acceso biométrico**, acepta el uso de la biometría en el dispositivo, confirma tu contraseña y completa el diálogo de Android. **Bloquear aplicación** vuelve al ingreso. **Usar contraseña** para la cuenta recordada abre un único campo. **Usar otra cuenta** permite introducir otro correo y su contraseña. Al iniciar la app de nuevo tras terminar el proceso, se exige autenticación para la cuenta recordada.
6. Las cuentas nuevas requieren al menos ocho caracteres, una mayúscula, una minúscula y un número. En **¿Has olvidado tu contraseña?** quedó la propuesta de enviar al correo registrado un código temporal de un solo uso para restablecerla. La cuenta se autentica con su contraseña registrada mientras el servicio de recuperación está pendiente.
7. En **Nuevo → Adjuntos**, puedes combinar fotos de cámara, imágenes y PDF en cualquier orden. Se pueden quitar por separado. El detalle permite abrir cada archivo y exportar cada PDF. El historial de las correcciones conserva los adjuntos de cada versión.

El acceso rápido requiere biometría fuerte compatible y ya configurada. Android verifica la huella u otra modalidad fuerte enrolada. La app usa una clave de Android Keystore que requiere esa comprobación para cada operación. Cualquier biometría fuerte inscrita en el dispositivo puede autorizarla, por lo que se ofrece con consentimiento para un equipo personal.

## Catálogo y grupo compartido de prueba

En el directorio del proyecto, con Python 3.11 o posterior, inicia el servicio de ensayo.

```powershell
py -3 api_demo/servidor.py --invitaciones 2
```

En dos emuladores Android Studio que tengan acceso al mismo equipo anfitrión, abre **Equipo → Unirse a grupo compartido**. Usa un alias ficticio y una invitación distinta en cada cuenta. Los códigos de grupo caducan después de 20 minutos y se consumen al usarse. Conserva la consola durante la prueba. Cada integrante envía y recibe mensajes, y el directorio refleja las conexiones. Al salir de la app se intenta avisar al servidor. Si se corta la conexión antes de enviar ese aviso, la última señal de presencia vence a los 35 segundos. La lista se actualiza cada cinco segundos mientras la app está visible. Si el cliente pierde acceso al servicio, la interfaz marca la presencia como sin confirmar.

En un teléfono, **Nuevo → Tipo de documento** abre el catálogo local de inmediato. Si se pierde la conexión a un servidor configurado, el formulario muestra el error y presenta automáticamente las opciones locales permitidas para el rol.

En **Configurar servidor** se puede guardar una URL base HTTPS que exponga `/tipos-documento` y las rutas de `/equipo`. La demo del emulador usa `10.0.2.2:8765`. Para probar con el APK de ensayo en el teléfono conectado por USB, inicia el servidor en el computador y ejecuta lo siguiente con Android Platform-Tools.

```powershell
adb reverse tcp:8765 tcp:8765
```

Después, elige **Teléfono por USB** dentro de **Configurar servidor**. Si conectas varios teléfonos al mismo equipo, usa `adb -s SERIAL reverse tcp:8765 tcp:8765` en cada uno. Para uso entre teléfonos sin USB se requiere un servicio HTTPS compartido. La sala comparte alias, cargo, rol, miniatura de perfil y mensajes con los integrantes invitados. Los archivos documentales quedan en cada instalación.

## Qué mostrar en el código

| Evidencia | Componentes |
| --- | --- |
| Directorio y estados del grupo | `EquipoScreen` observa `EquipoViewModel`. El ViewModel actualiza su `StateFlow` a partir de `EquipoRepository`. |
| Conexión GET de usuarios y chat | `EquipoApiService.consultar` define `GET /equipo`. Retrofit convierte el JSON con listas de integrantes y mensajes a `GrupoEquipo`. |
| Persistencia local | `EquipoDao` lee y guarda `MensajeEquipo`. La migración 7→8 preserva los mensajes y los adjuntos anteriores y agrega las listas de adjuntos para cada documento y versión. |
| Validación de acceso | `AuthRepository` comprueba que la cuenta esté habilitada. El servidor autoriza a integrantes del grupo por token y determina el autor del mensaje. |
| Biometría y foto | `AccesoBiometrico` usa el cifrado de Android Keystore y la ventana nativa de `BiometricPrompt`. `FotosPerfil` copia la imagen seleccionada a almacenamiento privado. |

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
py -3 -m unittest discover -s api_demo -v
```

El APK que se genera con `assembleDebug` sirve para el ensayo. Para la actividad de Semana 15, genera e instala un APK Release firmado con el almacén de claves del equipo.
