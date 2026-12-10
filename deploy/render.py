"""Render runtime-only Keycloak configuration and the deployment landing page."""
from html import escape
import json
import os
from pathlib import Path
from urllib.parse import urlsplit

env = os.environ
target = Path('deploy/local')
origin = env['PUBLIC_ORIGIN'].rstrip('/')
parsed = urlsplit(origin)
if parsed.scheme not in ('http', 'https') or not parsed.hostname or parsed.path or parsed.username or parsed.query or parsed.fragment:
    raise SystemExit('PUBLIC_ORIGIN 必须是完整的 HTTP 或 HTTPS 源，不包含路径。')

realm = {'realm': 'traffic', 'displayName': '治超统一认证', 'enabled': True,
         'sslRequired': 'none' if parsed.scheme == 'http' else 'external',
         'registrationAllowed': False, 'bruteForceProtected': True, 'clients': []}
items = []
for mode, title, description in (
    ('bypass', '绕行预警系统', '查看绕行预警、车辆证据和人工复核记录。'),
    ('face', '车脸识别系统', '查看车牌二次识别任务与处理结果。'),
):
    realm['clients'].append({
        'clientId': f'traffic-{mode}', 'name': title, 'enabled': True,
        'publicClient': False, 'secret': env[f'{mode.upper()}_OIDC_SECRET'],
        'standardFlowEnabled': True, 'directAccessGrantsEnabled': False,
        'redirectUris': [f'{origin}/{mode}/api/traffic/oidc/callback'],
        'webOrigins': [origin],
    })
    if env[f'{mode.upper()}_ENABLED'] == '1':
        if not Path(f'frontend/dist-deploy/{mode}/index.html').is_file():
            raise SystemExit(f'请先构建 {title} 前端。')
        items.append(f'<a href="/{mode}/"><strong>{escape(title)}</strong><span>{escape(description)}</span></a>')

if env.get('TRAFFIC_DEMO') == '1':
    realm['users'] = [{'id': '4d354319-e59a-4445-9134-fe42ce71cb2c', 'username': 'operator', 'enabled': True,
                        'firstName': '现场', 'lastName': '操作员', 'email': 'operator@example.invalid', 'emailVerified': True,
                        'credentials': [{'type': 'password', 'value': env['DEMO_PASSWORD'], 'temporary': False}]}]

realm_file = target / 'traffic-realm.json'
realm_file.write_text(json.dumps(realm, ensure_ascii=False), encoding='utf-8')
realm_file.chmod(0o644)
home_file = target / 'index.html'
home_file.write_text('''<!doctype html>
<html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>治超现场管理</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#f0f5fb;color:#172c48;font:16px "Noto Sans SC","Microsoft YaHei",sans-serif}
main{width:min(840px,100%);margin:clamp(40px,15vh,145px) auto;padding:24px}
h1{font-size:clamp(28px,6vw,48px);margin:0 0 25px}
section{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(230px,100%),1fr));gap:18px}
a{display:block;padding:24px;border:1px solid #dce5f0;background:#fff;border-radius:13px;color:inherit;text-decoration:none}
a:hover,a:focus-visible{border-color:#2e62bc;outline-offset:3px}strong,span{display:block}strong{font-size:20px}span{margin-top:10px;color:#445e80;line-height:1.6}
</style><main><h1>治超现场管理</h1><section>''' + ''.join(items) + '</section></main></html>', encoding='utf-8')
home_file.chmod(0o644)
