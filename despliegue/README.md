# Instalación privada de CMQ Salud

La instalación está preparada para Ubuntu 24.04 con Python 3.11 o posterior y systemd. Tailscale Serve ofrece una dirección HTTPS dentro de la red autorizada. El servidor, su base SQLite y su código de administración residen en el host.

## Instalar la sala existente

1. Genera una copia consistente con `python despliegue/respaldo.py RUTA_A_LA_BASE --destino sala-respaldo.sqlite3`. Transfiere el respaldo al servidor autorizado por SSH y mantenlo en una carpeta de acceso privado.
2. Desde el directorio del proyecto en el servidor, ejecuta `sudo bash despliegue/instalar.sh RUTA_AL_RESPALDO`. Comprueba `systemctl is-active cmq-salud` y `curl -fsS http://127.0.0.1:8765/tipos-documento`.
3. Agrega el host a la red Tailscale del equipo y habilita HTTPS para esa red. Autoriza a los integrantes a llegar al servidor. Ejecuta `sudo tailscale serve --bg http://127.0.0.1:8765` y guarda la dirección que muestra `tailscale serve status`.
4. En cada celular con CMQ Salud, conéctate a la red privada. Abre **Configurar servidor de Equipo** en la pantalla de acceso y guarda la misma dirección HTTPS. Elige **Iniciar sesión con Equipo** con una cuenta habilitada.

La base queda en `/var/lib/cmq-salud/sala.sqlite3`. Para actualizar el código, ejecuta `sudo bash despliegue/instalar.sh` desde el proyecto actualizado. El instalador conserva la base y el código privado existentes.

## Alojar la sala en Windows

1. Copia la base con `python despliegue/respaldo.py RUTA_A_LA_BASE --destino RUTA_PRIVADA/sala.sqlite3`. Guarda el código privado de administración en un archivo de acceso restringido, con una sola línea.
2. Ejecuta `python -B api_demo/servidor.py --puerto 18765 --equipo-db RUTA_PRIVADA/sala.sqlite3 --administrar-cuentas --codigo-administracion-archivo RUTA_PRIVADA/codigo-administracion.txt --acceso-directo`.
3. En una terminal de administración, usa `tailscale serve --bg --https=443 http://127.0.0.1:18765`. En la confirmación de Tailscale, conserva solo la opción de HTTPS. Comprueba la dirección con `tailscale serve status`.
4. Conecta los celulares autorizados a Tailscale y usa la dirección privada en CMQ Salud. Mantén el PC encendido, con Internet y con el servidor en ejecución.

## Habilitar cuentas

En el celular desde el que se administran las cuentas, inicia sesión en modo local con el perfil administrador. Crea la cuenta o ajusta sus datos. Guarda la dirección de la sala privada y usa **Panel de administración → Publicar cuentas en Equipo**. En Windows, consulta el archivo de código privado que usa el servidor. En Linux, el operador del host lo obtiene con `sudo cat /etc/cmq-salud/codigo-administracion`. Entrega ese código solo a la persona que administra las cuentas del piloto.

Una vez publicada, cada persona entra con su correo y contraseña. El servidor conserva el rol asignado, verifica la contraseña y deniega el acceso a cuentas deshabilitadas.

Una APK compilada con `-PcmqSalaEquipoUrl=<URL HTTPS privada>` trae la dirección configurada y ofrece **Iniciar sesión** como acceso directo a Equipo. Este flujo corresponde a la opción de sala preparada de la versión 1.9.9.

La versión 1.12.4 usa `POST /documentos/sensibles` para los documentos marcados como antecedentes sensibles. Actualiza el servidor para habilitar esa carga. En el modo local, la aplicación conserva los documentos al actualizar el APK.

## Verificar respaldo y disponibilidad

El servicio arranca con Linux y se reinicia tras un fallo. El temporizador genera una copia al día y conserva una por cada día de la semana en `/var/lib/cmq-salud/respaldos/`. Guarda también una copia de la base en un lugar autorizado fuera del servidor para poder recuperar la sala si se pierde el host.

Después de instalar, comprueba desde dos celulares en redes distintas que un usuario crea un registro, que el rol autorizado lo ve y revisa, y que ambos reciben un mensaje en **Equipo**. Reinicia el servicio y repite el ingreso con una cuenta existente y con una cuenta recién habilitada.
