import re
from dataclasses import dataclass, field
from datetime import datetime

from .cart import Cart
from .catalog_types import Menu
from .money import Money
from .order import Order

EMAIL = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}")
LETTER = r"[^\W\d_]"
NAME = re.compile(rf"{LETTER}(?:{LETTER}|[ '.-])*")


@dataclass(frozen=True)
class Address:
    district: str
    street: str

    def __post_init__(self) -> None:
        for field_name in ("district", "street"):
            text = getattr(self, field_name).strip()
            if not text:
                raise ValueError(f"Enter a {field_name}.")
            object.__setattr__(self, field_name, text)


@dataclass
class Customer:
    customer_id: int | None
    name: str
    email: str
    address: Address
    cart: Cart = field(default_factory=Cart)

    def __post_init__(self) -> None:
        self.name = " ".join(self.name.split())
        if not 2 <= len(self.name) <= 50 or not NAME.fullmatch(self.name):
            raise ValueError(
                "Enter a name of 2 to 50 letters, spaces, apostrophes, dots and hyphens."
            )
        self.email = normalize_email(self.email)
        if self.address is None:
            raise ValueError("Enter a delivery address.")

    def place_order(self, menu: Menu, fee: Money, at: datetime) -> Order:
        """The repository clears the cart when it saves the order."""
        order = Order.from_cart(self, menu, fee, at)
        self.cart.refresh(menu)
        self.cart.check_basket(menu.listing.minimum_basket)
        return order


def normalize_email(email: str) -> str:
    email = email.strip()
    if not EMAIL.fullmatch(email):
        raise ValueError("Enter an e-mail address such as ada@example.com.")
    return email.lower()
