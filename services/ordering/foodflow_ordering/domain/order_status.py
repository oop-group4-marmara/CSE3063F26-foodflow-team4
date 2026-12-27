from __future__ import annotations

from enum import StrEnum

from .errors import Conflict


class OrderStatus(StrEnum):
    PLACED = "PLACED"
    ACCEPTED = "ACCEPTED"
    READY = "READY"
    PICKED_UP = "PICKED_UP"
    DELIVERED = "DELIVERED"
    REJECTED = "REJECTED"
    CANCELLED = "CANCELLED"

    @property
    def is_open(self) -> bool:
        return self in _TRANSITIONS

    def require_transition_to(self, target: OrderStatus) -> None:
        if target not in _TRANSITIONS.get(self, ()):
            raise Conflict(f"Cannot change an order from {self} to {target}.")


_TRANSITIONS = {
    OrderStatus.PLACED: (
        OrderStatus.ACCEPTED,
        OrderStatus.REJECTED,
        OrderStatus.CANCELLED,
    ),
    OrderStatus.ACCEPTED: (OrderStatus.READY,),
    OrderStatus.READY: (OrderStatus.PICKED_UP,),
    OrderStatus.PICKED_UP: (OrderStatus.DELIVERED,),
}


class OrderStatusConflict(Conflict):
    """A concurrent change prevented the repository from saving the order."""

    def __init__(self, order_id: int, expected_status: OrderStatus) -> None:
        self.order_id = order_id
        self.expected_status = expected_status
        super().__init__("Order status changed. Refresh the order.")
