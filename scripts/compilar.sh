#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
(cd frontend && npm ci && npm test && npm run build)
(cd backend && mvn -B -ntp clean package)
echo 'Compilación lista. Iniciá con bash scripts/iniciar.sh.'
