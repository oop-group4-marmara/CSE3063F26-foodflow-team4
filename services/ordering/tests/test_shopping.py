from copy import deepcopy
from dataclasses import replace
from decimal import Decimal

import pytest

from foodflow_ordering.domain.cart import Cart
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.clock import Clock
from foodflow_ordering.domain.customer import Address, Customer
from foodflow_ordering.domain.district import District
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order import Order
from foodflow_ordering.domain.order_status import OrderStatus
from foodflow_ordering.domain.shopping import Shopping

from .fakes import FakeCatalogGateway

ADDRESS = Address("Kadıköy", "Moda Cad. 1")


def money(amount: str) -> Money:
    return Money(Decimal(amount))


class FakeCustomers:
    """Return the stored instance, so an edit without a save would show."""

    def __init__(self) -> None:
        self.rows: dict[int, Customer] = {}
        self.broken = False

    def get(self, id: int) -> Customer:
        if id not in self.rows:
            raise NotFound("Customer")
        return self.rows[id]

    def find_by_email(self, email: str) -> Customer | None:
        return next((c for c in self.rows.values() if c.email == email), None)

    def save(self, customer: Customer) -> Customer:
        if self.broken:
            raise OSError("Disk full.")
        if customer.customer_id is None:
            customer.customer_id = len(self.rows) + 1
        self.rows[customer.customer_id] = customer
        return customer


class FakeOrders:
    def __init__(self, customers: FakeCustomers) -> None:
        self.customers = customers
        self.rows: list[Order] = []

    def insert_and_clear_cart(self, order: Order) -> Order:
        order.order_id = len(self.rows) + 1
        self.rows.append(order)
        self.customers.get(order.customer_id).cart.clear()
        return order


class FakeDistricts:
    def __init__(self) -> None:
        km = {"Kadıköy": Decimal("9.5")}
        self.rows = {
            "Kadıköy": District("Kadıköy", {"Beşiktaş": Decimal("9.5")}, Decimal("2.0")),
            "Beşiktaş": District("Beşiktaş", km, Decimal("2.0")),
        }

    def get(self, name: str) -> District:
        if name not in self.rows:
            raise NotFound("District")
        return self.rows[name]


@pytest.fixture
def catalog() -> FakeCatalogGateway:
    def menu(id: str, name: str, cuisine: str, district: str, minimum: str) -> Menu:
        listing = Listing(RestaurantRef(id, name, district), cuisine, True, money(minimum))
        return Menu(
            listing,
            {
                "Main": [Item(f"{id}-01", "Main dish", money("150"), True)],
                "Drink": [
                    Item(f"{id}-02", "Ayran", money("45"), True),
                    Item(f"{id}-03", "Şalgam", money("45"), False),
                ],
            },
        )

    return FakeCatalogGateway(
        {
            "R01": menu("R01", "Kebapçı Mehmet", "Turkish", "Kadıköy", "150"),
            "R02": menu("R02", "Pizza Roma", "Italian", "Beşiktaş", "250"),
        }
    )


@pytest.fixture
def shopping(catalog: FakeCatalogGateway, fixed_clock: Clock) -> Shopping:
    customers = FakeCustomers()
    shopping = Shopping(customers, FakeOrders(customers), FakeDistricts(), catalog, fixed_clock)
    assert shopping.register("Ada", "ada@example.com", ADDRESS).customer_id == 1
    return shopping


def change_menu(catalog: FakeCatalogGateway, category: str, **values: object) -> None:
    items = catalog.menus["R01"].categories[category]
    items[0] = replace(items[0], **values)


def test_registers_and_logs_in_by_normalized_email(shopping: Shopping) -> None:
    bora = shopping.register("Bora", " Bora@Example.com ", ADDRESS)
    assert bora.customer_id == 2
    assert shopping.login("BORA@example.com ") == bora


