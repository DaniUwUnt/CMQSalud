"""Copia una base SQLite de forma consistente incluso con el servidor activo."""
import argparse
from contextlib import closing
from datetime import date
import os
from pathlib import Path
import sqlite3
from tempfile import NamedTemporaryFile


TABLAS_SALA = {"cuentas_equipo", "documentos_en_linea", "integrantes", "mensajes"}


def respaldar(origen: Path, destino: Path, reemplazar: bool = False) -> None:
    if origen.resolve() == destino.resolve():
        raise ValueError("El respaldo debe ir en otro archivo.")
    with NamedTemporaryFile(dir=destino.parent, prefix=".cmq-", suffix=".sqlite3", delete=False) as archivo:
        temporal = Path(archivo.name)
    try:
        with closing(sqlite3.connect(origen.resolve().as_uri() + "?mode=ro", uri=True)) as base:
            with closing(sqlite3.connect(temporal)) as copia:
                base.backup(copia)
                copia.commit()
                if copia.execute("PRAGMA quick_check").fetchone() != ("ok",):
                    raise ValueError("La copia SQLite no pasó la comprobación de integridad.")
                tablas = {fila[0] for fila in copia.execute("SELECT name FROM sqlite_master WHERE type = 'table'")}
                if not TABLAS_SALA <= tablas:
                    raise ValueError("La base indicada no contiene una sala de CMQ Salud.")
        if reemplazar:
            os.replace(temporal, destino)
        elif os.name == "nt":
            os.rename(temporal, destino)
        else:
            os.link(temporal, destino)
    finally:
        temporal.unlink(missing_ok=True)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origen", type=Path)
    destinos = parser.add_mutually_exclusive_group(required=True)
    destinos.add_argument("--destino", type=Path, help="Guarda un respaldo nuevo en esta ruta.")
    destinos.add_argument("--rotacion", type=Path, help="Mantiene una copia por día de la semana en esta carpeta.")
    args = parser.parse_args()
    try:
        if args.rotacion:
            args.rotacion.mkdir(mode=0o700, exist_ok=True)
            destino = args.rotacion / f"sala-dia-{date.today().weekday()}.sqlite3"
            respaldar(args.origen, destino, reemplazar=True)
        else:
            respaldar(args.origen, args.destino)
    except (OSError, sqlite3.Error, ValueError) as error:
        parser.exit(1, f"No se pudo guardar el respaldo. {error}\n")
    print("Respaldo de la sala verificado.")


if __name__ == "__main__":
    main()
