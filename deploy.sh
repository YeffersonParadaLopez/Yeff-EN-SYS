#!/usr/bin/env bash
# Lanzador de Linux. Los secretos y datos persistentes viven fuera de Git.
set +x
set -euo pipefail
umask 077
cd -P -- "$(dirname -- "$0")"
fail() { printf '%s\n' "$*" >&2; exit 1; }
usage() {
  cat <<'HELP'
bash deploy.sh ensayo       Prueba aislada en 127.0.0.1 con certificado temporal y H2.
bash deploy.sh configurar   Prepara un directorio privado para un servidor nuevo.
bash deploy.sh verificar    Valida configuración, certificados y proxy sin publicar.
bash deploy.sh desplegar    Inicia o actualiza el servidor HTTPS con Oracle.
bash deploy.sh estado       Muestra el estado de los contenedores instalados.
bash deploy.sh recargar     Valida y recarga el certificado vigente en Nginx.
HELP
}
mode=${1:-ayuda}
case "$mode" in
  ayuda|-h|--help) usage; exit 0 ;;
  configurar|verificar|desplegar|estado|recargar|ensayo) ;;
  *) usage >&2; exit 2 ;;
esac
[[ $# == 1 ]] || fail 'No pases secretos por argumentos.'
root=$(realpath -m -- "${YEFF_HOME:-$HOME/.config/yeff}")
[[ "$root" != / && "$root/" != "$PWD/"* && "$root" != *:* && "$root" != *$'\n'* ]] ||
  fail 'Elegí una carpeta privada fuera del proyecto mediante YEFF_HOME.'
project=yeff-produccion
http=0.0.0.0:80
https=0.0.0.0:443
uid=$(id -u)
gid=$(id -g)
if [[ "$uid" == 0 ]]; then uid=10001; gid=10001; fi

check_domain() {
  [[ "$1" =~ ^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$ && ${#1} -le 253 ]] ||
    fail 'Indicá un nombre de dominio válido en minúsculas, sin https, ruta ni puerto.'
}
check_url() {
  local url=${1,,} easy host service
  easy='^jdbc:oracle:thin:@tcps://[a-z0-9][a-z0-9.-]*(:[0-9]{1,5})?/[a-z0-9_.$-]+(\?[^@[:space:]]+)?$'
  host='\(host=[a-z0-9][a-z0-9.-]*\)'
  service='\(service_name=[a-z0-9_.$-]+\)'
  [[ "$url" =~ $easy ||
     ( "$url" == jdbc:oracle:thin:@\(description=*\) && "$url" == *'(protocol=tcps)'* &&
       "$url" != *'(protocol=tcp)'* && "$url" =~ $host && "$url" =~ $service ) ]] ||
    fail 'Indicá la URL JDBC Thin con TCPS, host y servicio de Oracle. Omití las credenciales y los espacios.'
  [[ "$url" != *[[:space:]]* && "$url" != *password=* && "$url" != *'user='* &&
     ! "$url" =~ (ssl|tls)_server_dn_match=(false|no|off|0) ]] ||
    fail 'Revisá la conexión TCPS. Conservá la validación de identidad del servidor.'
}
make_private_tree() {
  mkdir -m 700 -p -- "$root"/{data,secretos,tls}
  mkdir -m 755 -p -- "$root/acme"
}
own_app_files() {
  if (( EUID == 0 )); then
    chown "$uid:$gid" "$root/data" "$root/secretos" "$root"/secretos/*
  fi
}
prompt_private() {
  local value
  IFS= read -rs -p "$1 " value || exit 1
  printf '\n' >&2
  [[ "$value" =~ [^[:space:]] ]] || fail 'Falta un valor necesario.'
  printf '%s' "$value" > "$root/secretos/$2"
}
configure() {
  [[ ! -e $root ]] || fail "Ya existe $root. Conservá esa configuración y actualizá solo los archivos necesarios."
  read -r -p 'Dominio de la academia (sin https) ' domain
  check_domain "$domain"
  IFS= read -rs -p 'URL JDBC Thin con TCPS de Oracle ' url
  printf '\n'
  check_url "$url"
  read -r -p 'Usuario del esquema Oracle de la academia ' dbuser
  [[ "$dbuser" =~ ^[a-zA-Z][a-zA-Z0-9_#$]*$ && ! "${dbuser,,}" =~ ^(sys|system|admin)$ ]] ||
    fail 'Usá el nombre de un esquema dedicado, sin privilegios de administración.'
  IFS= read -rs -p 'Contraseña inicial para profesor, de 12 a 128 caracteres ' initial
  printf '\n'
  IFS= read -rs -p 'Repetí la contraseña de profesor ' repeat
  printf '\n'
  [[ ${#initial} -ge 12 && ${#initial} -le 128 && "$initial" == "$repeat" && "$initial" =~ [^[:space:]] ]] ||
    fail 'Comprobá la longitud y que ambas contraseñas coincidan.'
  # Crear con nombre temporal y publicar solo una configuración completa.
  local target=$root
  mkdir -p -- "$(dirname -- "$target")"
  root=$(mktemp -d -- "$target.nuevo.XXXXXXXX")
  trap 'rm -rf -- "$root"' EXIT
  make_private_tree
  printf '%s\n' "$domain" > "$root/dominio"
  printf '%s' "$url" > "$root/secretos/YEFF_DB_URL"
  printf '%s' "$dbuser" > "$root/secretos/YEFF_DB_USERNAME"
  printf '%s' "$initial" > "$root/secretos/YEFF_ADMIN_PASSWORD"
  unset initial repeat
  prompt_private 'Contraseña de Oracle' YEFF_DB_PASSWORD
  read -r -p 'ID de biblioteca Bunny Stream, Enter para videos en disco ' library
  if [[ -n "$library" ]]; then
    [[ "$library" =~ ^[0-9]+$ ]] || fail 'El ID de biblioteca debe ser numérico.'
    printf '%s' "$library" > "$root/secretos/yeff.bunny.library"
    prompt_private 'Clave API de Bunny Stream' yeff.bunny.key
    prompt_private 'Clave de firma del reproductor' yeff.bunny.token
  fi
  own_app_files
  mv -Tn -- "$root" "$target"
  [[ ! -e "$root" ]] || fail 'Otro proceso creó el destino. No se sobrescribió.'
  trap - EXIT
  printf 'Configuración guardada en %s. Colocá fullchain.pem y privkey.pem en tls/ y ejecutá bash deploy.sh verificar.\n' "$target"
}
if [[ "$mode" == configurar ]]; then configure; exit 0; fi

for cmd in docker curl openssl; do command -v "$cmd" >/dev/null || fail "Falta $cmd."; done
engine=${DOCKER_HOST:-}
if [[ -n ${DOCKER_CONTEXT:-} || -z $engine ]]; then
  engine=$(docker context inspect --format '{{(index .Endpoints "docker").Host}}')
fi
[[ "$engine" == unix:///* ]] || fail 'Ejecutá este comando en el propio servidor con un motor de Docker local.'
version=$(docker compose version --short)
[[ "$version" =~ ^v?([0-9]+)\.([0-9]+) ]] && (( BASH_REMATCH[1] > 2 || (BASH_REMATCH[1] == 2 && BASH_REMATCH[2] >= 17) )) ||
  fail 'Actualizá Docker Compose a 2.17 o posterior.'
docker buildx version >/dev/null || fail 'Falta Docker Buildx.'
docker info >/dev/null || fail 'Revisá el acceso a Docker Engine.'
if [[ -f yeff.jar ]]; then
  [[ -f SHA256SUMS ]] && sha256sum --check --quiet SHA256SUMS || fail 'Faltan archivos o la verificación del paquete falló.'
  revision=$(sha256sum yeff.jar | cut -c1-16)
else
  [[ -s Dockerfile ]] || fail 'Ejecutá desde la copia de Git o el paquete compilado.'
  revision=$(git rev-parse --short=16 HEAD)
fi
image="yeff-local:$revision"
flags=(-f "$PWD/deploy/compose.yaml")
compose() {
  YEFF_UID="$uid" YEFF_GID="$gid" YEFF_ROOT="$root" YEFF_IMAGE="$image" \
  YEFF_HTTP_BIND="$http" YEFF_HTTPS_BIND="$https" \
    docker compose --env-file /dev/null --project-name "$project" "${flags[@]}" "$@"
}
if [[ "$mode" == estado ]]; then compose ps; exit 0; fi

cert_options=()
cleanup_test() {
  if ! compose down --volumes >/dev/null 2>&1; then
    printf 'Revisá los contenedores temporales de %s. Docker no confirmó la limpieza.\n' "$project" >&2
  fi
  rm -rf -- "$root"
}
if [[ "$mode" == ensayo ]]; then
  root=$(mktemp -d -- /tmp/yeff-ensayo-XXXXXXXX)
  project="yeff-ensayo-$(openssl rand -hex 6)"
  http=127.0.0.1:18080
  https=127.0.0.1:18443
  domain=academia.test
  trap cleanup_test EXIT
  make_private_tree
  openssl rand -hex 24 | tr -d '\n' > "$root/secretos/YEFF_ADMIN_PASSWORD"
  own_app_files
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=$domain" -addext "subjectAltName=DNS:$domain" \
    -out "$root/tls/fullchain.pem" -keyout "$root/tls/privkey.pem" 2>/dev/null
  cert_options=(--cacert "$root/tls/fullchain.pem")
  printf 'services:\n  academia:\n    environment:\n      SPRING_PROFILES_ACTIVE: local\n' > "$root/local.yaml"
  flags+=(-f "$root/local.yaml")
else
  [[ -f "$root/dominio" ]] || fail 'Falta la configuración. Ejecutá bash deploy.sh configurar en el servidor.'
  domain=$(<"$root/dominio")
  check_domain "$domain"
  [[ $(stat -c %a "$root") == 700 ]] || fail 'El directorio de configuración requiere permisos 700.'
  for key in YEFF_DB_URL YEFF_DB_USERNAME YEFF_DB_PASSWORD; do
    [[ -s "$root/secretos/$key" ]] || fail "Falta $key."
  done
  check_url "$(<"$root/secretos/YEFF_DB_URL")"
  for file in "$root"/secretos/*; do
    [[ -f "$file" && ! -L "$file" && $(stat -c %a "$file") == 600 ]] || fail 'Revisá los permisos de los archivos de secretos. Usá 600.'
  done
  if compgen -G "$root/secretos/yeff.bunny.*" >/dev/null; then
    for key in library key token; do [[ -s "$root/secretos/yeff.bunny.$key" ]] || fail 'Configuración de video incompleta.'; done
  fi
fi

cert="$root/tls/fullchain.pem"
key="$root/tls/privkey.pem"
[[ -s "$cert" && -s "$key" && ! -L "$cert" && ! -L "$key" ]] || fail 'Falta instalar el certificado y la clave en la carpeta tls.'
[[ $(stat -c %a "$key") == 600 ]] || fail 'La clave TLS requiere permisos 600.'
openssl x509 -in "$cert" -noout -checkend 0 >/dev/null || fail 'Certificado vencido o inválido.'
openssl x509 -in "$cert" -noout -checkhost "$domain" | grep -Fq 'does match certificate' || fail 'El certificado no corresponde al dominio.'
if [[ "$mode" != ensayo ]]; then
  openssl verify -purpose sslserver -verify_hostname "$domain" -untrusted "$cert" "$cert" >/dev/null ||
    fail 'No se validó la cadena del certificado.'
fi
certpub=$(openssl x509 -in "$cert" -pubkey -noout)
keypub=$(openssl pkey -in "$key" -passin pass: -pubout)
[[ -n "$certpub" && "$certpub" == "$keypub" ]] || fail 'El certificado y su clave no coinciden.'
if [[ "$mode" == recargar ]]; then
  compose exec -T proxy nginx -t
  compose exec -T proxy nginx -s reload
  exit 0
fi

# Probar un archivo nuevo sin cambiar el que está usando el servidor.
candidate=$(mktemp -- "$root/.proxy.XXXXXXXX")
if [[ "$mode" != ensayo ]]; then trap 'rm -f -- "$candidate"' EXIT; fi
sed -e 's@/etc/letsencrypt/live/academia.example.org/@/etc/yeff/tls/@g' \
    -e "s/academia\\.example\\.org/$domain/g" -e 's@127.0.0.1:8080@academia:8080@g' \
    deploy/academia.conf > "$candidate"
compose config -q
docker run --rm --network none --add-host academia:127.0.0.1 \
  -v "$candidate:/etc/nginx/conf.d/default.conf:ro" -v "$root/tls:/etc/yeff/tls:ro" \
  --entrypoint nginx nginx:stable-alpine -t
if [[ "$mode" == verificar ]]; then
  echo 'Configuración local válida. No se abrió ningún puerto ni se conectó Oracle.'
  exit 0
fi

if [[ -f yeff.jar ]]; then
  tar -cf - deploy/Runtime.Dockerfile yeff.jar | docker build -t "$image" -f deploy/Runtime.Dockerfile -
else
  docker build -t "$image" .
fi
mv -fT -- "$candidate" "$root/proxy.conf"
compose up -d --force-recreate --wait --wait-timeout 180
port=${https##*:}
probe() {
  curl --silent --show-error --fail --noproxy '*' --connect-timeout 3 --max-time 10 \
    --resolve "$domain:$port:127.0.0.1" "${cert_options[@]}" "https://$domain:$port/$1"
}
for _ in {1..20}; do
  if probe api/health/ready 2>/dev/null | grep -q '"UP"'; then break; fi
  sleep 1
done
probe api/health/ready | grep -q '"UP"' || fail 'El servicio no confirmó la conexión con la base.'
probe '' | grep -q 'id="root"' || fail 'No se encontró la interfaz web.'
probe api/auth/csrf | grep -q '"headerName"' || fail 'No se pudo iniciar el acceso a la academia.'
probe banco-1.enc >/dev/null || fail 'Falta el banco cifrado.'
if [[ "$mode" == ensayo ]]; then
  echo 'Ensayo correcto en localhost con HTTPS, base temporal, interfaz y banco cifrado.'
else
  printf 'Academia disponible en https://%s. Comprobá ahora el acceso desde otra red.\n' "$domain"
fi
