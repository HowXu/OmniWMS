import httpx2

BIGINT = 2**63 - 1


def _order_id(value: int):
    if type(value) is not int or not 0 < value <= BIGINT:
        raise ValueError("订单好必须为整数切不能超过BigInteger范围")
    return value


class ReadTools:
    def __init__(self, client: httpx2.Client):
        self._client = client

    def _get(self, path: str, **params: int) -> dict:
        response = self._client.get(path, params=params, follow_redirects=False)
        response.raise_for_status()
        return response.json()

    def get_order(self, order_id: int) -> dict:
        return self._get(f"/api/orders/{_order_id(order_id)}")

    def get_reservation(self, order_id: int) -> dict:
        return self._get(f"/api/reservations/by-order/{_order_id(order_id)}")

    def search_events(self, order_id: int) -> dict:
        order = self.get_order(order_id)
        return self._get(
            "/api/events", warehouseId=order["warehouseId"], orderId=order_id
        )
