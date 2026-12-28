import socket
from collections.abc import Callable
from time import monotonic

import httpx
import pytest

from foodflow_delivery.dal.clients import HttpOrderingClient
from foodflow_delivery.domain.errors import GatewayRefused, GatewayUnavailable
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus


class FakeService:
    """Answer every request with one reply and keep the requests."""

    def __init__(self, status: int = 200, **reply: object) -> None:
        self.reply = httpx.Response(status, **reply)
        self.requests: list[httpx.Request] = []

    def client(self) -> httpx.Client:
        return httpx.Client(base_url="http://service", transport=httpx.MockTransport(self._answer))

    def _answer(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        return self.reply


def calls(ordering: HttpOrderingClient) -> list[Callable[[int], object]]:
    return [ordering.mark_picked_up, ordering.mark_delivered, ordering.job_details]


def assert_unavailable(ordering: HttpOrderingClient) -> None:
    for call in calls(ordering):
        with pytest.raises(GatewayUnavailable) as error:
            call(1001)
        assert error.value.service == "Ordering"


def test_pick_up_and_delivery_change_the_order_in_ordering() -> None:
    body = {"orderId": 1001, "status": "DELIVERED", "deliveryDistrict": "Üsküdar"}
    service = FakeService(json=body)
    ordering = HttpOrderingClient(service.client())

    ordering.mark_picked_up(1001)
    assert ordering.mark_delivered(1001) == "Üsküdar"
    assert [(request.method, request.url.path) for request in service.requests] == [
        ("POST", "/orders/1001/picked-up"),
        ("POST", "/orders/1001/delivered"),
    ]


def test_job_details_come_from_ordering() -> None:
    body = {
        "orderId": 1001,
        "status": "READY",
        "restaurant": {"restaurantId": "R01", "name": "Kebapçı Mehmet", "district": "Kadıköy"},
        "deliveryAddress": {"district": "Üsküdar", "street": "Moda"},
    }
    service = FakeService(json=body)

    assert HttpOrderingClient(service.client()).job_details(1001) == OrderInfo(
        "R01", "Kebapçı Mehmet", "Kadıköy", "Üsküdar", "Moda", OrderStatus.READY
    )
    assert (service.requests[0].method, service.requests[0].url.path) == ("GET", "/orders/1001/job")


@pytest.mark.parametrize("status", [404, 409])
def test_a_refusal_keeps_the_status_and_message(status: int) -> None:
    service = FakeService(status, json={"detail": "Refused by Ordering."})

    for call in calls(HttpOrderingClient(service.client())):
        with pytest.raises(GatewayRefused, match="Refused by Ordering.") as error:
            call(1001)
        assert (error.value.service, error.value.status_code) == ("Ordering", status)


@pytest.mark.parametrize(
    "service", [FakeService(500, text="Internal Server Error"), FakeService(200, text="<html>")]
)
def test_an_unusable_reply_means_ordering_is_unavailable(service: FakeService) -> None:
    assert_unavailable(HttpOrderingClient(service.client()))


def test_a_dead_port_is_unavailable_fast(monkeypatch: pytest.MonkeyPatch) -> None:
    with socket.create_server(("127.0.0.1", 0)) as server:
        port = server.getsockname()[1]
    monkeypatch.setenv("ORDERING_URL", f"http://127.0.0.1:{port}")
    started = monotonic()

    assert_unavailable(HttpOrderingClient())
    assert monotonic() - started < 2


def test_a_service_that_does_not_answer_times_out(monkeypatch: pytest.MonkeyPatch) -> None:
    with socket.create_server(("127.0.0.1", 0)) as server:
        monkeypatch.setenv("ORDERING_URL", f"http://127.0.0.1:{server.getsockname()[1]}")

        assert_unavailable(HttpOrderingClient(timeout=httpx.Timeout(0.05)))


def test_every_call_has_a_two_second_timeout() -> None:
    service = FakeService(500)

    assert_unavailable(HttpOrderingClient(service.client()))
    for request in service.requests:
        assert set(request.extensions["timeout"].values()) == {2.0}


def test_default_address(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("ORDERING_URL", raising=False)

    assert HttpOrderingClient()._client.base_url == "http://localhost:8002"
