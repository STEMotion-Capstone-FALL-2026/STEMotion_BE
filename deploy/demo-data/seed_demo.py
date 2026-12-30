"""Demo data, step 2 of 2: the demo team and projects, created through the core API.

Run after 01_first_admin.sql, with the core API running:
    set STEMOTION_API=http://localhost:8080/api/v1
    set DEMO_ADMIN_PASSWORD=<password given to 01_first_admin.sql>
    set DEMO_PASSWORD=<password for the four demo team accounts, at least 8 characters>
    python seed_demo.py

Everything goes through the same endpoints as the web application, so the data follow the business rules
(roles, Leader, curriculum outcome, script review). Passwords are read from the environment and never
written to a file. Running the script again reuses what already exists and creates only what is missing.

Creates:
  - accounts demo.leader (Writer, Leader), demo.writer, demo.reviewer, demo.producer;
  - workspace "Team Demo KHTN 8" (department Khoa học tự nhiên) with those four members;
  - the STEM demo catalogue (stem-demo-pack.v1), when the STEM module is on;
  - three projects of Khoa học tự nhiên 8 (GDPT 2018 outcomes), one per starting point of the demo:
      draft script (WF-02), script in review (Reviewer decision), approved script (WF-03 render).
"""
import json
import os
import secrets
import sys
import urllib.error
import urllib.request

API = os.environ.get('STEMOTION_API', 'http://localhost:8080/api/v1').rstrip('/')
ADMIN_USERNAME = os.environ.get('DEMO_ADMIN_USERNAME', 'demo.admin')
WORKSPACE = 'Team Demo KHTN 8'
DEPARTMENT = 'Khoa học tự nhiên'
TEAM = [  # username, full name, workspace role, Leader
    ('demo.leader', 'Demo Leader (Writer)', 'WRITER', True),
    ('demo.writer', 'Demo Writer', 'WRITER', False),
    ('demo.reviewer', 'Demo Reviewer', 'REVIEWER', False),
    ('demo.producer', 'Demo Producer', 'PRODUCER', False),
]


def formula_scene(title, narration, latex, label, snippet, explanation):
    return {'type': 'MATH_FORMULA', 'title': title, 'narration': narration, 'durationInFrames': 360,
            'latex': latex, 'steps': [{'label': label, 'latexSnippet': snippet, 'explanation': explanation}]}


PROJECTS = [  # title, GDPT 2018 outcome, end state, author, scenes
    ('Đo cường độ dòng điện bằng ampe kế', 'KHTN8.49.1', 'DRAFT', 'demo.writer', [
        formula_scene('Ampe kế đo gì?',
                      'Ampe kế là dụng cụ dùng để đo cường độ dòng điện chạy trong mạch. Khi mắc ampe kế nối tiếp '
                      'với bóng đèn, số chỉ của ampe kế cho biết cường độ dòng điện qua bóng đèn.',
                      'I\\ (\\mathrm{A})', 'Đơn vị', 'A', 'Cường độ dòng điện đo bằng ampe (A).'),
        formula_scene('Mắc ampe kế đúng cách',
                      'Ampe kế phải mắc nối tiếp với đoạn mạch cần đo, chốt dương nối về phía cực dương của nguồn. '
                      'Chọn thang đo lớn hơn giá trị dự đoán để không làm hỏng dụng cụ.',
                      '1\\,\\mathrm{A} = 1000\\,\\mathrm{mA}', 'Đổi đơn vị', '1 A = 1000 mA',
                      'Với dòng điện nhỏ, dùng miliampe kế.'),
    ]),
    ('Dòng điện là gì?', 'KHTN8.48.8', 'IN_REVIEW', 'demo.leader', [
        formula_scene('Dòng chuyển dời có hướng',
                      'Dòng điện là dòng chuyển dời có hướng của các hạt mang điện. Trong dây kim loại, đó là các '
                      'electron tự do chuyển động từ cực âm sang cực dương của nguồn điện.',
                      'q = I \\cdot t', 'Điện lượng', 'q = I t', 'Điện lượng qua dây tỉ lệ với thời gian.'),
        formula_scene('Chiều dòng điện quy ước',
                      'Người ta quy ước chiều dòng điện là chiều từ cực dương qua dây dẫn và các thiết bị tới cực âm '
                      'của nguồn, ngược với chiều chuyển động của các electron.',
                      '+ \\rightarrow -', 'Quy ước', '+ → −', 'Chiều quy ước ngược chiều electron.'),
    ]),
    ('Đo hiệu điện thế của pin', 'KHTN8.49.2', 'APPROVED', 'demo.leader', [
        formula_scene('Vôn kế và hiệu điện thế',
                      'Khả năng sinh ra dòng điện của pin được đo bằng hiệu điện thế giữa hai cực. Vôn kế mắc song '
                      'song với hai cực của pin cho biết hiệu điện thế này, đơn vị là vôn.',
                      'U\\ (\\mathrm{V})', 'Đơn vị', 'V', 'Hiệu điện thế đo bằng vôn (V).'),
        formula_scene('Ghép nối tiếp hai pin',
                      'Khi ghép nối tiếp hai pin giống nhau, hiệu điện thế giữa hai đầu bộ pin bằng tổng hiệu điện '
                      'thế của từng pin, nên bóng đèn sáng mạnh hơn.',
                      'U = U_1 + U_2', 'Ghép nối tiếp', 'U = U1 + U2', 'Hiệu điện thế cộng lại khi ghép nối tiếp.'),
    ]),
]


