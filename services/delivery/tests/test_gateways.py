import pytest

from foodflow_delivery.domain.errors import Conflict, GatewayRefused, GatewayUnavailable
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus

from .fakes import FakeOrderingGateway


def order(status: OrderStatus) -> OrderInfo:
    return OrderInfo("R01", "Kebapçı Mehmet", "Kadıköy", "Üsküdar", "Moda", status)


@pytest.mark.parametrize("status", OrderStatus)
def test_only_cancelled_and_rejected_orders_are_stale(status: OrderStatus) -> None:
    stale = {OrderStatus.CANCELLED, OrderStatus.REJECTED}
    assert order(status).is_stale == (status in stale)


def test_fake_ordering_moves_an_order_to_delivered() -> None:
    ordering = FakeOrderingGateway({1001: order(OrderStatus.READY)})

    ordering.mark_picked_up(1001)
    assert ordering.job_details(1001).order_status is OrderStatus.PICKED_UP
    assert ordering.mark_delivered(1001) == "Üsküdar"
    assert ordering.job_details(1001).order_status is OrderStatus.DELIVERED


def test_fake_ordering_refuses_replays_and_unknown_orders() -> None:
    ordering = FakeOrderingGateway({1001: order(OrderStatus.PICKED_UP)})

    with pytest.raises(GatewayRefused) as replay:
        ordering.mark_picked_up(1001)
    assert replay.value.status_code == 409
    assert isinstance(replay.value, Conflict)
    with pytest.raises(GatewayRefused) as unknown:
        ordering.job_details(1002)
    assert unknown.value.status_code == 404


def test_fake_ordering_can_be_down() -> None:
    ready = order(OrderStatus.READY)
    ordering = FakeOrderingGateway({1001: ready}, down=True)

    for call in (ordering.mark_picked_up, ordering.mark_delivered, ordering.job_details):
        with pytest.raises(GatewayUnavailable) as error:
            call(1001)
        assert error.value.service == "Ordering"
    assert ordering.orders == {1001: ready}
