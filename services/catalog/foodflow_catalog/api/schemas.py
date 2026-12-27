from __future__ import annotations

from datetime import datetime
from decimal import Decimal
from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field, StrictBool, StringConstraints
from pydantic.alias_generators import to_camel

from ..domain.menu_item import MenuItem
from ..domain.restaurant import Restaurant

Text = Annotated[str, StringConstraints(strip_whitespace=True)]
Price = Annotated[Decimal, Field(decimal_places=2)]


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class OwnerLoginIn(CamelModel):
    restaurant_id: Text
    pin: str


class NewItemIn(CamelModel):
    name: Text
    category: Text
    price: Price


class ItemChangeIn(CamelModel):
    price: Price | None = None
    available: StrictBool | None = None


class ListingOut(CamelModel):
    restaurant_id: str
    name: str
    district: str
    cuisine: str
    open: bool
    minimum_basket: Decimal

    @classmethod
    def of(cls, restaurant: Restaurant, is_open: bool) -> ListingOut:
        return cls(
            restaurant_id=restaurant.restaurant_id,
            name=restaurant.name,
            district=restaurant.district,
            cuisine=restaurant.cuisine,
            open=is_open,
            minimum_basket=restaurant.minimum_basket.amount,
        )


class ItemOut(CamelModel):
    item_id: str
    name: str
    category: str
    price: Decimal
    available: bool

    @classmethod
    def of(cls, item: MenuItem) -> ItemOut:
        return cls(
            item_id=item.item_id,
            name=item.name,
            category=item.category,
            price=item.price.amount,
            available=item.available,
        )


class MenuOut(CamelModel):
    restaurant: ListingOut
    categories: dict[str, list[ItemOut]]


class OpenOut(CamelModel):
    restaurant_id: str
    at: datetime
    open: bool


class OwnerOut(CamelModel):
    restaurant_id: str
    name: str


class ErrorOut(CamelModel):
    detail: str
