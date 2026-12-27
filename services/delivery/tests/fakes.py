from dataclasses import dataclass, field, replace

from foodflow_delivery.domain.errors import GatewayRefused, GatewayUnavailable
from foodflow_delivery.domain.gateways import OrderingGateway
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus


@dataclass
class FakeOrderingGateway(OrderingGateway):
    """Hold orders by ID and refuse illegal steps. Set down to simulate an outage."""

    orders: dict[int, OrderInfo] = field(default_factory=dict)
    calls: list[tuple[str, int]] = field(default_factory=list)
    down: bool = False

    def mark_picked_up(self, order_id: int) -> None:
        self._record("mark_picked_up", order_id)
        self._move(order_id, OrderStatus.READY, OrderStatus.PICKED_UP)

    def mark_delivered(self, order_id: int) -> str:
        self._record("mark_delivered", order_id)
        self._move(order_id, OrderStatus.PICKED_UP, OrderStatus.DELIVERED)
        return self.orders[order_id].delivery_district

    def job_details(self, order_id: int) -> OrderInfo:
        self._record("job_details", order_id)
        return self._find(order_id)

    def _record(self, method: str, order_id: int) -> None:
        self.calls.append((method, order_id))
        if self.down:
            raise GatewayUnavailable("Ordering")

    def _find(self, order_id: int) -> OrderInfo:
        if order_id not in self.orders:
            raise GatewayRefused("Ordering", 404, "Order not found.")
        return self.orders[order_id]

    def _move(self, order_id: int, expected: OrderStatus, target: OrderStatus) -> None:
        order = self._find(order_id)
        if order.order_status is not expected:
            raise GatewayRefused("Ordering", 409, f"Order is not {expected}.")
        self.orders[order_id] = replace(order, order_status=target)
