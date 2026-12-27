from dataclasses import dataclass

from .errors import NotFound
from .money import Money


@dataclass(frozen=True)
class RestaurantRef:
    restaurant_id: str
    name: str
    district: str


@dataclass(frozen=True)
class Listing:
    restaurant: RestaurantRef
    cuisine: str
    open: bool
    minimum_basket: Money


@dataclass(frozen=True)
class Item:
    item_id: str
    name: str
    price: Money
    available: bool


@dataclass
class Menu:
    listing: Listing
    categories: dict[str, list[Item]]

    def require_item(self, item_id: str) -> Item:
        for items in self.categories.values():
            for item in items:
                if item.item_id == item_id:
                    return item
        raise NotFound("Item")
