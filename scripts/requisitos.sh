#!/usr/bin/env bash
# Diagnóstico local. No instala paquetes, inicia servicios ni lee archivos .env.
set -uo pipefail
export LC_ALL=C

# Leer solo los campos necesarios, sin ejecutar el contenido del archivo.
base_sistema() {
  local archivo clave valor id='' familias='' ubuntu='' origen=''
  for archivo in "$@"; do
    [[ -r $archivo ]] || continue
    while IFS='=' read -r clave valor; do
      valor=${valor//\"/}
      valor=${valor//\'/}
      case $clave in
        ID) id=$valor ;;
        ID_LIKE) familias=$valor ;;
        UBUNTU_CODENAME) ubuntu=$valor ;;
        DISTRIB_ID) origen=$valor ;;
      esac
    done < "$archivo"
  done
  case "$id" in
    ubuntu) echo Ubuntu ;;
    debian) echo Debian ;;
    linuxmint|lmde)
      if [[ $origen == Debian || $id == lmde ]]; then
        echo 'Debian (LMDE)'
      elif [[ $origen == Ubuntu || -n $ubuntu || " $familias " == *' ubuntu '* ]]; then
        echo 'Ubuntu (Linux Mint)'
      elif [[ " $familias " == *' debian '* ]]; then
        echo 'Debian (LMDE)'
      else
        echo 'sin identificar'
      fi ;;
    *) echo 'sin identificar' ;;
  esac
}

paquetes() {
  echo
  echo 'Paquetes según la caché de APT. Revisá el origen antes de instalar.'
  if ! command -v apt-cache >/dev/null; then
    echo 'No se encontró apt-cache. Se omite esta consulta.'
    return
  fi
  local politica
  politica=$(apt-cache policy git docker.io docker-cli docker-compose-v2 docker-compose docker-buildx \
    docker-ce docker-ce-cli containerd.io docker-compose-plugin docker-buildx-plugin \
    openjdk-21-jdk maven nodejs npm 2>/dev/null) || politica=''
  if [[ -z $politica ]]; then
    echo 'No se pudo consultar la caché. Revisá el Gestor de actualizaciones.'
    return
  fi
  # Se omiten las URL de las fuentes, que podrían ser privadas.
  awk '
    /^[^[:space:]]+:/ {pkg=$1; sub(/:.*/, "", pkg)}
    $1=="Installed:" {inst[pkg]=$2}
    $1=="Candidate:" {cand[pkg]=$2}
    function grupo(titulo, lista,  n,i,p,a,v) {
      print titulo
      n=split(lista,a," ")
      for (i=1;i<=n;i++) {
        p=a[i]
        v=cand[p]
        printf "  %-23s %s",p,(v=="" || v=="(none)") ? "sin candidato" : v
        if (inst[p]!="" && inst[p]!="(none)") printf " (instalado %s)",inst[p]
        sub(/^[0-9]+:/,"",v)
        if (p=="docker-compose" && v~/^1[.]/) printf " · v1 no sirve"
        print ""
      }
    }
    END {
      grupo("Sistema", "git docker.io docker-cli docker-buildx docker-compose-v2 docker-compose")
      grupo("Docker CE (familia alternativa)", "docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin")
      grupo("Compilación sin Docker", "openjdk-21-jdk maven nodejs npm")
    }' <<< "$politica"
  echo 'Usá una sola familia de paquetes de Docker. Verificá las versiones instaladas arriba.'
}