def test_registration_refusals_save_nothing(shopping: Shopping) -> None:
    with pytest.raises(Conflict, match="already registered"):
        shopping.register("Other", "ADA@example.com", ADDRESS)
    with pytest.raises(ValueError, match="Unknown district: Ankara"):
        shopping.register("Bora", "bora@example.com", Address("Ankara", "Street"))
    with pytest.raises(ValueError):
        shopping.register("Bora", "bora", ADDRESS)
    assert [c.name for c in shopping.customers.rows.values()] == ["Ada"]


def test_login_refuses_unknown_and_invalid_emails(shopping: Shopping) -> None:
    with pytest.raises(NotFound, match="Customer not found."):
        shopping.login("nobody@example.com")
    with pytest.raises(ValueError):
        shopping.login("nobody")


def test_lists_restaurants_with_the_fee_to_the_customer(shopping: Shopping) -> None:
    fees = [
        (listing.restaurant.restaurant_id, fee)
        for listing, fee in shopping.restaurants(1, None, None)
    ]
    assert fees == [("R01", money("29")), ("R02", money("85"))]
    [(listing, _)] = shopping.restaurants(1, "ital", None)
    assert listing.restaurant.restaurant_id == "R02"
    [(listing, _)] = shopping.restaurants(1, None, "Beşiktaş")
    assert listing.restaurant.restaurant_id == "R02"
    assert shopping.restaurants(1, "Sushi", None) == []


def test_shows_a_menu_with_its_fee(shopping: Shopping, catalog: FakeCatalogGateway) -> None:
    assert shopping.menu(1, "R02") == (catalog.menus["R02"], money("85"))
    with pytest.raises(NotFound, match="Restaurant"):
        shopping.menu(1, "R99")


def test_unknown_customer_is_not_found(shopping: Shopping) -> None:
    for request in (
        lambda: shopping.restaurants(9, None, None),
        lambda: shopping.menu(9, "R01"),
        lambda: shopping.cart(9),
        lambda: shopping.add_item(9, "R01", "R01-01", 1),
        lambda: shopping.change_quantity(9, "R01-01", 1),
        lambda: shopping.remove_item(9, "R01-01"),
        lambda: shopping.clear_cart(9),
        lambda: shopping.place_order(9),
    ):
        with pytest.raises(NotFound, match="Customer"):
            request()


def test_adds_items_and_checks_opening_at_the_clock_time(
    shopping: Shopping, catalog: FakeCatalogGateway, fixed_clock: Clock
) -> None:
    shopping.add_item(1, "R01", "R01-01", 1)
    cart, fee = shopping.add_item(1, "R01", "R01-02", 2)
    assert (cart.subtotal(), fee, cart.total(fee)) == (money("240"), money("29"), money("269"))
    assert catalog.opening_checks == [("R01", fixed_clock.now())] * 2
    assert shopping.cart(1) == (cart, fee)


def test_adding_an_item_updates_the_other_prices(
    shopping: Shopping, catalog: FakeCatalogGateway
) -> None:
    shopping.add_item(1, "R01", "R01-01", 1)
    change_menu(catalog, "Main", price=money("160"))
    cart, _ = shopping.add_item(1, "R01", "R01-02", 1)
    assert cart.subtotal() == money("205")


def test_refused_additions_leave_the_cart_unchanged(
    shopping: Shopping, catalog: FakeCatalogGateway
) -> None:
    shopping.add_item(1, "R01", "R01-02", 3)
    before = deepcopy(shopping.customers.get(1))
    for restaurant_id, item_id, quantity, error in (
        ("R01", "R01-02", 18, ValueError),
        ("R01", "R01-03", 1, Conflict),
        ("R01", "R01-99", 1, NotFound),
        ("R02", "R02-01", 1, Conflict),
        ("R99", "R99-01", 1, NotFound),
    ):
        with pytest.raises(error):
            shopping.add_item(1, restaurant_id, item_id, quantity)
    listing = catalog.menus["R01"].listing
    catalog.menus["R01"].listing = replace(listing, open=False)
    with pytest.raises(Conflict, match="closed"):
        shopping.add_item(1, "R01", "R01-01", 1)
    catalog.down = True
    with pytest.raises(GatewayUnavailable):
        shopping.add_item(1, "R01", "R01-01", 1)
    assert shopping.customers.get(1) == before


