#!/usr/bin/env bash
# Desde un clon del repositorio. La carpeta data y el volumen de Docker son independientes.
set +x
set -euo pipefail
umask 077
cd -- "$(dirname -- "$0")"
mode=${1:---auto}
if (( $# > 1 )) || [[ "$mode" != --auto && "$mode" != --local && "$mode" != --docker ]]; then
  echo 'Uso: bash iniciar.sh [--local | --docker]' >&2
  exit 2
fi

jar=backend/target/yeff.jar
current_jar() {
  [[ -s "$jar" ]] || return 1
  local newer
  newer=$(find backend/pom.xml backend/src/main frontend/src frontend/public \
      frontend/index.html frontend/*.json frontend/*.ts -newer "$jar" -print -quit) || return 1
  [[ -z "$newer" ]]
}

java21() {
  "$1" -version 2>&1 | grep -E 'version "21([."]|$)' >/dev/null
}

if [[ "$mode" != --docker ]]; then
  if [[ -n "${JAVA_HOME:-}" ]] && java21 "$JAVA_HOME/bin/java"; then
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
  if java21 java && current_jar; then
    echo 'Ejecutable actualizado. Usando los datos locales de ./data.'
    exec bash scripts/iniciar.sh
  fi

  missing=()
  if ! java21 java || ! javac -version 2>&1 | grep -E 'javac 21([.]|$)' >/dev/null; then
    missing+=('JDK 21 con java y javac en PATH')
  fi
  maven=$(mvn -v 2>/dev/null || true)
  if ! [[ "$maven" =~ Apache[[:space:]]Maven[[:space:]]([0-9]+)\.([0-9]+) ]] ||
     ! (( BASH_REMATCH[1] > 3 || (BASH_REMATCH[1] == 3 && BASH_REMATCH[2] >= 9) )); then
    missing+=('Maven 3.9 o superior')
  elif ! [[ "$maven" =~ Java[[:space:]]version:[[:space:]]21([.,]|$) ]]; then
    missing+=('JAVA_HOME configurado para que Maven use Java 21')
  fi
  node_version=$(node --version 2>/dev/null || true)
  if ! [[ "$node_version" =~ ^v([0-9]+)\.([0-9]+)\. ]] ||
     ! (( BASH_REMATCH[1] >= 24 || (BASH_REMATCH[1] == 22 && BASH_REMATCH[2] >= 12) )); then
    missing+=('Node.js 22.12+ de la rama 22 o Node.js 24 en adelante')
  fi
  command -v npm >/dev/null || missing+=('npm')
  if (( ${#missing[@]} == 0 )); then
    echo 'Compilando y probando el proyecto. Los datos locales quedan en ./data.'
    bash scripts/compilar.sh
    exec bash scripts/iniciar.sh
  fi
  echo 'Para compilar en este equipo falta lo siguiente.' >&2
  printf '  • %s\n' "${missing[@]}" >&2
  [[ "$mode" != --local ]] || exit 1
fi

compose_version=$(docker compose version --short 2>/dev/null || true)
if ! [[ "$compose_version" =~ ^v?([0-9]+)\. ]] || (( BASH_REMATCH[1] < 2 )); then
  echo 'La alternativa requiere Docker con Compose v2 o superior.' >&2
  exit 1
fi
if [[ "$mode" == --auto && ( -e data || -L data ) ]]; then
  echo 'Encontré ./data. Docker usa otro volumen. Si querés usarlo, ejecutá bash iniciar.sh --docker.' >&2
  exit 1
fi
if ! docker info >/dev/null 2>&1; then
  echo 'No se pudo conectar con Docker. Comprobá que esté activo y que tu usuario tenga acceso.' >&2
  exit 1
fi
echo 'Modo Docker. Se usará el volumen academia-local, separado de ./data.'
echo 'Abrí http://127.0.0.1:8080 cuando termine el arranque. Ctrl+C detiene el servidor.'

# La frase se lee dentro del contenedor. Compose solo recibe el comando y el volumen conserva los datos.
export YEFF_ADMIN_PASSWORD=''
tty_options=()
if [[ ! -t 0 || ! -t 1 ]]; then tty_options=(-T); fi
exec docker compose -f compose.yaml run "${tty_options[@]}" --rm --build --service-ports --no-deps \
  --entrypoint /bin/bash academia -c '
    set -euo pipefail
    umask 077
    if [[ ! -s /app/data/yeff.mv.db ]]; then
      echo "Primer arranque. Usuario profesor."
      while true; do
        read -rs -p "Elegí una contraseña de 12 a 128 caracteres: " key
        printf "\n"
        if (( ${#key} < 12 || ${#key} > 128 )) || [[ ! "$key" =~ [^[:space:]] ]]; then
          echo "Revisá la longitud e incluí algún carácter que no sea espacio."
          continue
        fi
        read -rs -p "Repetí la contraseña: " repeated
        printf "\n"
        [[ "$key" == "$repeated" ]] && break
        echo "Las contraseñas no coinciden."
      done
      export YEFF_ADMIN_PASSWORD="$key"
      unset key repeated
    fi
    exec java -jar /app/yeff.jar --spring.profiles.active=local
  '
