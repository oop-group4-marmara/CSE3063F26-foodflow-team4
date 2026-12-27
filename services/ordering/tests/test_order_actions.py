from decimal import Decimal

import pytest

from foodflow_ordering.domain.catalog_types import RestaurantRef
from foodflow_ordering.domain.clock import Clock
from foodflow_ordering.domain.customer import Address, Customer
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order import Order, OrderLine
from foodflow_ordering.domain.order_actions import OrderActions
from foodflow_ordering.domain.order_status import OrderStatus, OrderStatusConflict

from .fakes import FakeDeliveryGateway


class FakeCustomers:
    def __init__(self, *customers: Customer) -> None:
        self.rows = {customer.customer_id: customer for customer in customers}

    def get(self, id: int) -> Customer:
        if id not in self.rows:
            raise NotFound("Customer")
        return self.rows[id]


class FakeOrders:
    """Keep the stored object until a conditional save succeeds."""

    def __init__(self, *orders: Order) -> None:
        self.rows = {order.order_id: order for order in orders}
        self.saves = []

    def get(self, id: int) -> Order:
        if id not in self.rows:
            raise NotFound("Order")
        return self.rows[id]

    def by_customer(self, id: int) -> list[Order]:
        return [o for o in self.rows.values() if o.customer_id == id]

    def by_restaurant(self, id: str, status: OrderStatus | None) -> list[Order]:
        return [
            o
            for o in self.rows.values()
            if o.restaurant.restaurant_id == id
            and (status is None or o.status == status)
        ]

    def save(self, order: Order, expected_status: OrderStatus) -> None:
        self.saves.append((order.order_id, expected_status, order.status))
        if self.get(order.order_id).status != expected_status:
            raise OrderStatusConflict(order.order_id, expected_status)
        self.rows[order.order_id] = order


@pytest.fixture
def actions(fixed_clock: Clock) -> OrderActions:
    address = Address("Üsküdar", "Sahil")
    customers = FakeCustomers(
        Customer(7, "Ada", "ada@example.com", address),
        Customer(8, "Bora", "bora@example.com", address),
    )
    r01 = RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy")
    r02 = RestaurantRef("R02", "Pizza Roma", "Beşiktaş")

    def placed(
        number: int, customer: int = 7, restaurant: RestaurantRef = r01
    ) -> Order:
        return Order(
            order_id=number,
            customer_id=customer,
            restaurant=restaurant,
            delivery_address=address,
            lines=[OrderLine("A", "Kebap", Money(Decimal("175.00")), 1)],
            delivery_fee=Money(Decimal("57.00" if restaurant == r01 else "92.00")),
            placed_at=fixed_clock.now(),
        )

    orders = FakeOrders(placed(3), placed(1), placed(2), placed(4, 8, r02))
    return OrderActions(customers, orders, FakeDeliveryGateway(), fixed_clock)


@pytest.mark.parametrize("minutes, courier", [(5, "C01"), (90, None)])
def test_accept_dispatches_before_save_then_allows_ready(
    actions: OrderActions, minutes: int, courier: str | None
) -> None:
    class CheckDispatch(FakeDeliveryGateway):
        def assign(self, order_id: int, restaurant_district: str) -> str | None:
            assert restaurant_district == "Kadıköy"
            assert actions.orders.saves == []
            assert actions.job(order_id).status is OrderStatus.PLACED
            return super().assign(order_id, restaurant_district)

    actions.delivery = CheckDispatch(courier_id=courier)
    view = actions.accept(1, "R01", minutes)

    assert view.courier_id == courier
    assert view.order.status is OrderStatus.ACCEPTED
    assert view.order.prep_minutes == minutes
    assert view.order.accepted_at == actions.clock.now()
    assert actions.ready(1, "R01").status is OrderStatus.READY
    assert actions.orders.saves == [
        (1, OrderStatus.PLACED, OrderStatus.ACCEPTED),
        (1, OrderStatus.ACCEPTED, OrderStatus.READY),
    ]
    assert actions.delivery.calls == [("assign", 1)]


def test_delivery_callbacks_use_local_data_only(actions: OrderActions) -> None:
    actions.delivery.courier_id = "C01"
    actions.accept(1, "R01", 20)
    actions.ready(1, "R01")
    actions.delivery.calls.clear()

    assert actions.job(1).status is OrderStatus.READY
    assert actions.picked_up(1).status is OrderStatus.PICKED_UP
    completed = actions.delivered(1)
    assert completed.status is OrderStatus.DELIVERED
    assert completed.delivery_address.district == "Üsküdar"
    assert actions.orders.saves[-2:] == [
        (1, OrderStatus.READY, OrderStatus.PICKED_UP),
        (1, OrderStatus.PICKED_UP, OrderStatus.DELIVERED),
    ]
    assert actions.delivery.calls == []


