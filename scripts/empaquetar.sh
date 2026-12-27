#!/usr/bin/env bash
set -euo pipefail
cd -P -- "$(dirname -- "$0")/.."

fail() { echo "$1" >&2; exit 1; }
jar=backend/target/yeff.jar
bank=frontend/public/banco-1.enc
files=(
  deploy.sh
  deploy/{academia.conf,compose.yaml,Runtime.Dockerfile}
  docs/{manual,despliegue,acceso,respaldo,04-api}.md
  scripts/{respaldo,restaurar}.sh
)
for file in "$jar" "$bank" scripts/iniciar.sh "${files[@]}"; do
  [[ -s $file && -f $file && $(realpath -- "$file") == "$PWD/$file" ]] ||
    fail "Falta un archivo regular del proyecto o hay un enlace en su ruta: $file"
done

unzip -p "$jar" BOOT-INF/classes/static/banco-1.enc | cmp -s - "$bank" ||
  fail 'El JAR no contiene el banco cifrado de esta versión.'
if unzip -Z1 "$jar" | grep -Ei '(^|/)(\.env(\..*)?|clave-.*|bloque.*\.json|banco.*\.json|Guia-docente\.md|.*\.(key|pem|p12|jks|db|csv|gpg|mp4))$' >/dev/null; then
  fail 'El JAR contiene un archivo privado. Revisá los recursos de la compilación.'
fi

[[ ! -L dist && ! -L dist/yeff && ! -e dist/yeff/data ]] ||
  fail 'Se necesita una carpeta de compilación sin enlaces ni datos de la academia.'
if [[ -e dist/yeff ]]; then
  # Reemplazar solo una compilación nuestra sin cambios ni archivos adicionales.
  (
    cd dist/yeff
    [[ -f SHA256SUMS && ! -L SHA256SUMS ]] || exit 1
    sha256sum --check --quiet SHA256SUMS || exit 1
    diff <(awk '{print $2}' SHA256SUMS | sort) <(find . ! -type d ! -path ./SHA256SUMS -printf '%P\n' | sort)
  ) || fail 'Conservá los archivos de dist/yeff fuera del proyecto antes de recompilar.'
fi
mkdir -p dist
stage=$(mktemp -d dist/.yeff.XXXXXXXX)
trap 'rm -rf -- "$stage"' EXIT
cp -- "$jar" scripts/iniciar.sh "$stage/"
cp --parents -- "${files[@]}" "$stage/"
(
  cd "$stage"
  sha256sum yeff.jar iniciar.sh deploy.sh deploy/* docs/* scripts/* > SHA256SUMS
)
rm -rf -- dist/yeff
mv -- "$stage" dist/yeff
echo 'Paquete de despliegue listo en dist/yeff/.'