class ApiError(Exception):
    def __init__(self, method, path, status, body):
        super().__init__(f'{method} {path} -> {status}: {body[:300]}')
        self.status = status


def call(method, path, token=None, body=None):
    data = None if body is None else json.dumps(body).encode('utf-8')
    req = urllib.request.Request(API + path, data=data, method=method)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    try:
        with urllib.request.urlopen(req, timeout=60) as res:
            text = res.read().decode('utf-8')
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as e:
        raise ApiError(method, path, e.code, e.read().decode('utf-8', 'replace')) from None


def login(username, password):
    return call('POST', '/auth/login', body={'username': username, 'password': password})['accessToken']


def need(name):
    value = os.environ.get(name, '')
    if len(value) < 8:
        sys.exit(f'Set {name} (at least 8 characters) before running.')
    return value


def ensure_account(admin, users, username, full_name, password):
    """Provision the account (temporary password), then change it to the demo password."""
    found = next((u for u in users if u.get('username') == username), None)
    if found:
        print(f'  account {username}: exists')
        return found['id'], login(username, password)
    temporary = 'Tmp-' + secrets.token_urlsafe(12)
    user = call('POST', '/users', admin, {'fullName': full_name, 'username': username, 'password': temporary,
                                          'systemRole': 'USER'})
    first = login(username, temporary)
    call('POST', '/auth/change-password', first, {'currentPassword': temporary, 'newPassword': password})
    print(f'  account {username}: created')
    return user['id'], login(username, password)


def main():
    admin_password, team_password = need('DEMO_ADMIN_PASSWORD'), need('DEMO_PASSWORD')
    print(f'Core API {API}')
    admin = login(ADMIN_USERNAME, admin_password)

    try:
        result = call('POST', '/stem/catalog/import', admin, {'pack': 'stem-demo-pack.v1',
                                                               'idempotencyKey': 'demo-pack-v1'})
        print('  STEM demo catalogue:', json.dumps(result, ensure_ascii=False)[:160])
    except ApiError as e:
        print(f'  STEM demo catalogue skipped ({e.status}): the STEM module may be off')

    users = call('GET', '/users', admin)
    ids, tokens = {}, {}
    for username, full_name, _, _ in TEAM:
        ids[username], tokens[username] = ensure_account(admin, users, username, full_name, team_password)

    workspace = next((w for w in call('GET', '/workspaces', admin) if w.get('name') == WORKSPACE), None)
    if workspace:
        print(f'  workspace {WORKSPACE}: exists')
    else:
        leader = next(t for t in TEAM if t[3])
        workspace = call('POST', '/workspaces', admin, {
            'name': WORKSPACE, 'department': DEPARTMENT, 'leaderUserId': ids[leader[0]], 'leaderRole': leader[2],
            'members': [{'userId': ids[u], 'role': role} for u, _, role, is_leader in TEAM if not is_leader]})
        print(f'  workspace {WORKSPACE}: created')
    ws = workspace['id']

    existing = {p.get('title') for p in call('GET', f'/workspaces/{ws}/scripts', tokens['demo.leader'])}
    for title, code, state, author, scenes in PROJECTS:
        if title in existing:
            print(f'  project "{title}": exists')
            continue
        project = call('POST', f'/workspaces/{ws}/scripts', tokens[author],
                       {'title': title, 'curriculumCode': code, 'scenes': scenes})
        pid = project['id']
        if state in ('IN_REVIEW', 'APPROVED'):
            call('POST', f'/scripts/{pid}/submit-review', tokens[author], {})
        if state == 'APPROVED':
            call('POST', f'/scripts/{pid}/approve', tokens['demo.reviewer'],
                 {'note': 'Nội dung đúng chuẩn đầu ra, lời thoại rõ ràng.'})
        print(f'  project "{title}" ({code}): {state}')

    print('\nDone. Sign in with demo.admin, demo.leader, demo.writer, demo.reviewer or demo.producer.')


if __name__ == '__main__':
    try:
        main()
    except ApiError as e:
        sys.exit(f'Stopped: {e}')
