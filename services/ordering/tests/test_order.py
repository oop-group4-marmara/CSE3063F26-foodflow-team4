from dataclasses import FrozenInstanceError, replace
from decimal import Decimal

import pytest

from foodflow_ordering.domain.cart import Cart, CartLine
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.clock import Clock
from foodflow_ordering.domain.customer import Address, Customer
from foodflow_ordering.domain.district import District
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order import Order, OrderLine
from foodflow_ordering.domain.order_status import OrderStatus

from .fakes import FakeDeliveryGateway


@pytest.mark.parametrize(
    "origin, km, expected",
    [
        ("Kadıköy", "2.0", "29.00"),  # R01, same district
        ("Üsküdar", "5.2", "57.00"),  # R05
        ("Beşiktaş", "9.5", "85.00"),  # R02
        ("Other", "3.00", "36.00"),
        ("Other", "3.01", "43.00"),
    ],
)
def test_fee_per_started_kilometre(origin: str, km: str, expected: str) -> None:
    distances = {} if origin == "Kadıköy" else {"Kadıköy": Decimal(km)}
    district = District(origin, distances, Decimal("2.0"))

    assert district.distance_to("Kadıköy") == Decimal(km)
    assert district.delivery_fee_to("Kadıköy") == Money(Decimal(expected))


def test_unknown_district_has_no_default_fee() -> None:
    district = District("Kadıköy", {}, Decimal("2.0"))
    with pytest.raises(ValueError, match="Unknown district"):
        district.delivery_fee_to("Unknown")


@pytest.fixture
def checkout() -> tuple[Customer, Menu]:
    restaurant = RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy")
    listing = Listing(restaurant, "Turkish", True, Money(Decimal("150.00")))
    ayran = Item("A", "Ayran", Money(Decimal("25.00")), True)
    meal = Item("B", "Köfte", Money(Decimal("100.00")), True)
    menu = Menu(listing, {"Drinks": [ayran], "Main": [meal]})

    old_item = replace(ayran, name="Old name", price=Money(Decimal("20.00")))
    cart = Cart("R01", [CartLine(old_item, 2), CartLine(meal, 1)])
    return Customer(
        7, "Ada", "ada@example.com", Address("Kadıköy", "Moda"), cart
    ), menu


def test_receipt_keeps_current_menu_and_cart_values(
    checkout, fixed_clock: Clock
) -> None:
    customer, menu = checkout
    fee = District("Kadıköy", {}, Decimal("2.0")).delivery_fee_to("Kadıköy")
    order = Order.from_cart(customer, menu, fee, fixed_clock.now())

    assert len(customer.cart.lines) == 2
    assert order.order_id is None
    assert order.customer_id == 7
    assert order.placed_at == fixed_clock.now()
    assert order.payment_method == "CASH_ON_DELIVERY"
    assert order.status is OrderStatus.PLACED

    customer.cart.lines[0].quantity = 10
    customer.cart.lines.clear()
    customer.address = Address("Kadıköy", "Changed address")
    renamed = replace(menu.listing.restaurant, name="New restaurant name")
    menu.listing = replace(menu.listing, restaurant=renamed)
    menu.categories["Drinks"][0] = replace(
        menu.require_item("A"), name="New name", price=Money(Decimal("42.50"))
    )

    assert order.restaurant.restaurant_id == "R01"
    assert order.restaurant.name == "Kebapçı Mehmet"
    assert order.delivery_address.street == "Moda"
    assert order.lines[0] == OrderLine("A", "Ayran", Money(Decimal("25.00")), 2)
    assert order.lines[0].line_total() == Money(Decimal("50.00"))
    assert order.subtotal() == Money(Decimal("150.00"))
    assert order.delivery_fee == Money(Decimal("29.00"))
    assert order.total() == Money(Decimal("179.00"))
    with pytest.raises(FrozenInstanceError):
        order.lines[0].quantity = 3


def test_unavailable_item_leaves_cart_intact(checkout, fixed_clock: Clock) -> None:
    customer, menu = checkout
    menu.categories["Main"][0] = replace(menu.require_item("B"), available=False)
    with pytest.raises(Conflict, match="unavailable"):
        Order.from_cart(customer, menu, Money(Decimal("29.00")), fixed_clock.now())
    assert [line.quantity for line in customer.cart.lines] == [2, 1]
    assert customer.cart.lines[0].item.name == "Old name"


def test_missing_menu_item_leaves_cart_intact(checkout, fixed_clock: Clock) -> None:
    customer, menu = checkout
    del menu.categories["Main"]
    with pytest.raises(NotFound, match="Item"):
        Order.from_cart(customer, menu, Money(Decimal("29.00")), fixed_clock.now())
    assert [line.item.item_id for line in customer.cart.lines] == ["A", "B"]


@pytest.mark.parametrize("km", [Decimal(-1), Decimal("NaN"), Decimal("Infinity")])
def test_invalid_distances_are_refused(km: Decimal) -> None:
    with pytest.raises(ValueError):
        District("Kadıköy", {"Üsküdar": km}, Decimal("2.0"))


@pytest.mark.parametrize(
    "price, quantity", [("-1", 1), ("0", 1), ("20", 0), ("20", 21), ("20", True)]
)
def test_invalid_order_line_is_refused(price: str, quantity: int) -> None:
    with pytest.raises(ValueError):
        OrderLine("A", "Kebap", Money(Decimal(price)), quantity)


