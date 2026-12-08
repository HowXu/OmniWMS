"""Read-only Gateway acceptance with two existing fixture orders (A shipped, B expired)."""
import argparse
import json
import os
import time
from datetime import datetime
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('shipped', type=int, help='worker-a 的已出库订单号')
parser.add_argument('expired', type=int, help='worker-b 的已过期订单号')
args = parser.parse_args()
accounts = Path(os.environ.get('WMS_AUTH_DIR', Path.home()/'.local/share/omniwms-dev/auth'))/'accounts.env'
secrets = dict(line.split('=', 1) for line in accounts.read_text().splitlines() if '=' in line)


def call(path, expected, body=None, token=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    request = Request(os.environ.get('WMS_GATEWAY_URL', 'http://127.0.0.1:8080') + path, headers=headers,
                      data=None if body is None else json.dumps(body).encode())
    try:
        result = urlopen(request, timeout=20)
    except HTTPError as error:
        result = error
    with result:
        assert result.status == expected, (request.get_method(), path, expected, result.status)
        if expected == 200:
            return json.load(result)
        assert b'"conclusion"' not in result.read()


def login(worker):
    return call('/api/auth/login', 200, {'username': 'worker-' + worker,
                'password': secrets['WORKER_' + worker.upper() + '_PASSWORD']})['accessToken']


path = '/api/assistant/ask'
a, b = login('a'), login('b')
for oid, token, other, label, status, kind in [
    (args.shipped, a, b, '已出库', 'SHIPPED', 'StockShipped'),
    (args.expired, b, a, '过期', 'EXPIRED', 'ReservationExpired'),
]:
    result = call(path, 200, {'orderId': oid}, token)
    order = call(f'/api/orders/{oid}', 200, token=token)
    reservation = result['reservation']
    assert result['orderId'] == oid and label in result['conclusion']
    assert order['status'] == reservation['status'] == status and order['reservationId'] == reservation['id']
    assert datetime.fromisoformat(result['observedAt']).tzinfo is not None
    # Fulfillment and Search consume independently: terminal order status can arrive first.
    deadline = time.monotonic() + 30
    while not any(e['eventType'] == kind and e['eventId'] for e in (result['events'] or [])):
        if time.monotonic() >= deadline:
            raise AssertionError(f'order {oid}: missing indexed event {kind}')
        time.sleep(1)
        result = call(path, 200, {'orderId': oid}, token)
    events = result['events']
    assert all(int(e['orderId']) == oid for e in events)
    call(path, 403, {'orderId': oid}, other)
    print(f"订单 {oid}，预占 {reservation['id']}：{status}，事件 {len(events)} 条，越仓 403")
call(path, 401, {'orderId': args.shipped})
call(path, 404, {'orderId': 2**63-1}, a)
call(path, 422, {'orderId': args.shipped, 'warehouseId': 3}, a)
call(path, 403, token=a)
print('未登录 401，不存在 404，自报仓号 422，未开放 GET 403')
