#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
if [[ -e .env ]]; then
  printf '%s\n' '.env 已存在，保留当前配置。'
  exit 0
fi
case "${1:-}" in ""|--demo) ;; *) printf '用法：%s [--demo]\n' "$0" >&2; exit 2 ;; esac
TRAFFIC_SETUP_DEMO=0
if [[ "${1:-}" == --demo ]]; then TRAFFIC_SETUP_DEMO=1; fi
export TRAFFIC_SETUP_DEMO
python3 - <<'PY'
from os import environ
from pathlib import Path
from secrets import token_hex
keys = ['MYSQL_ROOT_PASSWORD', 'BYPASS_DB_PASSWORD', 'FACE_DB_PASSWORD', 'REDIS_PASSWORD',
        'DETECTION_KEY', 'TASK_KEY', 'RESULT_KEY', 'IMAGE_KEY', 'BYPASS_OIDC_SECRET',
        'FACE_OIDC_SECRET', 'BYPASS_JWT_SECRET', 'FACE_JWT_SECRET', 'MONITOR_PASSWORD',
        'DEMO_PASSWORD']
lines = [f'{key}={token_hex(32)}' for key in keys]
lines.extend(('PUBLIC_ORIGIN=http://localhost:3000', 'HTTP_PORT=3000', 'BIND_ADDRESS=127.0.0.1',
              'TRAFFIC_DEMO=' + environ['TRAFFIC_SETUP_DEMO'], 'CONFIDENCE_THRESHOLD=0.85',
              'ALGORITHM_URL=', 'ALGORITHM_KEY=', 'PRIMARY_URL=', 'PRIMARY_KEY='))
with Path('.env').open('x') as output:
    output.write('\n'.join(lines) + '\n')
PY
printf '%s\n' '已创建 .env。'
