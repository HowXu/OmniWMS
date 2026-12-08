import httpx2
import pytest
from fastapi.testclient import TestClient

from app.main import app

PATH = '/api/assistant/diagnose'


def ask(**extra):
    with TestClient(app) as client:
        return client.post(PATH, headers={'Authorization': 'Bearer unit-employee'},
                           json={'orderId': 10, 'question': '为什么没发货？', **extra})


@pytest.fixture
def exchange(monkeypatch, tmp_path):
    key = tmp_path / 'key'; key.write_text('unit-provider')
    monkeypatch.setenv('DEEPSEEK_KEY_FILE', str(key))
    state = {'reads': [], 'posts': [], 'order_status': 200, 'event_status': 200,
             'provider_status': 200, 'calls': [('get_reservation', '{}'), ('search_events', '{}')]}

    def read(client, path, **kwargs):
        assert client.headers['Authorization'] == 'Bearer unit-employee'
        state['reads'].append(path)
        code, data = {
            '/api/orders/10': (state['order_status'], {'id': 10, 'warehouseId': 2, 'status': 'EXPIRED', 'requestKey': 'private-marker'}),
            '/api/reservations/by-order/10': (200, {'id': 12, 'status': 'EXPIRED', 'expiresAt': '2026-12-08T12:00:00'}),
            '/api/events': (state['event_status'], {'events': [{'eventId': 'event-1', 'eventType': 'ReservationExpired', 'occurredAt': '2026-12-08T12:00:01Z', 'description': 'private-marker'}]})
        }[path]
        return httpx2.Response(code, json=data, request=httpx2.Request('GET', 'http://gateway'+path))

    def complete(client, url, *, json):
        assert client.headers['Authorization'] == 'Bearer unit-provider'
        assert 'unit-employee' not in repr(json) and 'private-marker' not in repr(json)
        state['posts'].append(json)
        if len(state['posts']) == 1:
            msg = {'role': 'assistant', 'content': None, 'tool_calls': [
                {'id': f't{i}', 'type': 'function', 'function': {'name': name, 'arguments': args}}
                for i, (name, args) in enumerate(state['calls'])]}
        else:
            msg = {'role': 'assistant', 'content': '预占 12 已过期。'}
        return httpx2.Response(state['provider_status'], json={'choices': [{'message': msg}]},
                               request=httpx2.Request('POST', 'https://api.deepseek.com/chat/completions'))

    monkeypatch.setattr(httpx2.Client, 'get', read)
    original = httpx2.Client.post
    def post(client, url, *args, **kwargs):
        if isinstance(client, TestClient):
            return original(client, url, *args, **kwargs)
        return complete(client, url, **kwargs)
    monkeypatch.setattr(httpx2.Client, 'post', post)
    return state


def test_evidence_passed_to_model(exchange):
    res = ask(); assert res.status_code == 200
    data = res.json(); assert data['answer'] and data['observedAt']
    assert data['evidence']['get_reservation']['id'] == 12
    assert data['evidence']['search_events'][0]['eventId'] == 'event-1'
    messages = exchange['posts'][1]['messages']
    assert 'event-1' in [m['content'] for m in messages if m['role'] == 'tool'][-1]
    assert len(exchange['posts']) == 2


def test_simple_question_only_reads_order(exchange):
    exchange['calls'] = [('get_order', '{}')]
    assert ask(question='现在什么状态？').status_code == 200
    assert exchange['reads'] == ['/api/orders/10']


@pytest.mark.parametrize('code', [401, 403, 404])
def test_verify_access_before_model(exchange, code):
    exchange['order_status'] = code
    assert ask().status_code == code and not exchange['posts']


@pytest.mark.parametrize('call', [('ship', '{}'), ('get_order', '{"orderId":42}')])
def test_tools_cannot_change_scope_or_write(exchange, call):
    exchange['calls'] = [call]
    assert ask().status_code == 502 and exchange['reads'] == ['/api/orders/10']


def test_failed_search_is_not_empty(exchange):
    exchange['event_status'] = 503
    assert ask().json()['evidence']['search_events'] is None


def test_denied_during_search_has_no_partial_answer(exchange):
    exchange['event_status'] = 403
    assert ask().status_code == 403 and len(exchange['posts']) == 1


def test_model_failure_is_not_employee_auth_failure(exchange):
    exchange['provider_status'] = 401
    assert ask().status_code == 503


def test_key_missing_leaves_old_endpoint_intact(exchange, monkeypatch, tmp_path):
    monkeypatch.setenv('DEEPSEEK_KEY_FILE', str(tmp_path/'absent'))
    assert ask().status_code == 503 and not exchange['posts']
    with TestClient(app) as c:
        assert c.post('/api/assistant/ask', headers={'Authorization': 'Bearer unit-employee'}, json={'orderId':10}).status_code == 200


def test_reject_extra_scope(exchange):
    assert ask(warehouseId=2).status_code == 422 and exchange['reads'] == []
