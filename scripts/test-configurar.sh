#!/usr/bin/env bash
# Solo ejercita «configurar» con entradas ficticias. No usa Docker ni servicios externos.
set +x
set -euo pipefail
umask 077
cd -P -- "$(dirname -- "$0")/.."
tmp=$(mktemp -d /tmp/yeff-configurar-XXXXXXXX)
trap 'rm -rf -- "$tmp"' EXIT
export YEFF_HOME="$tmp/config"
dominio=academia.test
url=jdbc:oracle:thin:@tcps://oracle.test:1522/pruebas
profesor='Ficticia de prueba $1'
oracle='Esquema ficticio $2'
datos=("$dominio" "$url" ACADEMIA "$profesor" "$profesor")
fallar() { echo "Fallo en $caso. $*" >&2; exit 1; }

probar() {
  caso=$1
  local esperado=$2 salida estado=0
  shift 2
  salida=$(printf '%s\n' "$@" | bash deploy.sh configurar 2>&1) || estado=$?
  [[ $estado == "$esperado" ]] || fallar "Se obtuvo el código $estado."
  for secreto in "$profesor" "$oracle" "$2" firma-ficticia api-ficticia; do
    [[ $salida != *"$secreto"* ]] || fallar 'Apareció un dato privado en la salida.'
  done
  if compgen -G "$tmp/*.nuevo.*" >/dev/null; then fallar 'Quedaron temporales.'; fi
}

rechazar() {
  probar "$1" 1 "${@:2}"
  [[ ! -e $YEFF_HOME ]] || fallar 'Se publicó una configuración incompleta.'
  echo "OK · $caso"
}

comprobar_archivos() {
  local dir archivo secretos="$YEFF_HOME/secretos"
  for dir in "$YEFF_HOME" "$YEFF_HOME/data" "$YEFF_HOME/tls" "$secretos"; do
    [[ -d $dir && $(stat -c %a "$dir") == 700 ]] || fallar 'Se esperaba directorio privado 700.'
  done
  for archivo in "$YEFF_HOME/dominio" "$secretos"/*; do
    [[ -s $archivo && ! -L $archivo && $(stat -c %a "$archivo") == 600 ]] || fallar 'Se esperaba archivo privado 600.'
  done
  [[ $(<"$YEFF_HOME/dominio") == "$dominio" && $(<"$secretos/YEFF_DB_URL") == "$url" &&
     $(<"$secretos/YEFF_DB_USERNAME") == ACADEMIA && $(<"$secretos/YEFF_DB_PASSWORD") == "$oracle" &&
     $(<"$secretos/YEFF_ADMIN_PASSWORD") == "$profesor" ]] || fallar 'Valores incorrectos.'
}

probar 'configuración sin Bunny' 0 "${datos[@]}" "$oracle" ''
comprobar_archivos
[[ ! -e $YEFF_HOME/secretos/yeff.bunny.library ]] || fallar 'Se esperaba video local.'
echo "OK · $caso y permisos privados"
probar 'protección contra sobrescritura' 1 otra.test "$url" OTRO "$profesor" "$profesor" 'otra clave' ''
comprobar_archivos
echo "OK · $caso"

YEFF_HOME="$tmp/video"
probar 'configuración con Bunny' 0 "${datos[@]}" "$oracle" 1234 api-ficticia firma-ficticia
comprobar_archivos
[[ $(<"$YEFF_HOME/secretos/yeff.bunny.library") == 1234 &&
   $(<"$YEFF_HOME/secretos/yeff.bunny.key") == api-ficticia &&
   $(<"$YEFF_HOME/secretos/yeff.bunny.token") == firma-ficticia ]] || fallar 'Faltan valores de Bunny.'
echo "OK · $caso y permisos privados"

(
  YEFF_HOME="$tmp/descriptor"
  url='jdbc:oracle:thin:@(description=(address=(protocol=tcps)(port=1522)(host=oracle.test))(connect_data=(service_name=pruebas))(security=(ssl_server_dn_match=yes)))'
  probar 'descriptor de Oracle con TCPS' 0 "$dominio" "$url" "${datos[@]:2}" "$oracle" ''
  comprobar_archivos
  echo "OK · $caso"
)

YEFF_HOME="$tmp/invalida"
rechazar 'conexión TCP' "$dominio" "${url/tcps:/tcp:}" "${datos[@]:2}" "$oracle" ''
rechazar 'validación de identidad desactivada' "$dominio" "$url?ssl_server_dn_match=false" "${datos[@]:2}" "$oracle" ''
rechazar 'URL sin host' "$dominio" 'jdbc:oracle:thin:@tcps://' "${datos[@]:2}" "$oracle" ''
rechazar 'usuario dentro de la URL' "$dominio" 'jdbc:oracle:thin:@tcps://cuenta@oracle.test:1522/pruebas' "${datos[@]:2}" "$oracle" ''
rechazar 'dominio con ruta' "$dominio/curso" "${datos[@]:1}" "$oracle" ''
rechazar 'usuario administrativo' "$dominio" "$url" SYSTEM "$profesor" "$profesor" "$oracle" ''
rechazar 'contraseñas diferentes' "${datos[@]:0:4}" 'otra contraseña' "$oracle" ''
rechazar 'contraseña de Oracle vacía' "${datos[@]}" '   ' ''
rechazar 'biblioteca inválida' "${datos[@]}" "$oracle" abc api-ficticia firma-ficticia
rechazar 'lectura interrumpida' "${datos[@]}" "$oracle" 1234 api-ficticia
