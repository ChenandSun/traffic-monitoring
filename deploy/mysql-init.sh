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
  mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" "$db" <<SQL
UPDATE sys_user SET password = '';
INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status)
VALUES (810001, '现场操作员', 'traffic_operator', 10, '0');
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, menu_type, perms, icon)
VALUES (810010, '现场业务', 0, 0, 'traffic', NULL, 'M', '', 'monitor'),
       (810011, '任务队列', 810010, 1, 'queue', 'traffic/queue', 'C', 'traffic:queue:list', 'time-range'),
       (810012, '查看业务', 810010, 2, '', NULL, 'F', '$read_perm', '#'),
       (810013, '处理业务', 810010, 3, '', NULL, 'F', '$edit_perm', '#');
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (810001,810010),(810001,810011),(810001,810012),(810001,810013);
SQL
  if [[ "${TRAFFIC_DEMO:-0}" == 1 ]]; then
    issuer="$PUBLIC_ORIGIN/sso/realms/traffic"
    [[ "$issuer" =~ ^https?://[a-zA-Z0-9.:-]+/sso/realms/traffic$ ]]
    mysql --protocol=socket -uroot -p"$MYSQL_ROOT_PASSWORD" "$db" <<SQL
INSERT INTO sys_user (user_id, dept_id, user_name, nick_name) VALUES (810001, 103, 'operator', '现场操作员');
INSERT INTO sys_user_role (user_id, role_id) VALUES (810001, 810001);
INSERT INTO traffic_oidc_account VALUES ('$issuer', '4d354319-e59a-4445-9134-fe42ce71cb2c', 810001);
SQL
  fi
done
