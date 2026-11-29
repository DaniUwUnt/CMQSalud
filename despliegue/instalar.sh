#!/usr/bin/env bash
set -euo pipefail

raiz="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
app=/opt/cmq-salud
estado=/var/lib/cmq-salud
base="$estado/sala.sqlite3"
config=/etc/cmq-salud

if (( EUID != 0 || $# > 1 )); then
  echo "Uso: sudo bash despliegue/instalar.sh [respaldo-inicial.sqlite3]" >&2
  exit 1
fi
if [[ -e "$base" && ( ! -s "$base" || $# -ne 0 ) ]]; then
  echo "Ya existe un archivo de sala. Verifica el archivo antes de actualizar." >&2
  exit 1
fi
if [[ ! -e "$base" && ( $# -ne 1 || ! -s "${1:-}" ) ]]; then
  echo "Proporciona un respaldo SQLite de la sala para la primera instalación." >&2
  exit 1
fi
/usr/bin/python3 -c 'import sys; sys.exit(sys.version_info < (3, 11))' || {
  echo "Instala Python 3.11 o posterior antes de ejecutar este instalador." >&2
  exit 1
}
test -d /run/systemd/system
umask 077

if ! getent passwd cmq-salud >/dev/null; then
  useradd --system --user-group --home-dir "$estado" --shell /usr/sbin/nologin cmq-salud
fi
install -d -m 0700 -o cmq-salud -g cmq-salud "$estado"
if [[ ! -e "$base" ]]; then
  /usr/bin/python3 -B "$raiz/despliegue/respaldo.py" "$1" --destino "$base"
  chown cmq-salud:cmq-salud "$base"
fi

install -d -m 0700 "$config"
/usr/bin/python3 - "$config/codigo-administracion" <<'PY'
from pathlib import Path
from secrets import token_urlsafe
import sys

archivo = Path(sys.argv[1])
try:
    with archivo.open("x", encoding="ascii") as salida:
        salida.write(token_urlsafe(32) + "\n")
except FileExistsError:
    pass
PY
chmod 0600 "$config/codigo-administracion"

install -d -m 0755 "$app"
version="$(mktemp -d "$app/version.XXXXXXXX")"
chmod 0755 "$version"
install -d -m 0755 "$version/api_demo" "$version/despliegue"
for nombre in servidor.py equipo.py cuentas_equipo.py documentos.py documentos_en_linea.py tipos-documento.json; do
  install -m 0644 "$raiz/api_demo/$nombre" "$version/api_demo/"
done
install -m 0644 "$raiz/despliegue/respaldo.py" "$version/despliegue/"
enlace="$version.enlace"
ln -s "$version" "$enlace"
mv -Tf "$enlace" "$app/actual"
install -m 0644 "$raiz"/despliegue/cmq-salud*.service "$raiz/despliegue/cmq-salud-respaldo.timer" /etc/systemd/system/
systemctl daemon-reload
systemctl enable cmq-salud.service
systemctl restart cmq-salud.service
systemctl enable --now cmq-salud-respaldo.timer
systemctl start cmq-salud-respaldo.service
systemctl is-active cmq-salud.service
