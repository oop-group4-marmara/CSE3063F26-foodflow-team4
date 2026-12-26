from __future__ import annotations

from collections.abc import Iterator
from contextlib import contextmanager
from copy import copy
from dataclasses import dataclass
from typing import TYPE_CHECKING

from .clock import Clock
from .errors import NotFound
from .order import Order, OrderView
from .order_status import OrderStatus

if TYPE_CHECKING:
    from .gateways import DeliveryGateway
    from .repositories import CustomerRepository, OrderRepository


@dataclass
class OrderActions:
    customers: CustomerRepository
    orders: OrderRepository
    delivery: DeliveryGateway
    clock: Clock

    def history(self, id: int) -> list[OrderView]:
        self.customers.get(id)
        return self._sorted_views(self.orders.by_customer(id))

    def cancel(self, id: int, customer_id: int) -> Order:
        with self._transition(self.orders.get(id)) as order:
            order.cancel(customer_id)
        return order

    def restaurant_orders(
        self, id: str, owner_id: str, status: OrderStatus | None = None
    ) -> list[OrderView]:
        if id != owner_id:
            raise NotFound("Restaurant")
        orders = self.orders.by_restaurant(id, status)
        if status is None:
            orders = [order for order in orders if order.status.is_open]
        return self._sorted_views(orders)

    def accept(self, id: int, owner_id: str, prep_minutes: int) -> OrderView:
        with self._transition(self._for_owner(id, owner_id)) as order:
            courier_id = order.accept(prep_minutes, self.delivery, self.clock)
        return OrderView(order, courier_id)

    def reject(self, id: int, owner_id: str, reason: str) -> Order:
        with self._transition(self._for_owner(id, owner_id)) as order:
            order.reject(reason)
        return order

    def ready(self, id: int, owner_id: str) -> Order:
        with self._transition(self._for_owner(id, owner_id)) as order:
            order.mark_ready()
        return order

    def job(self, id: int) -> Order:
        return self.orders.get(id)

    def picked_up(self, id: int) -> Order:
        with self._transition(self.orders.get(id)) as order:
            order.mark_picked_up()
        return order

    def delivered(self, id: int) -> Order:
        with self._transition(self.orders.get(id)) as order:
            order.mark_delivered()
        return order

    @contextmanager
    def _transition(self, original: Order) -> Iterator[Order]:
        """Keep edits private until the operation and conditional save both succeed."""
        expected = original.status
        order = copy(original)
        yield order
        self.orders.save(order, expected_status=expected)

    def _for_owner(self, id: int, owner_id: str) -> Order:
        order = self.orders.get(id)
        if order.restaurant.restaurant_id != owner_id:
            raise NotFound("Order")
        return order

    def _sorted_views(self, orders: list[Order]) -> list[OrderView]:
        return [self._view(order) for order in sorted(orders, key=Order.require_id)]

    def _view(self, order: Order) -> OrderView:
        courier_id = None
        if order.accepted_at is not None:
            courier_id = self.delivery.courier_for(order.require_id())
        return OrderView(order, courier_id)
