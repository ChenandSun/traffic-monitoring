#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ "${1:-}" != --frontend-only ]]; then
  (cd backend && mvn -pl ruoyi-admin -am -DskipTests package)
fi
cd frontend
npm ci
for system in bypass face; do
  case "$system" in bypass) title='绕行预警系统';; face) title='车脸识别系统';; esac
  VITE_TRAFFIC_SYSTEM="$system" VITE_APP_TITLE="$title" VITE_APP_LOGO_TITLE="$title" \
    VITE_APP_CONTEXT_PATH="/$system/" VITE_APP_BASE_API="/$system/api" VITE_APP_SSE=false \
    VITE_APP_ENCRYPT=false VITE_BUILD_COMPRESS=none npm run build:prod -- --outDir "dist-deploy/$system"
  chmod -R a+rX "dist-deploy/$system"
done
