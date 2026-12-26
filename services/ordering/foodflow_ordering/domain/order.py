from __future__ import annotations

from collections.abc import Iterable
from copy import copy
from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal
from typing import TYPE_CHECKING, Literal

from .clock import Clock
from .errors import Conflict, NotFound
from .money import Money
from .order_status import OrderStatus

if TYPE_CHECKING:
    from .catalog_types import Menu, RestaurantRef
    from .customer import Address, Customer
    from .gateways import DeliveryGateway


@dataclass(frozen=True)
class OrderLine:
    item_id: str
    item_name: str
    unit_price: Money
    quantity: int

    def __post_init__(self) -> None:
        if self.unit_price.amount <= 0:
            raise ValueError("Unit price must be positive.")
        if type(self.quantity) is not int or not 1 <= self.quantity <= 20:
            raise ValueError("Enter a quantity from 1 to 20.")

    def line_total(self) -> Money:
        return self.unit_price * self.quantity


class Order:
    payment_method: Literal["CASH_ON_DELIVERY"] = "CASH_ON_DELIVERY"

    def __init__(
        self,
        *,
        order_id: int | None = None,
        customer_id: int,
        restaurant: RestaurantRef,
        delivery_address: Address,
        lines: Iterable[OrderLine],
        delivery_fee: Money,
        placed_at: datetime,
        status: OrderStatus = OrderStatus.PLACED,
        accepted_at: datetime | None = None,
        prep_minutes: int | None = None,
        reason: str | None = None,
    ) -> None:
        self.order_id = order_id
        self.customer_id = customer_id
        self.restaurant = restaurant
        self.delivery_address = delivery_address
        self._lines = tuple(lines)
        if not self._lines:
            raise Conflict("Add an item to the cart first.")
        self.delivery_fee = delivery_fee
        self.placed_at = placed_at
        self._status = OrderStatus(status)
        self.accepted_at = accepted_at
        self.prep_minutes = prep_minutes
        self.reason = reason

    @classmethod
    def from_cart(
        cls, customer: Customer, menu: Menu, fee: Money, at: datetime
    ) -> Order:
        """The repository assigns the order number and clears the cart later."""
        if customer.customer_id is None:
            raise NotFound("Customer")
        if customer.address is None:
            raise Conflict("Add a delivery address first.")
        cart = customer.cart
        restaurant = menu.listing.restaurant
        if not cart.lines:
            raise Conflict("Add an item to the cart first.")
        if cart.restaurant_id != restaurant.restaurant_id:
            raise Conflict("Select the restaurant that owns the cart items.")

        lines = []
        for line in cart.lines:
            item = menu.require_item(line.item.item_id)
            if not item.available:
                raise Conflict("Remove the unavailable item first.")
            lines.append(OrderLine(item.item_id, item.name, item.price, line.quantity))
        return cls(
            customer_id=customer.customer_id,
            restaurant=copy(restaurant),
            delivery_address=copy(customer.address),
            lines=lines,
            delivery_fee=fee,
            placed_at=at,
        )

    @property
    def lines(self) -> tuple[OrderLine, ...]:
        return self._lines

    @property
    def status(self) -> OrderStatus:
        return self._status

    def require_id(self) -> int:
        if self.order_id is None:
            raise Conflict("Save the order before using its order number.")
        return self.order_id

    def subtotal(self) -> Money:
        return sum((line.line_total() for line in self.lines), Money(Decimal("0.00")))

    def total(self) -> Money:
        return self.subtotal() + self.delivery_fee

    def cancel(self, customer_id: int) -> None:
        if self.customer_id != customer_id:
            raise NotFound("Order")
        self.status.require_transition_to(OrderStatus.CANCELLED)
        self._status = OrderStatus.CANCELLED

    def accept(
        self, prep_minutes: int, delivery: DeliveryGateway, clock: Clock
    ) -> str | None:
        self.status.require_transition_to(OrderStatus.ACCEPTED)
        if type(prep_minutes) is not int or not 5 <= prep_minutes <= 90:
            raise ValueError("Enter a preparation time of 5 to 90 whole minutes.")

        # Both assignment and queueing are successful. A timeout leaves the order as is.
        courier_id = delivery.assign(self.require_id(), self.restaurant.district)
        self.accepted_at = clock.now()
        self.prep_minutes = prep_minutes
        self._status = OrderStatus.ACCEPTED
        return courier_id

    def reject(self, reason: str) -> None:
        self.status.require_transition_to(OrderStatus.REJECTED)
        if not isinstance(reason, str) or not reason.strip():
            raise ValueError("Enter a rejection reason.")
        self.reason = reason.strip()
        self._status = OrderStatus.REJECTED

    def mark_ready(self) -> None:
        self.status.require_transition_to(OrderStatus.READY)
        self._status = OrderStatus.READY

    def mark_picked_up(self) -> None:
        self.status.require_transition_to(OrderStatus.PICKED_UP)
        self._status = OrderStatus.PICKED_UP

    def mark_delivered(self) -> None:
        self.status.require_transition_to(OrderStatus.DELIVERED)
        self._status = OrderStatus.DELIVERED


@dataclass(frozen=True)
class OrderView:
    order: Order
    courier_id: str | None
