from dataclasses import dataclass, field
from decimal import Decimal

from .catalog_types import Item, Menu
from .errors import Conflict, NotFound
from .money import Money


@dataclass
class CartLine:
    item: Item
    quantity: int

    def __post_init__(self) -> None:
        self.set_quantity(self.quantity)

    def set_quantity(self, quantity: int) -> None:
        if type(quantity) is not int or not 1 <= quantity <= 20:
            raise ValueError("The quantity of an item must be from 1 to 20.")
        self.quantity = quantity

    def line_total(self) -> Money:
        return self.item.price * self.quantity


@dataclass
class Cart:
    """Hold items from one restaurant. An empty cart has no restaurant."""

    restaurant_id: str | None = None
    lines: list[CartLine] = field(default_factory=list)

    def add_item(self, menu: Menu, item_id: str, quantity: int) -> None:
        restaurant_id = menu.listing.restaurant.restaurant_id
        if self.lines and self.restaurant_id != restaurant_id:
            raise Conflict("Empty the cart before adding items from another restaurant.")
        item = menu.require_item(item_id)
        if not item.available:
            raise Conflict(f"{item.name} is unavailable.")
        added = CartLine(item, quantity)
        for line in self.lines:
            if line.item.item_id == item_id:
                line.set_quantity(line.quantity + quantity)
                line.item = item
                return
        self.lines.append(added)
        self.restaurant_id = restaurant_id

    def change_quantity(self, item_id: str, quantity: int) -> None:
        self._line(item_id).set_quantity(quantity)

    def remove_item(self, item_id: str) -> None:
        self.lines.remove(self._line(item_id))
        if not self.lines:
            self.clear()

    def clear(self) -> None:
        self.lines.clear()
        self.restaurant_id = None

    def refresh(self, menu: Menu) -> None:
        """Take the current names, prices and availability, and keep the quantities."""
        items = [menu.require_item(line.item.item_id) for line in self.lines]
        for line, item in zip(self.lines, items, strict=True):
            line.item = item

    def check_basket(self, minimum: Money) -> None:
        if self.subtotal().amount < minimum.amount:
            raise Conflict(f"The minimum basket is {minimum.amount} TL before the delivery fee.")

    def subtotal(self) -> Money:
        return sum((line.line_total() for line in self.lines), Money(Decimal("0.00")))

    def total(self, fee: Money) -> Money:
        return self.subtotal() + fee

    def _line(self, item_id: str) -> CartLine:
        for line in self.lines:
            if line.item.item_id == item_id:
                return line
        raise NotFound("Cart item")
