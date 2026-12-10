"""Keycloak realm shared by the container and IDEA development configurations."""
from urllib.parse import urlsplit

SYSTEMS = {
    'bypass': ('绕行预警系统', '查看绕行预警、车辆证据和人工复核记录。'),
    'face': ('车脸识别系统', '查看车牌二次识别任务与处理结果。'),
}


def build_realm(identity_origin, app_origins, client_secrets, demo_password=None):
    realm = {
        'realm': 'traffic',
        'displayName': '治超统一认证',
        'enabled': True,
        'sslRequired': 'none' if urlsplit(identity_origin).scheme == 'http' else 'external',
        'registrationAllowed': False,
        'bruteForceProtected': True,
        'clients': [],
    }
    for mode, (title, _) in SYSTEMS.items():
        origin = app_origins[mode]
        realm['clients'].append({
            'clientId': f'traffic-{mode}',
            'name': title,
            'enabled': True,
            'publicClient': False,
            'secret': client_secrets[mode],
            'standardFlowEnabled': True,
            'directAccessGrantsEnabled': False,
            'redirectUris': [f'{origin}/{mode}/api/traffic/oidc/callback'],
            'webOrigins': [origin],
        })
    if demo_password is not None:
        realm['users'] = [{
            'id': '4d354319-e59a-4445-9134-fe42ce71cb2c',
            'username': 'operator',
            'enabled': True,
            'firstName': '现场',
            'lastName': '操作员',
            'email': 'operator@example.invalid',
            'emailVerified': True,
            'credentials': [{'type': 'password', 'value': demo_password, 'temporary': False}],
        }]
    return realm
