#!/usr/bin/env bash
# Crea un archivo tar cifrado y lo comprueba antes de publicarlo. Requiere detener Yeff.
set +x
set -euo pipefail
umask 077
unset phrase repeated
fail() { printf '%s\n' "$1" >&2; exit 1; }
[[ $# == 2 ]] || fail 'Uso: bash scripts/respaldo.sh CARPETA_DE_DATOS COPIA_NUEVA.gpg'
for cmd in gpg gpgconf python3 realpath mktemp; do
  command -v "$cmd" >/dev/null || fail "Falta $cmd."
done
scripts=$(cd -P -- "$(dirname -- "$0")" && pwd)
[[ -f "$scripts/restaurar.sh" ]] || fail 'Se necesita restaurar.sh junto a este script.'
[[ -d "$1" && ! -L "$1" ]] || fail 'Indicá la carpeta local de datos, sin enlaces.'
[[ ! -e "$2" && ! -L "$2" && "$2" == *.gpg ]] || fail 'Elegí una copia .gpg que no exista.'
source_dir=$(realpath -e -- "$1")
destination=$(realpath -m -- "$2")
parent=$(dirname -- "$destination")
[[ -d "$parent" && "$destination" != "$source_dir/"* ]] || fail 'Elegí una carpeta existente fuera de los datos.'
work=$(mktemp -d -- "$parent/.yeff-respaldo.XXXXXXXX")
cleanup() {
  unset phrase repeated
  if [[ -n "${private_home:-}" ]]; then
    gpgconf --homedir "$private_home" --kill gpg-agent >/dev/null 2>&1 || true
    rm -rf -- "$private_home"
  fi
  rm -rf -- "$work"
}
private_home=""
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
private_home=$(mktemp -d /tmp/yeff-cifrar.XXXXXXXX)
if [[ -t 0 ]]; then
  IFS= read -rs -p 'Frase de respaldo (mínimo 16 caracteres): ' phrase
  printf '\n'
  IFS= read -rs -p 'Repetí la frase: ' repeated
  printf '\n'
  [[ "$phrase" == "$repeated" ]] || fail 'Las frases no coinciden.'
  unset repeated
else
  IFS= read -r phrase || fail 'Falta la frase de respaldo.'
fi
(( ${#phrase} >= 16 )) && [[ "$phrase" =~ [^[:space:]] ]] || fail 'Usá una frase larga y exclusiva de al menos 16 caracteres.'

# El flujo de tar pasa directamente al cifrador. Nunca se prepara una copia plana en disco.
python3 -I - "$source_dir" <<'PY' | gpg --no-options --homedir "$private_home" --batch --yes --no-symkey-cache --pinentry-mode loopback --passphrase-fd 3 --cipher-algo AES256 --s2k-count 65011712 --compress-algo none --output "$work/copia.gpg" --symmetric 3<<<"$phrase"
import fcntl
import hashlib
import io
import json
import os
from pathlib import Path
import stat
import sys
import tarfile

root = Path(sys.argv[1])
db = root / "yeff.mv.db"
if db.is_symlink() or not db.is_file() or not db.stat().st_size or (root / "yeff.lock.db").exists():
    sys.exit("No hay una base local válida o todavía existe el archivo de bloqueo de H2.")


def scan(folder):
    result = {}
    for path in sorted(folder.iterdir()):
        info = path.lstat()
        mode = info.st_mode
        if not (stat.S_ISDIR(mode) or (stat.S_ISREG(mode) and info.st_nlink == 1)):
            sys.exit("Se rechazó un enlace o archivo especial en la carpeta de datos.")
        result[path] = (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, mode)
        if stat.S_ISDIR(mode):
            result.update(scan(path))
    return result


class Digested:
    def __init__(self, source):
        self.source = source
        self.digest = hashlib.sha256()

    def read(self, size):
        chunk = self.source.read(size)
        self.digest.update(chunk)
        return chunk


with db.open("rb") as locked:
    try:
        fcntl.lockf(locked, fcntl.LOCK_SH | fcntl.LOCK_NB)
    except OSError:
        sys.exit("No se pudo bloquear la base. Detené la aplicación y volvé a intentar.")
    snapshot = scan(root)
    manifest = {}
    with tarfile.open(fileobj=sys.stdout.buffer, mode="w|", format=tarfile.PAX_FORMAT) as archive:
        for path, (device, inode, size, modified, mode) in snapshot.items():
            name = "data/" + path.relative_to(root).as_posix()
            entry = tarfile.TarInfo(name)
            entry.mtime = modified // 1_000_000_000
            if stat.S_ISDIR(mode):
                entry.type = tarfile.DIRTYPE
                entry.mode = 0o700
                archive.addfile(entry)
                manifest[name] = None
                continue
            entry.size, entry.mode = size, 0o600
            source = locked if path == db else os.fdopen(os.open(path, os.O_RDONLY | os.O_NOFOLLOW), "rb")
            try:
                opened = os.fstat(source.fileno())
                if (opened.st_dev, opened.st_ino) != (device, inode):
                    sys.exit("La carpeta cambió durante el respaldo.")
                reader = Digested(source)
                archive.addfile(entry, reader)
                manifest[name] = [size, reader.digest.hexdigest()]
            finally:
                if source is not locked:
                    source.close()
        if snapshot != scan(root):
            sys.exit("Cambios durante la lectura. Comprobá que el servidor esté detenido.")
        raw = json.dumps(manifest, sort_keys=True).encode()
        entry = tarfile.TarInfo("yeff-integridad-v1.json")
        entry.size, entry.mode = len(raw), 0o600
        archive.addfile(entry, io.BytesIO(raw))
PY

# Verificar con el mismo mecanismo de la restauración antes de crear el nombre definitivo.
bash "$scripts/restaurar.sh" --verificar "$work/copia.gpg" <<<"$phrase"
unset phrase
ln -T -- "$work/copia.gpg" "$destination"
printf 'Respaldo cifrado y verificado en %s\n' "$destination"
