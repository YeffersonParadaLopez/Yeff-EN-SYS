#!/usr/bin/env bash
# Prueba el diagnóstico con programas simulados, sin acceder al motor ni a APT.
set -euo pipefail
umask 077
source "$(dirname -- "$0")/requisitos.sh"
temporal=$(mktemp -d)
trap 'rm -rf -- "$temporal"' EXIT
cd -- "$temporal"
unset JAVA_HOME DOCKER_CONTEXT DOCKER_HOST

cat > os <<'EOF'
ID=linuxmint
ID_LIKE="ubuntu debian"
VERSION_CODENAME=ejemplo
EOF

git() {
  case $1 in
    --version) echo 'git version 2.48' ;;
    branch) echo develop ;;
    rev-parse) return 0 ;;
    *) return 1 ;;
  esac
}
apt-cache() {
  [[ $1 == policy ]] || return 1
  cat <<'EOF'
docker-compose:
  Installed: (none)
  Candidate: 1:1.29.2-3
  Version table:
     1:1.29.2-3 500
        500 https://privado.invalid/
docker-buildx:
  Installed: (none)
  Candidate: 0.23.0
EOF
}
docker() {
  case $1 in
    --version) echo 'Docker version 27' ;;
    context) echo unix:///var/run/docker.sock ;;
    compose) echo "$compose" ;;
    buildx) [[ $buildx == si ]] ;;
    info)
      if [[ $estado_motor == permiso ]]; then
        echo 'permission denied, privado.invalid' >&2
        return 1
      fi
      [[ $estado_motor == activo ]] ;;
    *) return 1 ;;
  esac
}
timeout() { shift; "$@"; }
java() { echo 'openjdk version "21.0.7"' >&2; }
javac() { echo 'javac 21.0.7'; }
mvn() { printf 'Apache Maven %s\nJava version: %s.0.7\n' "$version_maven" "$jdk"; }
node() { echo "$nodejs"; }
npm() { echo 11; }

probar() {
  local esperado=$1 salida estado=0 texto
  shift
  salida=$(diagnostico os upstream) || estado=$?
  if [[ $estado != "$esperado" || $salida == *privado.invalid* ]]; then
    echo "Estado incorrecto o datos privados en la salida de $1" >&2
    exit 1
  fi
  for texto in "$@"; do
    if [[ $salida != *"$texto"* ]]; then
      echo "Faltó $texto en el resultado" >&2
      exit 1
    fi
  done
  echo "OK · $1"
}

compose=v2.32.0 buildx=si estado_motor=activo version_maven=3.8.8 jdk=21 nodejs=v24.0.0
probar 0 'Ubuntu (Linux Mint)' 'Docker listo' 'v1 no sirve' '0.23.0' 'sin candidato'
printf 'ID=linuxmint\nID_LIKE=debian\n' > os
compose=5.0.0
probar 0 'Debian (LMDE)' 'Docker listo'
compose=1.29.2
probar 1 'Falta docker compose v2' 'Falta Maven'
compose=v2.32.0 buildx=no
probar 1 'Falta Buildx'
buildx=si estado_motor=permiso
probar 1 'Permiso denegado'
estado_motor=apagado
probar 1 'Docker Engine no responde'
DOCKER_HOST=ssh://privado.invalid
probar 1 'No se confirmó un socket local'
unset DOCKER_HOST
version_maven=3.9.9 jdk=17
probar 1 'Revisá JAVA_HOME'
jdk=21 nodejs=v22.11.0
probar 1 'Falta Node.js'
nodejs=v24.0.0
probar 0 'Java listo'
mkdir -p backend/target backend/src/main frontend/src frontend/public
touch backend/pom.xml frontend/index.html frontend/package.json frontend/vite.config.ts
printf jar > backend/target/yeff.jar
version_maven=3.8.8
probar 0 'ejecutable actualizado'
