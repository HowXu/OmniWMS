"""Ask about a demo order through Gateway. A successful call uses the model API quota."""
import argparse
import json
import os
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('worker', choices=['worker-a', 'worker-b'])
parser.add_argument('order', type=int)
parser.add_argument('question')
args = parser.parse_args()
base = os.getenv('WMS_GATEWAY_URL', 'http://127.0.0.1:8080')
accounts = Path(os.getenv('WMS_AUTH_DIR', Path.home()/'.local/share/omniwms-dev/auth'))/'accounts.env'
passwords = dict(line.split('=', 1) for line in accounts.read_text().splitlines() if '=' in line)


def post(path, body, token=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = Request(base+path, data=json.dumps(body).encode(), headers=headers)
    try:
        with urlopen(req, timeout=75) as r:
            return json.load(r)
    except HTTPError as error:
        raise SystemExit(f'{path}: HTTP {error.code}') from None


token = post('/api/auth/login', {'username': args.worker,
             'password': passwords[args.worker.upper().replace('-', '_')+'_PASSWORD']})['accessToken']
print(json.dumps(post('/api/assistant/diagnose', {'orderId': args.order, 'question': args.question}, token),
                 ensure_ascii=False, indent=2))
