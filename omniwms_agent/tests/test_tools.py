import httpx2
import pytest


def tools(client):
    from app.util.tools import ReadTools
    return ReadTools(client)


def client(handler):
    return httpx2.Client(base_url='http://gateway:8080', headers={'Authorization': 'Bearer unit-test'}, transport=httpx2.MockTransport(handler))


def test_fixed_get_routes_and_caller_identity():
    seen = []
    def handle(req):
        assert req.method == 'GET' and req.headers['Authorization'] == 'Bearer unit-test'
        seen.append((req.url.path, dict(req.url.params)))
        return httpx2.Response(200, json={'/api/orders/7': {'id': 7, 'warehouseId': 3, 'status': 'SHIPPED'}, '/api/reservations/by-order/7': {'id': 9, 'status': 'SHIPPED'}, '/api/events': {'total': 0, 'events': []}}[req.url.path])
    with client(handle) as c:
        t = tools(c)
        assert t.get_order(7)['status'] == 'SHIPPED'
        assert t.get_reservation(7)['id'] == 9
        assert t.search_events(7) == {'events': [], 'total': 0}
    assert seen == [('/api/orders/7', {}), ('/api/reservations/by-order/7', {}), ('/api/orders/7', {}), ('/api/events', {'warehouseId': '3', 'orderId': '7'})]


@pytest.mark.parametrize('status', [401, 403, 404])
def test_order_denial_stops_search(status):
    def handle(req):
        assert req.url.path == '/api/orders/7'
        return httpx2.Response(status)
    with client(handle) as c, pytest.raises(httpx2.HTTPStatusError) as exc:
        tools(c).search_events(7)
    assert exc.value.response.status_code == status


def test_search_unavailable_is_not_empty():
    def handle(req):
        return httpx2.Response(200, json={'warehouseId': 3}) if req.url.path == '/api/orders/7' else httpx2.Response(503)
    with client(handle) as c, pytest.raises(httpx2.HTTPStatusError) as exc:
        tools(c).search_events(7)
    assert exc.value.response.status_code == 503


def test_max_signed_bigint_is_a_valid_order_id():
    maximum = 2**63 - 1
    def handle(req):
        assert req.url.path == f'/api/orders/{maximum}'
        return httpx2.Response(200, json={'id': maximum})
    with client(handle) as c:
        assert tools(c).get_order(maximum)['id'] == maximum


@pytest.mark.parametrize('bad', [0, -1, '7', True, 2**63])
def test_reject_invalid_order_id_before_network(bad):
    with client(lambda _: pytest.fail('unexpected network call')) as c, pytest.raises(ValueError):
        tools(c).get_order(bad)
