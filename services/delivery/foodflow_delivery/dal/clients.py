import os
from json import JSONDecodeError
from typing import Any

import httpx

from ..domain.errors import GatewayRefused, GatewayUnavailable
from ..domain.gateways import OrderingGateway
from ..domain.order_info import OrderInfo, OrderStatus

TIMEOUT = httpx.Timeout(2.0)


class HttpOrderingClient(OrderingGateway):
    """Call Ordering at ORDERING_URL, or on this computer when it is not set."""

    def __init__(
        self, client: httpx.Client | None = None, timeout: httpx.Timeout = TIMEOUT
    ) -> None:
        # A proxy set on the computer must not receive the calls between the services.
        self._client = client or httpx.Client(
            base_url=os.getenv("ORDERING_URL", "http://localhost:8002"), trust_env=False
        )
        self._timeout = timeout

    def mark_picked_up(self, order_id: int) -> None:
        self._send("POST", f"/orders/{order_id}/picked-up")

    def mark_delivered(self, order_id: int) -> str:
        return self._send("POST", f"/orders/{order_id}/delivered")["deliveryDistrict"]

    def job_details(self, order_id: int) -> OrderInfo:
        body = self._send("GET", f"/orders/{order_id}/job")
        restaurant, address = body["restaurant"], body["deliveryAddress"]
        return OrderInfo(
            restaurant_id=restaurant["restaurantId"],
            restaurant_name=restaurant["name"],
            restaurant_district=restaurant["district"],
            delivery_district=address["district"],
            delivery_street=address["street"],
            order_status=OrderStatus(body["status"]),
        )

    def _send(self, method: str, path: str) -> Any:
        try:
            response = self._client.request(method, path, timeout=self._timeout)
            if response.status_code in (404, 409):
                message = response.json()["detail"]
                raise GatewayRefused("Ordering", response.status_code, message)
            return response.raise_for_status().json()
        except (httpx.HTTPError, JSONDecodeError) as error:
            raise GatewayUnavailable("Ordering") from error
