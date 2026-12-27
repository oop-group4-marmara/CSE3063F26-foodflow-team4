from dataclasses import dataclass, field
from datetime import datetime

from .errors import NotFound
from .menu_item import MenuItem
from .money import Money
from .opening_hours import OpeningHours


@dataclass
class Restaurant:
    restaurant_id: str
    name: str
    cuisine: str
    district: str
    minimum_basket: Money
    owner_pin: str = field(repr=False)
    opening_hours: OpeningHours
    menu: list[MenuItem] = field(default_factory=list)

    def __post_init__(self) -> None:
        for field_name in ("restaurant_id", "name", "cuisine", "district", "owner_pin"):
            if not getattr(self, field_name).strip():
                raise ValueError(f"{field_name} must not be blank.")
        self.menu = list(self.menu)
        if len({item.item_id for item in self.menu}) != len(self.menu):
            raise ValueError("Menu item IDs must be unique.")

    def matches(self, cuisine: str | None, district: str | None) -> bool:
        return _contains(self.cuisine, cuisine) and _contains(self.district, district)

    def is_open(self, at: datetime) -> bool:
        return self.opening_hours.is_open(at)

    def check_pin(self, pin: str) -> bool:
        return self.owner_pin == pin.strip()

    def items_by_category(self) -> dict[str, list[MenuItem]]:
        categories: dict[str, list[MenuItem]] = {}
        for item in self.menu:
            categories.setdefault(item.category, []).append(item)
        return categories

    def item(self, item_id: str) -> MenuItem:
        for item in self.menu:
            if item.item_id == item_id:
                return item
        raise NotFound("Item")

    def add_item(self, name: str, category: str, price: Money) -> MenuItem:
        item = MenuItem(self._next_item_id(), name, category, price)
        self.menu.append(item)
        return item

    def _next_item_id(self) -> str:
        existing = {item.item_id for item in self.menu}
        number = len(self.menu) + 1
        item_id = self._item_id(number)
        while item_id in existing:
            number += 1
            item_id = self._item_id(number)
        return item_id

    def _item_id(self, number: int) -> str:
        padded_number = f"{number:02d}"
        return f"{self.restaurant_id}-{padded_number}"


def _contains(value: str, text: str | None) -> bool:
    return _fold(text.strip() if text else "") in _fold(value)


def _fold(text: str) -> str:
    # Python keeps I, İ and ı apart when ignoring case, so KADIKÖY would miss Kadıköy.
    return text.replace("İ", "I").upper()
