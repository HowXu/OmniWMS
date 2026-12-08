from datetime import datetime

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.main import app

PATH = '/api/assistant/ask'
AUTH = {'Authorization': 'Bearer unit-test'}


@pytest.fixture
def upstream(monkeypatch):
    routes = {
        '/api/orders/7': (200, {'id': 7, 'warehouseId': 3, 'status': 'SHIPPED'}),
        '/api/reservations/by-order/7': (200, {'id': 9, 'status': 'SHIPPED', 'expiresAt': None}),
        '/api/events': (200, {'events': [{'eventId': 'evt-final', 'eventType': 'StockShipped', 'occurredAt': '2026-12-01T10:00:00Z'}]}),
    }
    seen = []
    def get(client, path, **kwargs):
        assert client.headers['Authorization'] == AUTH['Authorization']
        seen.append(path)
        code, body = routes[path]
        return httpx2.Response(code, json=body, request=httpx2.Request('GET', 'http://gateway:8080'+path))
    monkeypatch.setattr(httpx2.Client, 'get', get)
    return routes, seen


def ask(headers=AUTH, **body):
    with TestClient(app) as c:
        return c.post(PATH, headers=headers, json={'orderId': 7, **body})


def test_normal(upstream):
    r = ask(); assert r.status_code == 200
    data = r.json(); assert '已出库' in data['conclusion']
    assert data['orderId'] == 7 and data['reservation']['id'] == 9 and data['events'][0]['eventId'] == 'evt-final'
    assert datetime.fromisoformat(data['observedAt']).tzinfo and data['events'][0]['occurredAt'] != data['observedAt']
    assert r.headers['Cache-Control'] == 'no-store'


def test_expired_empty_index(upstream):
    routes, _ = upstream
    routes['/api/orders/7'][1]['status'] = routes['/api/reservations/by-order/7'][1]['status'] = 'EXPIRED'
    routes['/api/events'] = 200, {'events': []}
    data = ask().json(); assert '过期' in data['conclusion'] and data['events'] == [] and '未检索到' in data['eventNote']


def test_search_unavailable(upstream):
    upstream[0]['/api/events'] = 503, {}
    r = ask(); assert r.status_code == 200
    assert r.json()['events'] is None and '已出库' in r.json()['conclusion']


@pytest.mark.parametrize('path,code', [('/api/orders/7',401),('/api/orders/7',403),('/api/orders/7',404),('/api/reservations/by-order/7',403),('/api/events',403)])
def test_denied_has_no_partial_data(upstream, path, code):
    routes, seen = upstream; routes[path] = code, {}
    r = ask(); assert r.status_code == code and 'orderId' not in r.json() and seen[-1] == path


def test_missing_reservation(upstream):
    upstream[0]['/api/reservations/by-order/7'] = 404, {}
    assert ask().json()['reservation'] is None


def test_no_self_reported_identity(upstream):
    assert ask(headers={}).status_code == 401
    assert ask(warehouseId=2).status_code == 422
    assert ask(orderId=True).status_code == 422
    assert not upstream[1]
