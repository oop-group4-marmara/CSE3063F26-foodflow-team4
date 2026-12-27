from dataclasses import dataclass

from .money import Money


@dataclass
class MenuItem:
    item_id: str
    name: str
    category: str
    price: Money
    available: bool = True

    def __post_init__(self) -> None:
        for field_name in ("item_id", "name", "category"):
            if not getattr(self, field_name).strip():
                raise ValueError(f"{field_name} must not be blank.")
        self.change_price(self.price)

    def change_price(self, price: Money) -> None:
        if price.amount <= 0:
            raise ValueError("Price must be positive.")
        self.price = price

    def set_available(self, available: bool) -> None:
        self.available = available
