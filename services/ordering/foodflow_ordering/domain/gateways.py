from datetime import datetime
from typing import Protocol

from .catalog_types import Listing, Menu


class CatalogGateway(Protocol):
    def restaurants(self, cuisine: str | None, district: str | None) -> list[Listing]: ...

    def menu(self, restaurant_id: str) -> Menu: ...

    def is_open(self, restaurant_id: str, at: datetime) -> bool: ...


class DeliveryGateway(Protocol):
    def assign(self, order_id: int, restaurant_district: str) -> str | None: ...

    def courier_for(self, order_id: int) -> str | None: ...
