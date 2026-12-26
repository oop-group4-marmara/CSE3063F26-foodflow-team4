"""Call the other controller directly and return values owned by the caller."""

from __future__ import annotations

from collections.abc import Callable, Iterator
from contextlib import contextmanager
from dataclasses import dataclass
from datetime import datetime
from typing import TYPE_CHECKING

from foodflow_delivery.domain import errors as delivery_errors
from foodflow_delivery.domain.gateways import OrderingGateway
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound
from foodflow_ordering.domain.gateways import CatalogGateway, DeliveryGateway
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order_actions import OrderActions

if TYPE_CHECKING:
    from foodflow_catalog.domain.catalog import Catalog
    from foodflow_catalog.domain.restaurant import Restaurant
    from foodflow_delivery.domain.delivery_desk import DeliveryDesk


@contextmanager
def _catalog_call() -> Iterator[None]:
    from foodflow_catalog.domain.errors import NotFound as CatalogNotFound

    try:
        yield
    except CatalogNotFound as exc:
        raise NotFound(exc.what) from exc


def _listing(restaurant: Restaurant, is_open: bool) -> Listing:
    return Listing(
        restaurant=RestaurantRef(
            restaurant.restaurant_id, restaurant.name, restaurant.district
        ),
        cuisine=restaurant.cuisine,
        open=is_open,
        minimum_basket=Money(restaurant.minimum_basket.amount),
    )


@dataclass
class InProcessCatalog(CatalogGateway):
    catalog: Catalog

    def restaurants(self, cuisine: str | None, district: str | None) -> list[Listing]:
        return [
            _listing(restaurant, is_open)
            for restaurant, is_open in self.catalog.restaurants(cuisine, district)
        ]

    def menu(self, restaurant_id: str) -> Menu:
        with _catalog_call():
            restaurant, is_open = self.catalog.menu(restaurant_id)

        categories = {
            category: [
                Item(item.item_id, item.name, Money(item.price.amount), item.available)
                for item in items
            ]
            for category, items in restaurant.items_by_category().items()
        }
        return Menu(_listing(restaurant, is_open), categories)

    def is_open(self, restaurant_id: str, at: datetime) -> bool:
        with _catalog_call():
            return self.catalog.is_open(restaurant_id, at)


@contextmanager
def _delivery_call() -> Iterator[None]:
    try:
        yield
    except delivery_errors.InvalidRequest as exc:
        raise ValueError(str(exc)) from exc
    except delivery_errors.NotFound as exc:
        # Only an unknown order raises 404. A waiting assignment returns None.
        raise NotFound("Order") from exc
    except delivery_errors.Conflict as exc:
        raise Conflict(str(exc)) from exc
    except delivery_errors.GatewayUnavailable as exc:
        raise GatewayUnavailable("Delivery") from exc


@dataclass
class InProcessDelivery(DeliveryGateway):
    # OrderActions and DeliveryDesk depend on each other. Resolve the desk on first use.
    get_desk: Callable[[], DeliveryDesk]

    def assign(self, order_id: int, restaurant_district: str) -> str | None:
        with _delivery_call():
            return self.get_desk().assign(order_id, restaurant_district).courier_id

    def courier_for(self, order_id: int) -> str | None:
        with _delivery_call():
            return self.get_desk().assignment_for(order_id).courier_id


@contextmanager
def _ordering_call() -> Iterator[None]:
    try:
        yield
    except (NotFound, Conflict) as exc:
        # Delivery uses the status to distinguish a missing order from a replay.
        status = 404 if isinstance(exc, NotFound) else 409
        raise delivery_errors.GatewayRefused(
            service="Ordering", status_code=status, message=str(exc)
        ) from exc


@dataclass
class InProcessOrdering(OrderingGateway):
    actions: OrderActions

    def mark_picked_up(self, order_id: int) -> None:
        with _ordering_call():
            self.actions.picked_up(order_id)

    def mark_delivered(self, order_id: int) -> str:
        with _ordering_call():
            return self.actions.delivered(order_id).delivery_address.district

    def job_details(self, order_id: int) -> OrderInfo:
        with _ordering_call():
            order = self.actions.job(order_id)
        return OrderInfo(
            restaurant_id=order.restaurant.restaurant_id,
            restaurant_name=order.restaurant.name,
            restaurant_district=order.restaurant.district,
            delivery_district=order.delivery_address.district,
            delivery_street=order.delivery_address.street,
            order_status=OrderStatus[order.status.name],
        )
