from datetime import datetime
from decimal import Decimal
from pathlib import Path

import pytest

import foodflow_ordering
from foodflow_ordering.dal.unit_of_work import SqliteUnitOfWork
from foodflow_ordering.domain.cart import Cart, CartLine
from foodflow_ordering.domain.catalog_types import Item, RestaurantRef
from foodflow_ordering.domain.customer import Address, Customer
from foodflow_ordering.domain.errors import NotFound
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order import Order, OrderLine
from foodflow_ordering.domain.order_status import OrderStatus, OrderStatusConflict

DATA = Path(foodflow_ordering.__file__).parent / "data"
NOW = datetime(2026, 11, 20, 21, 30)


def money(value: str) -> Money:
    return Money(Decimal(value))


def make_customer(
    name: str = "Ada",
    email: str = "ada@example.com",
) -> Customer:
    item = Item("R01-01", "Adana", money("150"), True)
    return Customer(
        customer_id=None,
        name=name,
        email=email,
        address=Address("Kadıköy", "Moda Cad. 1"),
        cart=Cart(
            restaurant_id="R01",
            lines=[CartLine(item=item, quantity=2)],
        ),
    )


def make_order(customer_id: int) -> Order:
    return Order(
        customer_id=customer_id,
        restaurant=RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy"),
        delivery_address=Address("Kadıköy", "Moda Cad. 1"),
        lines=[
            OrderLine("R01-01", "Adana", money("150"), quantity=2),
        ],
        delivery_fee=money("29"),
        placed_at=NOW,
    )


class FakeDelivery:
    def assign(self, order_id: int, restaurant_district: str) -> str:
        return "C01"


class FixedClock:
    def now(self) -> datetime:
        return NOW


def new_database(path: Path) -> SqliteUnitOfWork:
    uow = SqliteUnitOfWork(path)
    uow.create_schema()

    with uow:
        uow.districts.seed(DATA / "districts.json")
        uow.commit()

    return uow


def test_customer_and_cart_round_trip_survives_restart(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        customer = uow.customers.save(make_customer())
        assert customer.customer_id is not None
        customer_id = customer.customer_id
        uow.commit()

    with uow:
        stored = uow.customers.get(customer_id)
        found_by_email = uow.customers.find_by_email("ada@example.com")

    assert stored.name == "Ada"
    assert stored.email == "ada@example.com"
    assert stored.address == Address("Kadıköy", "Moda Cad. 1")
    assert stored.cart.restaurant_id == "R01"
    assert len(stored.cart.lines) == 1
    assert stored.cart.lines[0].item.item_id == "R01-01"
    assert stored.cart.lines[0].quantity == 2
    assert found_by_email is not None
    assert found_by_email.customer_id == stored.customer_id


def test_customer_save_without_commit_is_discarded(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        uow.customers.save(make_customer())

    with uow:
        assert uow.customers.find_by_email("ada@example.com") is None


def test_insert_and_clear_cart_without_commit_is_discarded(
    tmp_path: Path,
) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        customer = uow.customers.save(make_customer())
        assert customer.customer_id is not None
        customer_id = customer.customer_id
        uow.commit()

    with uow:
        order = uow.orders.insert_and_clear_cart(make_order(customer_id))
        assert order.order_id is not None
        order_id = order.order_id

    with uow:
        stored_customer = uow.customers.get(customer_id)
        assert stored_customer.cart.restaurant_id == "R01"
        assert len(stored_customer.cart.lines) == 1
        with pytest.raises(NotFound):
            uow.orders.get(order_id)

def test_order_numbers_increase_across_restarts(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        customer = uow.customers.save(make_customer())
        assert customer.customer_id is not None
        customer_id = customer.customer_id
        first = uow.orders.insert_and_clear_cart(make_order(customer_id))
        uow.commit()

    with uow:
        customer = uow.customers.get(customer_id)
        customer.cart = make_customer().cart
        uow.customers.save(customer)
        second = uow.orders.insert_and_clear_cart(make_order(customer_id))
        uow.commit()

    assert first.order_id is not None
    assert second.order_id is not None
    assert second.order_id > first.order_id


def test_order_round_trip_and_repository_queries(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        customer = uow.customers.save(make_customer())
        assert customer.customer_id is not None
        order = uow.orders.insert_and_clear_cart(
            make_order(customer.customer_id)
        )
        uow.commit()

    with uow:
        stored = uow.orders.get(order.order_id)
        customer_orders = uow.orders.by_customer(order.customer_id)
        restaurant_orders = uow.orders.by_restaurant("R01", None)
        placed_orders = uow.orders.by_restaurant("R01", OrderStatus.PLACED)

    assert stored.order_id == order.order_id
    assert stored.customer_id == order.customer_id
    assert stored.restaurant == order.restaurant
    assert stored.delivery_address == order.delivery_address
    assert stored.lines == order.lines
    assert stored.delivery_fee == order.delivery_fee
    assert stored.placed_at == order.placed_at
    assert stored.status is OrderStatus.PLACED

    assert [item.order_id for item in customer_orders] == [stored.order_id]
    assert [item.order_id for item in restaurant_orders] == [stored.order_id]
    assert [item.order_id for item in placed_orders] == [stored.order_id]


def test_stale_status_update_is_refused_and_transaction_rolled_back(
    tmp_path: Path,
) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        customer = uow.customers.save(make_customer())
        assert customer.customer_id is not None
        order = uow.orders.insert_and_clear_cart(
            make_order(customer.customer_id)
        )
        assert order.order_id is not None
        customer_id = customer.customer_id
        order_id = order.order_id
        uow.commit()

    with uow:
        stale = uow.orders.get(order_id)

    with uow:
        current = uow.orders.get(order_id)
        current.accept(20, FakeDelivery(), FixedClock())
        uow.orders.save(current, OrderStatus.PLACED)
        uow.commit()

    stale.cancel(customer_id)

    with pytest.raises(OrderStatusConflict), uow:
        uow.customers.save(make_customer("Bora", "bora@example.com"))
        uow.orders.save(stale, OrderStatus.PLACED)

    with uow:
        assert uow.orders.get(order_id).status is OrderStatus.ACCEPTED
        assert uow.customers.find_by_email("bora@example.com") is None


def test_district_round_trip(tmp_path: Path) -> None:
    uow = new_database(tmp_path / "ordering.db")

    with uow:
        kadikoy = uow.districts.get("Kadıköy")

    assert kadikoy.distance_to("Kadıköy") == Decimal("2.0")
    assert kadikoy.distance_to("Üsküdar") == Decimal("5.2")
    assert kadikoy.delivery_fee_to("Üsküdar").amount == Decimal("57.00")