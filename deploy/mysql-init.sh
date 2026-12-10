#!/usr/bin/env bash
set -euo pipefail
sql_directory="${TRAFFIC_SQL_DIR:-/traffic-init}"

for service in bypass face; do
  case "$service" in
    bypass) password="$BYPASS_DB_PASSWORD"; read_perm=traffic:warning:list; edit_perm=traffic:warning:review ;;
    face) password="$FACE_DB_PASSWORD"; read_perm=traffic:face:list; edit_perm=traffic:face:retry ;;
  esac
  [[ "$password" =~ ^[0-9a-f]{32,}$ ]]
  db="traffic_${service}"
  mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" <<SQL
CREATE DATABASE $db CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER '$db'@'%' IDENTIFIED BY '$password';
GRANT SELECT, INSERT, UPDATE, DELETE ON $db.* TO '$db'@'%';
SQL
  mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" "$db" < "$sql_directory/ruoyi.sql"
  mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" "$db" < "$sql_directory/schema.sql"
  demo=0
  issuer=
  if [[ "${TRAFFIC_DEMO:-0}" == 1 ]]; then
    demo=1
    issuer="$PUBLIC_ORIGIN/sso/realms/traffic"
    [[ "$issuer" =~ ^https?://[a-zA-Z0-9.:-]+/sso/realms/traffic$ ]]
  fi
  {
    cat <<SQL
SET @traffic_read_perm = '$read_perm', @traffic_edit_perm = '$edit_perm',
    @traffic_demo = $demo, @traffic_oidc_issuer = '$issuer';
SQL
    cat "$sql_directory/traffic-seed.sql"
  } | mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" "$db"
done
