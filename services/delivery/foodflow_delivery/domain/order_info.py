from dataclasses import dataclass
from enum import StrEnum


class OrderStatus(StrEnum):
    PLACED = "PLACED"
    ACCEPTED = "ACCEPTED"
    READY = "READY"
    PICKED_UP = "PICKED_UP"
    DELIVERED = "DELIVERED"
    REJECTED = "REJECTED"
    CANCELLED = "CANCELLED"


@dataclass(frozen=True)
class OrderInfo:
    restaurant_id: str
    restaurant_name: str
    restaurant_district: str
    delivery_district: str
    delivery_street: str
    order_status: OrderStatus

    @property
    def is_stale(self) -> bool:
        return self.order_status in (OrderStatus.CANCELLED, OrderStatus.REJECTED)