def test_receipt_requires_at_least_one_line(checkout, fixed_clock: Clock) -> None:
    customer, menu = checkout
    with pytest.raises(Conflict, match="Add an item"):
        Order(
            customer_id=customer.customer_id,
            restaurant=menu.listing.restaurant,
            delivery_address=customer.address,
            lines=[],
            delivery_fee=Money(Decimal("29.00")),
            placed_at=fixed_clock.now(),
        )


def test_checkout_requires_registered_customer_and_address(
    checkout, fixed_clock: Clock
) -> None:
    customer, menu = checkout
    fee = Money(Decimal("29.00"))
    customer.address = None
    with pytest.raises(Conflict, match="address"):
        Order.from_cart(customer, menu, fee, fixed_clock.now())
    customer.customer_id = None
    with pytest.raises(NotFound):
        Order.from_cart(customer, menu, fee, fixed_clock.now())


def test_checkout_requires_nonempty_cart_from_menu_restaurant(
    checkout, fixed_clock: Clock
) -> None:
    customer, menu = checkout
    fee = Money(Decimal("29.00"))
    customer.cart.restaurant_id = "R02"
    with pytest.raises(Conflict, match="restaurant"):
        Order.from_cart(customer, menu, fee, fixed_clock.now())
    customer.cart.lines.clear()
    with pytest.raises(Conflict, match="Add an item"):
        Order.from_cart(customer, menu, fee, fixed_clock.now())


def test_unnumbered_order_cannot_be_dispatched(checkout, fixed_clock: Clock) -> None:
    customer, menu = checkout
    order = Order.from_cart(customer, menu, Money(Decimal("29.00")), fixed_clock.now())
    delivery = FakeDeliveryGateway()
    with pytest.raises(Conflict, match="order number"):
        order.accept(20, delivery, fixed_clock)
    assert delivery.calls == []


def make_order(clock: Clock, status: OrderStatus = OrderStatus.PLACED) -> Order:
    return Order(
        order_id=42,
        customer_id=7,
        restaurant=RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy"),
        delivery_address=Address("Üsküdar", "Sahil"),
        lines=[OrderLine("A", "Kebap", Money(Decimal("175.00")), 1)],
        delivery_fee=Money(Decimal("57.00")),
        placed_at=clock.now(),
        status=status,
    )


@pytest.mark.parametrize("current", OrderStatus)
@pytest.mark.parametrize(
    "required, target",
    [
        (OrderStatus.PLACED, OrderStatus.ACCEPTED),
        (OrderStatus.PLACED, OrderStatus.REJECTED),
        (OrderStatus.PLACED, OrderStatus.CANCELLED),
        (OrderStatus.ACCEPTED, OrderStatus.READY),
        (OrderStatus.READY, OrderStatus.PICKED_UP),
        (OrderStatus.PICKED_UP, OrderStatus.DELIVERED),
    ],
)
def test_only_legal_order_transitions(
    current: OrderStatus, required: OrderStatus, target: OrderStatus, fixed_clock: Clock
) -> None:
    order = make_order(fixed_clock, current)
    delivery = FakeDeliveryGateway()
    commands = {
        OrderStatus.ACCEPTED: lambda: order.accept(20, delivery, fixed_clock),
        OrderStatus.REJECTED: lambda: order.reject("Sold out"),
        OrderStatus.CANCELLED: lambda: order.cancel(7),
        OrderStatus.READY: order.mark_ready,
        OrderStatus.PICKED_UP: order.mark_picked_up,
        OrderStatus.DELIVERED: order.mark_delivered,
    }

    if current is required:
        commands[target]()
        assert order.status is target
    else:
        with pytest.raises(Conflict):
            commands[target]()
        assert order.status is current
        assert order.reason is order.accepted_at is order.prep_minutes is None
        assert delivery.calls == []


@pytest.mark.parametrize("minutes", [4, 91, 5.0, 12.5, True, "20", None])
def test_invalid_prep_time_refused_before_dispatch(minutes, fixed_clock: Clock) -> None:
    order = make_order(fixed_clock)
    delivery = FakeDeliveryGateway()
    with pytest.raises(ValueError):
        order.accept(minutes, delivery, fixed_clock)
    assert delivery.calls == []
    assert order.status is OrderStatus.PLACED
    assert order.accepted_at is order.prep_minutes is None


def test_delivery_outage_leaves_order_unchanged(fixed_clock: Clock) -> None:
    order = make_order(fixed_clock)
    delivery = FakeDeliveryGateway(down=True)
    with pytest.raises(GatewayUnavailable):
        order.accept(20, delivery, fixed_clock)
    assert order.status is OrderStatus.PLACED
    assert order.accepted_at is order.prep_minutes is None


def test_only_ordering_customer_can_cancel(fixed_clock: Clock) -> None:
    order = make_order(fixed_clock)
    with pytest.raises(NotFound):
        order.cancel(8)
    assert order.status is OrderStatus.PLACED


@pytest.mark.parametrize("reason", ["", "   ", None])
def test_rejection_needs_a_reason(reason, fixed_clock: Clock) -> None:
    order = make_order(fixed_clock)
    with pytest.raises(ValueError):
        order.reject(reason)
    assert order.reason is None
    assert order.status is OrderStatus.PLACED