revisar_docker() {
  local version host motor listo=0
  if ! docker --version >/dev/null 2>&1; then
    echo 'Falta el cliente de Docker o no se pudo ejecutar.'
    return 1
  fi
  # Un contexto remoto enviaría la compilación y guardaría los datos fuera del equipo.
  host=${DOCKER_HOST:-}
  if [[ -n ${DOCKER_CONTEXT:-} || -z $host ]]; then
    host=$(docker context inspect --format '{{(index .Endpoints "docker").Host}}' 2>/dev/null) || host=''
  fi
  if [[ $host != unix:///* ]]; then
    echo 'No se confirmó un socket local de Docker. Revisá docker context ls y DOCKER_HOST.'
    return 1
  fi
  version=$(docker compose version --short 2>/dev/null) || version=''
  if [[ $version =~ ^v?([0-9]+)\. ]] && (( BASH_REMATCH[1] >= 2 )); then
    echo "Compose $version disponible."
  else
    echo 'Falta docker compose v2 o superior. El antiguo docker-compose v1 no sirve.'
    listo=1
  fi
  if docker buildx version >/dev/null 2>&1; then
    echo 'Buildx disponible.'
  else
    echo 'Falta Buildx para compilar la imagen.'
    listo=1
  fi
  if motor=$(timeout 10s docker info --format '{{.ServerVersion}}' 2>&1); then
    echo 'Docker Engine accesible con este usuario.'
  elif [[ $motor == *'permission denied'* ]]; then
    echo 'Permiso denegado por Docker. Revisá los permisos con quien administra el equipo.'
    listo=1
  else
    echo 'Docker Engine no responde. Revisá el servicio y el contexto.'
    listo=1
  fi
  return "$listo"
}

java21() {
  "$1" -version 2>&1 | grep -E 'version "21([."]|$)' >/dev/null
}

revisar_local() {
  local jar=backend/target/yeff.jar reciente maven node listo=0
  if [[ -n ${JAVA_HOME:-} ]] && java21 "$JAVA_HOME/bin/java"; then
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
  if java21 java && [[ -s $jar ]] && reciente=$(find backend/pom.xml backend/src/main frontend/src \
    frontend/public frontend/index.html frontend/*.json frontend/*.ts -newer "$jar" -print -quit 2>/dev/null) &&
    [[ -z $reciente ]]; then
    echo 'Java 21 y ejecutable actualizado. No hace falta recompilar.'
    return 0
  fi
  if ! java21 java || ! javac -version 2>&1 | grep -E 'javac 21([.]|$)' >/dev/null; then
    echo 'Falta JDK 21 con java y javac.'
    listo=1
  fi
  maven=$(mvn -v 2>/dev/null) || maven=''
  if ! [[ $maven =~ Apache[[:space:]]Maven[[:space:]]([0-9]+)\.([0-9]+) ]] ||
     ! (( BASH_REMATCH[1] > 3 || (BASH_REMATCH[1] == 3 && BASH_REMATCH[2] >= 9) )); then
    echo 'Falta Maven 3.9 o superior.'
    listo=1
  elif ! [[ $maven =~ Java[[:space:]]version:[[:space:]]21([.,]|$) ]]; then
    echo 'Revisá JAVA_HOME. Maven debe usar Java 21.'
    listo=1
  fi
  node=$(node --version 2>/dev/null) || node=''
  if ! [[ $node =~ ^v([0-9]+)\.([0-9]+)\. ]] ||
     ! (( BASH_REMATCH[1] >= 24 || (BASH_REMATCH[1] == 22 && BASH_REMATCH[2] >= 12) )); then
    echo 'Falta Node.js 24 o compatible.'
    listo=1
  fi
  if ! npm --version >/dev/null 2>&1; then
    echo 'Falta npm.'
    listo=1
  fi
  return "$listo"
}

diagnostico() {
  local docker_ok=0 local_ok=0
  echo "Base detectada — $(base_sistema "$@")"
  if git --version 2>/dev/null; then
    if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
      echo "Rama actual — $(git branch --show-current 2>/dev/null || true)"
    else
      echo 'Copia sin historial de Git. Para actualizar con git pull necesitás un clon.'
    fi
  else
    echo 'Falta Git para clonar o actualizar el proyecto.'
  fi
  printf '\nRuta con Docker\n'
  if revisar_docker; then docker_ok=1; fi
  printf '\nRuta sin Docker\n'
  if revisar_local; then local_ok=1; echo 'Requisitos locales completos.'; fi
  paquetes
  printf '\nResultado · consultá docs/instalacion.md\n'
  if (( docker_ok )); then echo 'Docker listo. Ejecutá bash iniciar.sh --docker'; fi
  if (( local_ok )); then echo 'Java listo. Ejecutá bash iniciar.sh --local'; fi
  if (( !docker_ok && !local_ok )); then
    echo 'Completá los requisitos de una de las dos rutas y repetí el diagnóstico.'
    return 1
  fi
  echo 'Elegí siempre el mismo modo para conservar el acceso a tus datos.'
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
  cd -- "$(dirname -- "$0")/.." || exit 1
  diagnostico /etc/os-release /etc/upstream-release/lsb-release
fi
