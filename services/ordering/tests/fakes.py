from dataclasses import dataclass, field
from datetime import datetime

from foodflow_ordering.domain.catalog_types import Item, Listing, Menu
from foodflow_ordering.domain.errors import GatewayUnavailable, NotFound
from foodflow_ordering.domain.gateways import CatalogGateway, DeliveryGateway


# Checkout inputs until the customer and cart types from #180 are available.
@dataclass(frozen=True)
class FakeAddress:
    district: str
    street: str


@dataclass
class FakeCartLine:
    item: Item
    quantity: int


@dataclass
class FakeCart:
    restaurant_id: str | None = None
    lines: list[FakeCartLine] = field(default_factory=list)


@dataclass
class FakeCustomer:
    customer_id: int | None
    address: FakeAddress | None
    cart: FakeCart = field(default_factory=FakeCart)


@dataclass
class FakeCatalogGateway(CatalogGateway):
    """Serve the given menus by restaurant ID. Set down to simulate an outage."""

    menus: dict[str, Menu] = field(default_factory=dict)
    opening_checks: list[tuple[str, datetime]] = field(default_factory=list)
    down: bool = False

    def restaurants(self, cuisine: str | None, district: str | None) -> list[Listing]:
        self._require_up()
        return [
            menu.listing
            for _, menu in sorted(self.menus.items())
            if _fold(cuisine or "") in _fold(menu.listing.cuisine)
            and _fold(district or "") in _fold(menu.listing.restaurant.district)
        ]

    def menu(self, restaurant_id: str) -> Menu:
        self._require_up()
        if restaurant_id not in self.menus:
            raise NotFound("Restaurant")
        return self.menus[restaurant_id]

    def is_open(self, restaurant_id: str, at: datetime) -> bool:
        self.opening_checks.append((restaurant_id, at))
        return self.menu(restaurant_id).listing.open

    def _require_up(self) -> None:
        if self.down:
            raise GatewayUnavailable("Catalog")


@dataclass
class FakeDeliveryGateway(DeliveryGateway):
    """Assign courier_id to each new order. None means the order waits."""

    courier_id: str | None = None
    assignments: dict[int, str | None] = field(default_factory=dict)
    calls: list[tuple[str, int]] = field(default_factory=list)
    down: bool = False

    def assign(self, order_id: int, restaurant_district: str) -> str | None:
        self._record("assign", order_id)
        return self.assignments.setdefault(order_id, self.courier_id)

    def courier_for(self, order_id: int) -> str | None:
        self._record("courier_for", order_id)
        if order_id not in self.assignments:
            raise NotFound("Order")
        return self.assignments[order_id]

    def _record(self, method: str, order_id: int) -> None:
        self.calls.append((method, order_id))
        if self.down:
            raise GatewayUnavailable("Delivery")


def _fold(text: str) -> str:
    # Catalog treats I, İ, ı and i as the same letter.
    return text.strip().replace("İ", "I").upper()
