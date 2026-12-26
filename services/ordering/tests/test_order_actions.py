from decimal import Decimal
from types import SimpleNamespace
from unittest.mock import Mock, call

import pytest

from foodflow_ordering.domain.clock import Clock
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money
from foodflow_ordering.domain.order import Order, OrderLine
from foodflow_ordering.domain.order_actions import OrderActions
from foodflow_ordering.domain.order_status import OrderStatus, OrderStatusConflict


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
    def placed(number: int, customer: int = 7, restaurant: str = "R01") -> Order:
        return Order(
            order_id=number,
            customer_id=customer,
            restaurant=SimpleNamespace(restaurant_id=restaurant, district="Kadıköy"),
            delivery_address=SimpleNamespace(district="Üsküdar", street="Sahil"),
            lines=[OrderLine("A", "Kebap", Money(Decimal("175.00")), 1)],
            delivery_fee=Money(Decimal("57.00")),
            placed_at=fixed_clock.now(),
        )

    orders = FakeOrders(placed(3), placed(2), placed(1), placed(4, 8, "R02"))
    return OrderActions(
        Mock(), orders, Mock(spec=["assign", "courier_for"]), fixed_clock
    )


@pytest.mark.parametrize("minutes, courier", [(5, "C01"), (90, None)])
def test_accept_dispatches_before_save_then_allows_ready(
    actions: OrderActions, minutes: int, courier: str | None
) -> None:
    def assign(order_id: int, district: str) -> str | None:
        assert actions.orders.saves == []
        assert actions.job(order_id).status is OrderStatus.PLACED
        return courier

    actions.delivery.assign.side_effect = assign
    view = actions.accept(1, "R01", minutes)

    actions.delivery.assign.assert_called_once_with(1, "Kadıköy")
    assert view.courier_id == courier
    assert view.order.status is OrderStatus.ACCEPTED
    assert view.order.prep_minutes == minutes
    assert view.order.accepted_at == actions.clock.now()
    assert actions.ready(1, "R01").status is OrderStatus.READY
    assert actions.orders.saves == [
        (1, OrderStatus.PLACED, OrderStatus.ACCEPTED),
        (1, OrderStatus.ACCEPTED, OrderStatus.READY),
    ]
    actions.delivery.courier_for.assert_not_called()


def test_delivery_callbacks_use_local_data_only(actions: OrderActions) -> None:
    actions.delivery.assign.return_value = "C01"
    actions.accept(1, "R01", 20)
    actions.ready(1, "R01")
    actions.delivery.reset_mock()

    assert actions.job(1).status is OrderStatus.READY
    assert actions.picked_up(1).status is OrderStatus.PICKED_UP
    completed = actions.delivered(1)
    assert completed.status is OrderStatus.DELIVERED
    assert completed.delivery_address.district == "Üsküdar"
    assert actions.orders.saves[-2:] == [
        (1, OrderStatus.READY, OrderStatus.PICKED_UP),
        (1, OrderStatus.PICKED_UP, OrderStatus.DELIVERED),
    ]
    assert actions.delivery.mock_calls == []


def test_cancel_and_reject_save_without_calling_delivery(actions: OrderActions) -> None:
    assert actions.cancel(1, 7).status is OrderStatus.CANCELLED
    rejected = actions.reject(2, "R01", "  Sold out  ")
    assert rejected.status is OrderStatus.REJECTED
    assert rejected.reason == "Sold out"
    assert actions.orders.saves == [
        (1, OrderStatus.PLACED, OrderStatus.CANCELLED),
        (2, OrderStatus.PLACED, OrderStatus.REJECTED),
    ]
    assert actions.delivery.mock_calls == []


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
    assert actions.delivery.mock_calls == []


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
    assert actions.delivery.mock_calls == []


def test_timeout_allows_retry_with_the_same_number(actions: OrderActions) -> None:
    actions.delivery.assign.side_effect = [GatewayUnavailable("Delivery"), "C01"]
    with pytest.raises(GatewayUnavailable):
        actions.accept(1, "R01", 20)
    assert actions.orders.saves == []
    assert actions.job(1).status is OrderStatus.PLACED
    assert actions.job(1).prep_minutes is None
    assert actions.job(1).accepted_at is None

    assert actions.accept(1, "R01", 20).courier_id == "C01"
    assert actions.delivery.assign.call_args_list == [call(1, "Kadıköy")] * 2


def test_cancellation_wins_during_dispatch(actions: OrderActions) -> None:
    def assign(order_id: int, district: str) -> str:
        actions.cancel(order_id, 7)
        return "C01"

    actions.delivery.assign.side_effect = assign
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
    actions.delivery.assign.return_value = None
    actions.accept(3, "R01", 15)
    actions.ready(3, "R01")
    actions.picked_up(3)
    actions.delivered(3)
    actions.delivery.courier_for.return_value = "C06"

    history = actions.history(7)

    actions.customers.get.assert_called_once_with(7)
    assert [(v.order.order_id, v.courier_id) for v in history] == [
        (1, None),
        (2, None),
        (3, "C06"),
    ]
    actions.delivery.courier_for.assert_called_once_with(3)


def test_missing_customer_is_not_empty_history(actions: OrderActions) -> None:
    actions.customers.get.side_effect = NotFound("Customer")
    with pytest.raises(NotFound):
        actions.history(99)


def test_owner_filters_before_courier_lookup(actions: OrderActions) -> None:
    actions.reject(1, "R01", "Busy")
    actions.delivery.assign.return_value = None
    actions.accept(2, "R01", 15)
    actions.delivery.courier_for.side_effect = GatewayUnavailable("Delivery")

    placed = actions.restaurant_orders("R01", "R01", OrderStatus.PLACED)
    assert [v.order.order_id for v in placed] == [3]
    rejected = actions.restaurant_orders("R01", "R01", OrderStatus.REJECTED)
    assert [v.order.order_id for v in rejected] == [1]
    actions.delivery.courier_for.assert_not_called()

    with pytest.raises(GatewayUnavailable):
        actions.restaurant_orders("R01", "R01")
    actions.delivery.courier_for.side_effect = None
    actions.delivery.courier_for.return_value = "C06"
    open_orders = actions.restaurant_orders("R01", "R01")
    assert {v.order.order_id: v.courier_id for v in open_orders} == {2: "C06", 3: None}
