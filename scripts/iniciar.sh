#!/usr/bin/env bash
set -euo pipefail
umask 077
cd -- "$(dirname -- "$0")"
if [ -f ./yeff.jar ]; then jar=./yeff.jar
else cd ..; jar=./backend/target/yeff.jar; fi
if [[ ! -f $jar ]]; then
  echo 'Falta el ejecutable. En el repositorio, ejecutá bash scripts/compilar.sh.'
  exit 1
fi
if ! command -v java >/dev/null || ! java -version 2>&1 | grep -Eq 'version "21([."]|$)'; then
  echo 'Se necesita Java 21. En Linux Mint buscá openjdk-21-jre en el Gestor de software.'
  echo 'Podés comprobarlo con java -version.'
  exit 1
fi
if [[ ! -s data/yeff.mv.db && -z ${YEFF_ADMIN_PASSWORD:-} ]]; then
  printf 'Primer arranque. Usuario: profesor\n'
  while true; do
    read -rs -p 'Elegí una contraseña local de 12 a 128 caracteres: ' key
    printf '\n'
    if (( ${#key} < 12 || ${#key} > 128 )) || [[ ! $key =~ [^[:space:]] ]]; then
      echo 'Revisá la longitud. Incluí al menos un carácter que no sea espacio.'
      continue
    fi
    read -rs -p 'Repetí la contraseña: ' confirmation
    printf '\n'
    if [[ $key == "$confirmation" ]]; then break; fi
    echo 'Las contraseñas no coinciden.'
  done
  export YEFF_ADMIN_PASSWORD="$key"
  unset key confirmation
fi
printf '\nYeff-EN-SYS · Desarrollo local\nAbrí http://127.0.0.1:8080 cuando termine el arranque.\nUsá la cuenta profesor. Para detener, presioná Ctrl+C.\n\n'
exec java -jar "$jar" --server.address=127.0.0.1 --server.port=8080 --spring.profiles.active=local
