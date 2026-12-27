#!/usr/bin/env bash
# Solo restaura en una carpeta nueva. El modo --verificar no materializa los datos.
set +x
set -euo pipefail
umask 077
unset phrase repeated
fail() { printf '%s\n' "$1" >&2; exit 1; }
[[ $# == 2 ]] || fail 'Uso: bash scripts/restaurar.sh COPIA.gpg CARPETA_NUEVA o bash scripts/restaurar.sh --verificar COPIA.gpg'
for cmd in gpg gpgconf python3 realpath mktemp; do
  command -v "$cmd" >/dev/null || fail "Falta $cmd."
done
destination=""
if [[ "$1" == --verificar ]]; then
  archive="$2"
  parent=/tmp
else
  archive="$1"
  [[ -n "$2" && ! -e "$2" && ! -L "$2" ]] || fail 'Usá una carpeta nueva. Nunca se sobrescriben los datos.'
  destination=$(realpath -m -- "$2")
  parent=$(dirname -- "$destination")
  [[ -d "$parent" && ! -e "$destination" ]] || fail 'La carpeta padre debe existir y el destino debe ser nuevo.'
fi
[[ -f "$archive" && -s "$archive" && ! -L "$archive" ]] || fail 'El respaldo no existe, está vacío o es un enlace.'
archive=$(realpath -e -- "$archive")
work=$(mktemp -d -- "$parent/.yeff-restaurar.XXXXXXXX")
private_home=""
cleanup() {
  unset phrase
  if [[ -n "${private_home:-}" ]]; then
    gpgconf --homedir "$private_home" --kill gpg-agent >/dev/null 2>&1 || true
    rm -rf -- "$private_home"
  fi
  rm -rf -- "$work"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
private_home=$(mktemp -d /tmp/yeff-descifrar.XXXXXXXX)
if [[ -t 0 ]]; then
  IFS= read -rs -p 'Frase de respaldo: ' phrase
  printf '\n'
else
  IFS= read -r phrase || fail 'Falta la frase de respaldo.'
fi
[[ -n "$phrase" ]] || fail 'La frase no puede estar vacía.'

# Se descifra por un flujo privado. No se confía en propietarios, rutas o permisos del tar.
gpg --no-options --homedir "$private_home" --batch --no-auto-key-retrieve --no-symkey-cache \
    --pinentry-mode loopback --passphrase-fd 3 --status-fd 4 --output - --decrypt "$archive" \
    3<<<"$phrase" 4>"$work/estado" |
  python3 -I /dev/fd/5 "$work" "$archive" "$destination" >"$work/resumen" 5<<'PY'
import hashlib
import json
from pathlib import Path
import sys
import tarfile

root = Path(sys.argv[1]) / "data"
limit = Path(sys.argv[2]).stat().st_size
write = bool(sys.argv[3])
if write:
    root.mkdir(mode=0o700)
seen = {}
expected = None
size = 0
try:
    with tarfile.open(fileobj=sys.stdin.buffer, mode="r|") as archive:
        for entry in archive:
            name = entry.name
            if expected is not None or name in seen:
                sys.exit("Respaldo rechazado por entradas duplicadas o fuera de orden.")
            size += entry.size
            if entry.size < 0 or size > limit:
                sys.exit("El tamaño de la copia no concuerda con el formato.")
            if name == "yeff-integridad-v1.json":
                if entry.type != tarfile.REGTYPE or entry.size > 64 * 1024 * 1024:
                    sys.exit("Manifiesto de integridad inválido.")
                expected = json.load(archive.extractfile(entry))
                continue
            parts = name.split("/")
            if (len(parts) < 2 or parts[0] != "data" or any(p in ("", ".", "..") for p in parts)
                    or "\\" in name or entry.type not in (tarfile.DIRTYPE, tarfile.REGTYPE)):
                sys.exit("Ruta o tipo de archivo no permitido en el respaldo.")
            path = root.joinpath(*parts[1:])
            if entry.isdir():
                if write:
                    path.mkdir(mode=0o700)
                seen[name] = None
                continue
            digest = hashlib.sha256()
            output = path.open("xb") if write else None
            try:
                with archive.extractfile(entry) as source:
                    while chunk := source.read(1024 * 1024):
                        digest.update(chunk)
                        if output:
                            output.write(chunk)
            finally:
                if output:
                    output.close()
            seen[name] = [entry.size, digest.hexdigest()]
    # Permitir que GnuPG termine de verificar el mensaje completo.
    while sys.stdin.buffer.read(1024 * 1024):
        pass
    if expected != seen or not seen.get("data/yeff.mv.db") or seen["data/yeff.mv.db"][0] < 1:
        sys.exit("Integridad fallida o falta la base H2.")
    print("Archivos verificados:", sum(value is not None for value in seen.values()))
except (OSError, tarfile.TarError, ValueError, EOFError):
    sys.exit("No se pudo leer o validar el contenido del respaldo.")
PY
unset phrase
grep -q '^\[GNUPG:\] DECRYPTION_OKAY$' "$work/estado" || fail 'El descifrado no terminó correctamente.'
grep -q '^\[GNUPG:\] GOODMDC$' "$work/estado" || fail 'Falta la verificación de integridad de GnuPG.'
cat -- "$work/resumen"
if [[ -n "$destination" ]]; then
  mv -T -n -- "$work/data" "$destination"
  [[ ! -d "$work/data" ]] || fail 'El destino ya existe. No se sobrescribió.'
  printf 'Restauración verificada en %s\n' "$destination"
else
  printf 'Copia cifrada íntegra.\n'
fi
