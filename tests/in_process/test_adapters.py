"""Check the Delivery gateway contract independently of the full demo."""

from unittest.mock import Mock

import pytest

from foodflow_delivery.domain import errors as delivery_errors
from foodflow_ordering.domain.errors import Conflict, GatewayUnavailable, NotFound

from .adapters import InProcessDelivery


def test_unknown_order_is_distinct_from_a_waiting_order() -> None:
    desk = Mock(spec_set=["assign", "assignment_for"])
    waiting = Mock(courier_id=None)
    desk.assign.return_value = waiting
    desk.assignment_for.side_effect = [
        waiting,
        delivery_errors.NotFound("Order not found."),
    ]
    gateway = InProcessDelivery(lambda: desk)

    assert gateway.assign(1001, "Kadıköy") is None
    assert gateway.courier_for(1001) is None
    with pytest.raises(NotFound) as error:
        gateway.courier_for(1002)
    assert error.value.what == "Order"


def test_invalid_assignment_is_a_validation_error_in_ordering() -> None:
    desk = Mock(spec_set=["assign"])
    desk.assign.side_effect = delivery_errors.InvalidRequest("Unknown district.")
    gateway = InProcessDelivery(lambda: desk)

    with pytest.raises(ValueError, match="Unknown district"):
        gateway.assign(1001, "Unknown")


def test_invalid_assignment_lookup_is_a_validation_error_in_ordering() -> None:
    desk = Mock(spec_set=["assignment_for"])
    desk.assignment_for.side_effect = delivery_errors.InvalidRequest("Invalid order ID.")
    gateway = InProcessDelivery(lambda: desk)

    with pytest.raises(ValueError, match="Invalid order ID"):
        gateway.courier_for(0)


def test_delivery_conflicts_and_outages_use_ordering_errors() -> None:
    desk = Mock(spec_set=["assign"])
    desk.assign.side_effect = [
        delivery_errors.Conflict("Assignment changed."),
        delivery_errors.GatewayUnavailable("Delivery"),
    ]
    gateway = InProcessDelivery(lambda: desk)

    with pytest.raises(Conflict, match="Assignment changed"):
        gateway.assign(1001, "Kadıköy")
    with pytest.raises(GatewayUnavailable) as error:
        gateway.assign(1001, "Kadıköy")
    assert error.value.service == "Delivery"
