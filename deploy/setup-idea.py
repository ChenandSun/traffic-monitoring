#!/usr/bin/env python3
"""Prepare loopback-only development settings without Docker."""
import argparse
import getpass
import json
import os
from pathlib import Path
from secrets import token_hex
import shutil
import subprocess

from keycloak_realm import SYSTEMS, build_realm

ROOT = Path(__file__).resolve().parent.parent
OUTPUT = ROOT / 'deploy/local/idea'
BACKEND_PORTS = {'bypass': 8311, 'face': 8312}
FRONTEND_PORTS = {'bypass': 5173, 'face': 5174}
PERMISSIONS = {
    'bypass': ('traffic:warning:list', 'traffic:warning:review'),
    'face': ('traffic:face:list', 'traffic:face:retry'),
}


def run_mysql(args, sql, capture=False):
    return subprocess.run(args, input=sql, encoding='utf-8', stdout=subprocess.PIPE if capture else None,
                          check=True).stdout


def private_file(path, content):
    with path.open('x', encoding='utf-8') as output:
        output.write(content)
    path.chmod(0o600)


def setup(settings):
    mysql = shutil.which(settings.mysql)
    if not mysql:
        raise SystemExit('找不到 mysql 客户端。将它加入 PATH，或使用 --mysql 指定可执行文件。')
    if OUTPUT.exists():
        raise SystemExit(f'IDEA 开发配置已存在：{OUTPUT}。首次配置脚本只运行一次。')
    mysql_args = [
        mysql, '--protocol=TCP', '--host=127.0.0.1', f'--port={settings.mysql_port}',
        f'--user={settings.mysql_user}', '--default-character-set=utf8mb4',
        '--batch', '--skip-column-names',
    ]
    # 使用 MySQL 自己的密码提示，密码不写入开发配置。
    if not settings.mysql_no_password:
        mysql_args.append('-p')
    redis_password = getpass.getpass('本地 Redis 密码：') if settings.redis_auth else token_hex(32)
    if not redis_password:
        raise SystemExit('请输入已配置的 Redis 密码，或去掉 --redis-auth 生成 Redis 配置。')
    databases = {mode: f'traffic_idea_{mode}' for mode in SYSTEMS}
    db_passwords = {mode: token_hex(32) for mode in SYSTEMS}
    client_secrets = {mode: token_hex(32) for mode in SYSTEMS}
    demo_password = token_hex(12)
    origins = {mode: f'http://127.0.0.1:{port}' for mode, port in FRONTEND_PORTS.items()}
    identity_origin = f'http://127.0.0.1:{settings.keycloak_port}'
    identity_base = identity_origin + '/sso/realms/traffic'
    baseline = (ROOT / 'backend/script/sql/ry_vue_5.X.sql').read_text(encoding='utf-8')
    schema = (ROOT / 'deploy/schema.sql').read_text(encoding='utf-8')
    seed = (ROOT / 'deploy/traffic-seed.sql').read_text(encoding='utf-8')

    names = ','.join(f"'{name}'" for name in databases.values())
    occupied = run_mysql(mysql_args, f"""
        SELECT SCHEMA_NAME FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME IN ({names});
        SELECT CONCAT(user, '@', host) FROM mysql.user WHERE user IN ({names});
    """, capture=True)
    if occupied.strip():
        raise SystemExit(f'开发库或专用账号已存在，已停止初始化：\n{occupied.strip()}')

    print('正在初始化两个 IDEA 开发库。MySQL 可能再次提示输入密码。', flush=True)
    sql = []
    for mode, db in databases.items():
        read_perm, edit_perm = PERMISSIONS[mode]
        sql.append(f"""
CREATE DATABASE {db} CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER '{db}'@'127.0.0.1' IDENTIFIED BY '{db_passwords[mode]}';
GRANT SELECT, INSERT, UPDATE, DELETE ON {db}.* TO '{db}'@'127.0.0.1';
USE {db};
""")
        sql.extend((baseline, schema, f"""
SET @traffic_read_perm = '{read_perm}', @traffic_edit_perm = '{edit_perm}',
    @traffic_demo = 1, @traffic_oidc_issuer = '{identity_base}';
""", seed))
    run_mysql(mysql_args, '\n'.join(sql))

    os.umask(0o077)
    OUTPUT.mkdir(parents=True)
    private_file(OUTPUT / 'traffic-realm.json',
                 json.dumps(build_realm(identity_origin, origins, client_secrets, demo_password), ensure_ascii=False, indent=2) + '\n')
    private_file(OUTPUT / 'operator.txt', f'用户名：operator\n密码：{demo_password}\n')
    if not settings.redis_auth:
        private_file(OUTPUT / 'redis.conf', f'bind 127.0.0.1\nport {settings.redis_port}\nrequirepass {redis_password}\nsave ""\nappendonly no\n')
    shared = {
        'server.address': '127.0.0.1',
        'TRAFFIC_REDIS_HOST': '127.0.0.1',
        'TRAFFIC_REDIS_PORT': settings.redis_port,
        'TRAFFIC_REDIS_PASSWORD': redis_password,
        'TRAFFIC_OIDC_ISSUER': identity_base,
        'TRAFFIC_OIDC_BACKCHANNEL': identity_base,
        'TRAFFIC_SECURE_COOKIES': 'false',
        'TRAFFIC_MONITOR_PASSWORD': token_hex(32),
        'TRAFFIC_TASK_KEY': token_hex(32),
        'TRAFFIC_RESULT_KEY': token_hex(32),
        'TRAFFIC_IMAGE_KEY': token_hex(32),
    }
    for mode, db in databases.items():
        port = BACKEND_PORTS[mode]
        peer = 'face' if mode == 'bypass' else 'bypass'
        database_url = f'jdbc:mysql://127.0.0.1:{settings.mysql_port}/{db}?connectionTimeZone=UTC&sslMode=DISABLED&allowPublicKeyRetrieval=true'
        settings_by_mode = {
            **shared,
            'server.port': port,
            'TRAFFIC_SYSTEM': mode,
            'TRAFFIC_JDBC_URL': database_url,
            'TRAFFIC_DB_USER': db,
            'TRAFFIC_DB_PASSWORD': db_passwords[mode],
            'TRAFFIC_REDIS_DATABASE': 8 if mode == 'bypass' else 9,
            'TRAFFIC_JWT_SECRET': token_hex(32),
            'TRAFFIC_SESSION_COOKIE': f'{mode.upper()}_IDEA_OIDC',
            'TRAFFIC_COOKIE_PATH': f'/{mode}/api',
            'TRAFFIC_FRONTEND_PATH': f'/{mode}/',
            'TRAFFIC_OIDC_CLIENT_ID': f'traffic-{mode}',
            'TRAFFIC_OIDC_CLIENT_SECRET': client_secrets[mode],
            'TRAFFIC_OIDC_CALLBACK': f'{origins[mode]}/{mode}/api/traffic/oidc/callback',
            'TRAFFIC_EVIDENCE_PATH': (OUTPUT / 'evidence' / mode).as_posix(),
            'TRAFFIC_UPLOAD_TEMP': (OUTPUT / 'uploads' / mode).as_posix(),
            f'TRAFFIC_{peer.upper()}_URL': f'http://127.0.0.1:{BACKEND_PORTS[peer]}',
        }
        if mode == 'bypass':
            settings_by_mode['TRAFFIC_DETECTION_KEY'] = token_hex(32)
        (OUTPUT / 'uploads' / mode).mkdir(parents=True)
        # JSON 是 YAML 的子集，路径和密码中的特殊字符由编码器处理。
        private_file(OUTPUT / f'{mode}.yaml', json.dumps(settings_by_mode, ensure_ascii=False, indent=2) + '\n')
    print(f'IDEA 配置已生成：{OUTPUT}')
    print('统一登录账号和密码见 operator.txt。')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mysql', default='mysql')
    parser.add_argument('--mysql-user', default='root')
    parser.add_argument('--mysql-port', default=3306, type=int)
    parser.add_argument('--mysql-no-password', action='store_true')
    parser.add_argument('--redis-port', default=6379, type=int)
    parser.add_argument('--redis-auth', action='store_true')
    parser.add_argument('--keycloak-port', default=8185, type=int)
    setup(parser.parse_args())


if __name__ == '__main__':
    main()