def test_cancel_and_reject_save_without_calling_delivery(actions: OrderActions) -> None:
    assert actions.cancel(1, 7).status is OrderStatus.CANCELLED
    rejected = actions.reject(2, "R01", "  Sold out  ")
    assert rejected.status is OrderStatus.REJECTED
    assert rejected.reason == "Sold out"
    assert actions.orders.saves == [
        (1, OrderStatus.PLACED, OrderStatus.CANCELLED),
        (2, OrderStatus.PLACED, OrderStatus.REJECTED),
    ]
    assert actions.delivery.calls == []


def test_wrong_customer_or_restaurant_cannot_access_order(
    actions: OrderActions,
) -> None:
    with pytest.raises(NotFound):
        actions.cancel(1, 8)
    with pytest.raises(NotFound):
        actions.restaurant_orders("R01", "R02")
    with pytest.raises(NotFound):
        actions.accept(1, "R02", 20)
    with pytest.raises(NotFound):
        actions.reject(1, "R02", "Busy")
    with pytest.raises(NotFound):
        actions.ready(1, "R02")
    assert actions.orders.saves == []
    assert actions.delivery.calls == []


def test_refused_changes_do_not_reach_save_or_dispatch(actions: OrderActions) -> None:
    with pytest.raises(ValueError):
        actions.accept(1, "R01", 91)
    with pytest.raises(ValueError):
        actions.reject(1, "R01", " ")
    with pytest.raises(Conflict):
        actions.picked_up(1)
    with pytest.raises(Conflict):
        actions.delivered(1)
    assert actions.orders.saves == []
    assert actions.delivery.calls == []


def test_timeout_allows_retry_with_the_same_number(actions: OrderActions) -> None:
    actions.delivery.courier_id = "C01"
    actions.delivery.down = True
    with pytest.raises(GatewayUnavailable):
        actions.accept(1, "R01", 20)
    assert actions.orders.saves == []
    assert actions.job(1).status is OrderStatus.PLACED
    assert actions.job(1).prep_minutes is None
    assert actions.job(1).accepted_at is None

    actions.delivery.down = False
    assert actions.accept(1, "R01", 20).courier_id == "C01"
    assert actions.delivery.calls == [("assign", 1), ("assign", 1)]


def test_cancellation_wins_during_dispatch(actions: OrderActions) -> None:
    class CancelDuringDispatch(FakeDeliveryGateway):
        def assign(self, order_id: int, restaurant_district: str) -> str | None:
            courier = super().assign(order_id, restaurant_district)
            actions.cancel(order_id, 7)
            return courier

    actions.delivery = CancelDuringDispatch(courier_id="C01")
    with pytest.raises(OrderStatusConflict) as error:
        actions.accept(1, "R01", 20)

    assert isinstance(error.value, Conflict)
    assert error.value.order_id == 1
    assert error.value.expected_status is OrderStatus.PLACED
    assert actions.job(1).status is OrderStatus.CANCELLED
    assert actions.job(1).accepted_at is actions.job(1).prep_minutes is None


def test_history_is_sorted_and_looks_up_even_completed_jobs(
    actions: OrderActions,
) -> None:
    actions.cancel(1, 7)
    actions.reject(2, "R01", "Busy")
    actions.accept(3, "R01", 15)
    actions.ready(3, "R01")
    actions.picked_up(3)
    actions.delivered(3)
    actions.delivery.assignments[3] = "C06"

    history = actions.history(7)

    assert [(v.order.order_id, v.courier_id) for v in history] == [
        (1, None),
        (2, None),
        (3, "C06"),
    ]
    assert actions.delivery.calls == [("assign", 3), ("courier_for", 3)]


def test_missing_customer_is_not_empty_history(actions: OrderActions) -> None:
    with pytest.raises(NotFound):
        actions.history(99)


@pytest.mark.parametrize("status", [None, OrderStatus.PLACED])
def test_owner_sees_orders_by_increasing_number(
    actions: OrderActions, status: OrderStatus | None
) -> None:
    views = actions.restaurant_orders("R01", "R01", status)
    assert [view.order.order_id for view in views] == [1, 2, 3]


def test_owner_filters_before_courier_lookup(actions: OrderActions) -> None:
    actions.reject(1, "R01", "Busy")
    actions.accept(2, "R01", 15)
    actions.delivery.down = True

    placed = actions.restaurant_orders("R01", "R01", OrderStatus.PLACED)
    assert [v.order.order_id for v in placed] == [3]
    rejected = actions.restaurant_orders("R01", "R01", OrderStatus.REJECTED)
    assert [v.order.order_id for v in rejected] == [1]
    assert actions.delivery.calls == [("assign", 2)]

    with pytest.raises(GatewayUnavailable):
        actions.restaurant_orders("R01", "R01")
    actions.delivery.down = False
    actions.delivery.assignments[2] = "C06"
    open_orders = actions.restaurant_orders("R01", "R01")
    assert [(v.order.order_id, v.courier_id) for v in open_orders] == [
        (2, "C06"),
        (3, None),
    ]
