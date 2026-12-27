#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
bash scripts/compilar.sh
cd frontend
if [[ -z ${CHROMIUM_PATH:-} ]]; then
  npx playwright install chromium --only-shell
fi
npm run e2e
