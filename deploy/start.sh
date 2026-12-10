#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ ! -f .env || ! -f backend/ruoyi-admin/target/ruoyi-admin.jar ]]; then
  printf '%s\n' '请先构建后端并执行 deploy/setup.sh。' >&2
  exit 2
fi
set -a
source .env
set +a

BYPASS_ENABLED=0
FACE_ENABLED=0
LINKED_FACE_URL=
LINKED_BYPASS_URL=
stop_profile=
case "${1:-}" in
  bypass) BYPASS_ENABLED=1; profiles=(--profile bypass); stop_profile=face ;;
  face) FACE_ENABLED=1; profiles=(--profile face); stop_profile=bypass ;;
  both)
    BYPASS_ENABLED=1; FACE_ENABLED=1
    LINKED_FACE_URL=http://face:8180
    LINKED_BYPASS_URL=http://bypass:8180
    profiles=(--profile bypass --profile face)
    ;;
  *) printf '用法：%s bypass|face|both\n' "$0" >&2; exit 2 ;;
esac
PUBLIC_SCHEME="${PUBLIC_ORIGIN%%:*}"
TRAFFIC_SECURE_COOKIES=false
if [[ "$PUBLIC_SCHEME" == https ]]; then TRAFFIC_SECURE_COOKIES=true; fi
export BYPASS_ENABLED FACE_ENABLED LINKED_FACE_URL LINKED_BYPASS_URL PUBLIC_SCHEME TRAFFIC_SECURE_COOKIES

umask 077
mkdir -p deploy/local
python3 deploy/render.py
if [[ -n "$stop_profile" ]]; then
  docker compose --profile "$stop_profile" stop "$stop_profile"
fi
docker compose "${profiles[@]}" up -d
