"""Request and response shapes of docs/api/ordering.md. They are never stored."""

from __future__ import annotations

from datetime import datetime
from decimal import Decimal
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, StrictInt
from pydantic.alias_generators import to_camel

from ..domain.cart import Cart, CartLine
from ..domain.catalog_types import Item, Listing, Menu, RestaurantRef
from ..domain.customer import Address, Customer
from ..domain.money import Money
from ..domain.order import Order, OrderLine, OrderView
from ..domain.order_status import OrderStatus

RESTAURANT_ID = "^R[0-9]+$"
ITEM_ID = "^R[0-9]+-[0-9]+$"
# SQLite cannot hold a larger integer.
MAX_NUMBER = 2**63 - 1


class CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True)


class AddressIn(CamelModel):
    district: str
    street: str


class RegistrationIn(CamelModel):
    name: str
    email: str
    address: AddressIn


class LoginIn(CamelModel):
    email: str


class AddItemIn(CamelModel):
    restaurant_id: Annotated[str, Field(pattern=RESTAURANT_ID)]
    item_id: Annotated[str, Field(pattern=ITEM_ID)]
    quantity: StrictInt


class QuantityIn(CamelModel):
    quantity: StrictInt


class CancelIn(CamelModel):
    customer_id: Annotated[StrictInt, Field(gt=0, le=MAX_NUMBER)]


class AcceptIn(CamelModel):
    prep_minutes: StrictInt


class RejectIn(CamelModel):
    reason: str


class AddressOut(CamelModel):
    district: str
    street: str

    @classmethod
    def of(cls, address: Address) -> AddressOut:
        return cls(district=address.district, street=address.street)


class CustomerOut(CamelModel):
    customer_id: int
    name: str
    email: str
    address: AddressOut

    @classmethod
    def of(cls, customer: Customer) -> CustomerOut:
        assert customer.customer_id is not None
        return cls(
            customer_id=customer.customer_id,
            name=customer.name,
            email=customer.email,
            address=AddressOut.of(customer.address),
        )


class RestaurantRefOut(CamelModel):
    restaurant_id: str
    name: str
    district: str

    @classmethod
    def of(cls, restaurant: RestaurantRef) -> RestaurantRefOut:
        return cls(
            restaurant_id=restaurant.restaurant_id,
            name=restaurant.name,
            district=restaurant.district,
        )


class RestaurantOut(RestaurantRefOut):
    cuisine: str
    open: bool
    minimum_basket: Decimal
    delivery_fee: Decimal

    @classmethod
    def of_listing(cls, listing: Listing, fee: Money) -> RestaurantOut:
        return cls(
            restaurant_id=listing.restaurant.restaurant_id,
            name=listing.restaurant.name,
            district=listing.restaurant.district,
            cuisine=listing.cuisine,
            open=listing.open,
            minimum_basket=listing.minimum_basket.amount,
            delivery_fee=fee.amount,
        )


class ItemOut(CamelModel):
    item_id: str
    name: str
    price: Decimal
    available: bool

    @classmethod
    def of(cls, item: Item) -> ItemOut:
        return cls(
            item_id=item.item_id,
            name=item.name,
            price=item.price.amount,
            available=item.available,
        )


class MenuOut(CamelModel):
    restaurant: RestaurantOut
    categories: dict[str, list[ItemOut]]

    @classmethod
    def of(cls, menu: Menu, fee: Money) -> MenuOut:
        return cls(
            restaurant=RestaurantOut.of_listing(menu.listing, fee),
            categories={
                category: [ItemOut.of(item) for item in items]
                for category, items in menu.categories.items()
            },
        )


class LineOut(CamelModel):
    item_id: str
    item_name: str
    unit_price: Decimal
    quantity: int
    line_total: Decimal

    @classmethod
    def of(cls, line: OrderLine) -> LineOut:
        return cls(
            item_id=line.item_id,
            item_name=line.item_name,
            unit_price=line.unit_price.amount,
            quantity=line.quantity,
            line_total=line.line_total().amount,
        )


class CartLineOut(LineOut):
    available: bool

    @classmethod
    def of_cart(cls, line: CartLine) -> CartLineOut:
        return cls(
            item_id=line.item.item_id,
            item_name=line.item.name,
            unit_price=line.item.price.amount,
            quantity=line.quantity,
            line_total=line.line_total().amount,
            available=line.item.available,
        )


class CartOut(CamelModel):
    restaurant_id: str | None
    lines: list[CartLineOut]
    subtotal: Decimal
    delivery_fee: Decimal
    total: Decimal

    @classmethod
    def of(cls, cart: Cart, fee: Money) -> CartOut:
        return cls(
            restaurant_id=cart.restaurant_id,
            lines=[CartLineOut.of_cart(line) for line in cart.lines],
            subtotal=cart.subtotal().amount,
            delivery_fee=fee.amount,
            total=cart.total(fee).amount,
        )


class StatusOut(CamelModel):
    order_id: int
    status: OrderStatus

    @classmethod
    def of(cls, order: Order) -> StatusOut:
        return cls(order_id=order.require_id(), status=order.status)


class ReceiptOut(StatusOut):
    restaurant: RestaurantRefOut
    delivery_address: AddressOut
    lines: list[LineOut]
    subtotal: Decimal
    delivery_fee: Decimal
    total: Decimal
    placed_at: datetime
    payment_method: Literal["CASH_ON_DELIVERY"]

    @classmethod
    def of(cls, order: Order) -> ReceiptOut:
        return cls(
            order_id=order.require_id(),
            status=order.status,
            restaurant=RestaurantRefOut.of(order.restaurant),
            delivery_address=AddressOut.of(order.delivery_address),
            lines=[LineOut.of(line) for line in order.lines],
            subtotal=order.subtotal().amount,
            delivery_fee=order.delivery_fee.amount,
            total=order.total().amount,
            placed_at=order.placed_at,
            payment_method=order.payment_method,
        )


class OrderViewOut(ReceiptOut):
    prep_minutes: int | None
    accepted_at: datetime | None
    reason: str | None
    courier_id: str | None

    @classmethod
    def of_view(cls, view: OrderView) -> OrderViewOut:
        return cls(
            **ReceiptOut.of(view.order).model_dump(),
            prep_minutes=view.order.prep_minutes,
            accepted_at=view.order.accepted_at,
            reason=view.order.reason,
            courier_id=view.courier_id,
        )


class AcceptanceOut(StatusOut):
    prep_minutes: int
    accepted_at: datetime
    courier_id: str | None

    @classmethod
    def of_view(cls, view: OrderView) -> AcceptanceOut:
        order = view.order
        assert order.prep_minutes is not None and order.accepted_at is not None
        return cls(
            order_id=order.require_id(),
            status=order.status,
            prep_minutes=order.prep_minutes,
            accepted_at=order.accepted_at,
            courier_id=view.courier_id,
        )


class JobOut(StatusOut):
    restaurant: RestaurantRefOut
    delivery_address: AddressOut

    @classmethod
    def of(cls, order: Order) -> JobOut:
        return cls(
            order_id=order.require_id(),
            status=order.status,
            restaurant=RestaurantRefOut.of(order.restaurant),
            delivery_address=AddressOut.of(order.delivery_address),
        )


class CompletionOut(StatusOut):
    delivery_district: str

    @classmethod
    def of(cls, order: Order) -> CompletionOut:
        return cls(
            order_id=order.require_id(),
            status=order.status,
            delivery_district=order.delivery_address.district,
        )


class ErrorOut(CamelModel):
    detail: str