def test_a_failed_save_leaves_the_cart_unchanged(shopping: Shopping) -> None:
    shopping.add_item(1, "R01", "R01-02", 3)
    before = deepcopy(shopping.customers.get(1))
    shopping.customers.broken = True
    for edit in (
        lambda: shopping.add_item(1, "R01", "R01-01", 1),
        lambda: shopping.change_quantity(1, "R01-02", 5),
        lambda: shopping.remove_item(1, "R01-02"),
        lambda: shopping.clear_cart(1),
    ):
        with pytest.raises(OSError):
            edit()
        assert shopping.customers.get(1) == before


def test_viewing_the_cart_shows_current_values(
    shopping: Shopping, catalog: FakeCatalogGateway
) -> None:
    shopping.add_item(1, "R01", "R01-02", 2)
    change_menu(catalog, "Drink", price=money("50"), available=False)
    cart, _ = shopping.cart(1)
    assert cart.subtotal() == money("100")
    assert not cart.lines[0].item.available


def test_the_cart_can_be_edited_while_catalog_is_down(
    shopping: Shopping, catalog: FakeCatalogGateway
) -> None:
    shopping.add_item(1, "R01", "R01-01", 1)
    shopping.add_item(1, "R01", "R01-02", 2)
    catalog.down = True
    with pytest.raises(GatewayUnavailable):
        shopping.cart(1)
    shopping.change_quantity(1, "R01-01", 5)
    shopping.remove_item(1, "R01-02")
    assert [line.quantity for line in shopping.customers.get(1).cart.lines] == [5]
    shopping.clear_cart(1)
    assert shopping.cart(1) == (Cart(), money("0"))


def test_places_an_order_at_exactly_the_minimum(
    shopping: Shopping, catalog: FakeCatalogGateway, fixed_clock: Clock
) -> None:
    shopping.add_item(1, "R01", "R01-01", 1)
    order = shopping.place_order(1)
    assert (order.order_id, order.customer_id, order.status) == (1, 1, OrderStatus.PLACED)
    assert (order.subtotal(), order.total()) == (money("150"), money("179"))
    assert (order.placed_at, order.delivery_address) == (fixed_clock.now(), ADDRESS)
    assert catalog.opening_checks[-1] == ("R01", fixed_clock.now())
    assert shopping.cart(1) == (Cart(), money("0"))


def test_the_order_uses_current_prices(shopping: Shopping, catalog: FakeCatalogGateway) -> None:
    shopping.add_item(1, "R01", "R01-01", 1)
    change_menu(catalog, "Main", price=money("149.99"))
    with pytest.raises(Conflict, match="minimum basket is 150.00 TL"):
        shopping.place_order(1)
    change_menu(catalog, "Main", price=money("160"))
    assert shopping.place_order(1).subtotal() == money("160")


def test_refused_orders_keep_the_cart_and_save_nothing(
    shopping: Shopping, catalog: FakeCatalogGateway
) -> None:
    with pytest.raises(Conflict, match="Add an item"):
        shopping.place_order(1)
    shopping.add_item(1, "R01", "R01-02", 3)
    before = deepcopy(shopping.customers.get(1))
    with pytest.raises(Conflict, match="minimum basket"):
        shopping.place_order(1)
    change_menu(catalog, "Drink", available=False)
    with pytest.raises(Conflict, match="unavailable"):
        shopping.place_order(1)
    listing = catalog.menus["R01"].listing
    catalog.menus["R01"].listing = replace(listing, open=False)
    with pytest.raises(Conflict, match="closed"):
        shopping.place_order(1)
    catalog.down = True
    with pytest.raises(GatewayUnavailable):
        shopping.place_order(1)
    assert shopping.customers.get(1) == before
    assert shopping.orders.rows == []
