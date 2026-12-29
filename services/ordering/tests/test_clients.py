import json
import socket
from collections.abc import Callable
from datetime import datetime
from decimal import Decimal
from time import monotonic

import httpx
import pytest

from foodflow_ordering.dal.clients import HttpCatalogClient, HttpDeliveryClient
from foodflow_ordering.domain.catalog_types import Item, Listing, Menu, RestaurantRef
from foodflow_ordering.domain.errors import GatewayUnavailable, NotFound
from foodflow_ordering.domain.money import Money

AT = datetime(2026, 11, 20, 21, 30)
LISTING_JSON = {
    "restaurantId": "R01",
    "name": "Kebapçı Mehmet",
    "district": "Kadıköy",
    "cuisine": "Kebap",
    "open": True,
    "minimumBasket": "150.00",
}
AYRAN_JSON = {
    "itemId": "R01-04",
    "name": "Ayran",
    "category": "Drinks",
    "price": "25.00",
    "available": False,
}
LISTING = Listing(
    RestaurantRef("R01", "Kebapçı Mehmet", "Kadıköy"), "Kebap", True, Money(Decimal("150.00"))
)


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


def catalog_calls(catalog: HttpCatalogClient) -> list[Callable[[], object]]:
    return [
        lambda: catalog.restaurants(None, None),
        lambda: catalog.menu("R01"),
        lambda: catalog.is_open("R01", AT),
    ]


def delivery_calls(delivery: HttpDeliveryClient) -> list[Callable[[], object]]:
    return [lambda: delivery.assign(1001, "Kadıköy"), lambda: delivery.courier_for(1001)]


def assert_unavailable(calls: list[Callable[[], object]], service: str) -> None:
    for call in calls:
        with pytest.raises(GatewayUnavailable) as error:
            call()
        assert error.value.service == service


def test_catalog_lists_restaurants_with_both_filters() -> None:
    service = FakeService(json=[LISTING_JSON])

    assert HttpCatalogClient(service.client()).restaurants("Kebap", "Kadıköy") == [LISTING]
    (request,) = service.requests
    assert (request.method, request.url.path) == ("GET", "/restaurants")
    assert dict(request.url.params) == {"cuisine": "Kebap", "district": "Kadıköy"}


def test_catalog_menu_keeps_categories_and_exact_prices() -> None:
    body = {"restaurant": LISTING_JSON, "categories": {"Drinks": [AYRAN_JSON]}}
    service = FakeService(json=body)

    ayran = Item("R01-04", "Ayran", Money(Decimal("25.00")), False)
    assert HttpCatalogClient(service.client()).menu("R01") == Menu(LISTING, {"Drinks": [ayran]})
    assert service.requests[0].url.path == "/restaurants/R01/menu"


@pytest.mark.parametrize("is_open", [True, False])
def test_catalog_opening_check_sends_the_given_time(is_open: bool) -> None:
    service = FakeService(json={"restaurantId": "R01", "at": AT.isoformat(), "open": is_open})

    assert HttpCatalogClient(service.client()).is_open("R01", AT) is is_open
    assert service.requests[0].url.path == "/restaurants/R01/open"
    assert service.requests[0].url.params["at"] == "2026-11-20T21:30:00"


def test_a_restaurant_id_cannot_change_the_path() -> None:
    service = FakeService(404, json={"detail": "Restaurant not found."})

    with pytest.raises(NotFound):
        HttpCatalogClient(service.client()).menu("R01/open?at=")
    assert service.requests[0].url.raw_path == b"/restaurants/R01%2Fopen%3Fat%3D/menu"


def test_catalog_unknown_restaurant_is_not_found() -> None:
    catalog = HttpCatalogClient(FakeService(404, json={"detail": "Restaurant not found."}).client())

    for call in (lambda: catalog.menu("R99"), lambda: catalog.is_open("R99", AT)):
        with pytest.raises(NotFound, match="Restaurant not found."):
            call()


@pytest.mark.parametrize("courier_id", ["C01", None])
def test_delivery_returns_the_courier_or_none_for_a_waiting_order(courier_id: str | None) -> None:
    service = FakeService(json={"orderId": 1001, "courierId": courier_id})
    delivery = HttpDeliveryClient(service.client())

    assert delivery.assign(1001, "Kadıköy") == courier_id
    assert delivery.courier_for(1001) == courier_id
    assign, lookup = service.requests
    assert (assign.method, assign.url.path) == ("POST", "/assignments")
    assert json.loads(assign.content) == {"orderId": 1001, "restaurantDistrict": "Kadıköy"}
    assert (lookup.method, lookup.url.path) == ("GET", "/assignments/1001")


def test_assign_is_repeated_once_when_the_first_reply_is_lost() -> None:
    requests: list[httpx.Request] = []

    def answer(request: httpx.Request) -> httpx.Response:
        requests.append(request)
        if len(requests) == 1:
            raise httpx.ReadTimeout("lost", request=request)
        return httpx.Response(200, json={"orderId": 1001, "courierId": "C01"})

    client = httpx.Client(base_url="http://service", transport=httpx.MockTransport(answer))

    assert HttpDeliveryClient(client).assign(1001, "Kadıköy") == "C01"
    first, second = requests
    assert (second.method, second.url, second.content) == (first.method, first.url, first.content)


def test_assign_gives_up_after_the_second_failure() -> None:
    service = FakeService(503)

    with pytest.raises(GatewayUnavailable):
        HttpDeliveryClient(service.client()).assign(1001, "Kadıköy")
    assert len(service.requests) == 2


@pytest.mark.parametrize(("status", "error"), [(400, ValueError), (404, NotFound)])
def test_a_refused_assignment_is_not_repeated(status: int, error: type[Exception]) -> None:
    service = FakeService(status, json={"detail": "Refused."})

    with pytest.raises(error):
        HttpDeliveryClient(service.client()).assign(1001, "Kadıköy")
    assert len(service.requests) == 1


def test_delivery_unknown_order_is_not_found() -> None:
    service = FakeService(404, json={"detail": "Order #1002 is unknown."})

    with pytest.raises(NotFound, match="Order not found."):
        HttpDeliveryClient(service.client()).courier_for(1002)


def test_invalid_input_keeps_the_message_of_the_other_service() -> None:
    service = FakeService(400, json={"detail": "Unknown district: Ankara."})

    with pytest.raises(ValueError, match="Unknown district: Ankara."):
        HttpDeliveryClient(service.client()).assign(1001, "Ankara")


@pytest.mark.parametrize(
    "service", [FakeService(500, text="Internal Server Error"), FakeService(200, text="<html>")]
)
def test_an_unusable_reply_means_the_service_is_unavailable(service: FakeService) -> None:
    assert_unavailable(catalog_calls(HttpCatalogClient(service.client())), "Catalog")
    assert_unavailable(delivery_calls(HttpDeliveryClient(service.client())), "Delivery")


def test_a_dead_port_is_unavailable_fast(monkeypatch: pytest.MonkeyPatch) -> None:
    with socket.create_server(("127.0.0.1", 0)) as server:
        url = f"http://127.0.0.1:{server.getsockname()[1]}"
    monkeypatch.setenv("CATALOG_URL", url)
    monkeypatch.setenv("DELIVERY_URL", url)
    started = monotonic()

    assert_unavailable(catalog_calls(HttpCatalogClient()), "Catalog")
    assert_unavailable(delivery_calls(HttpDeliveryClient()), "Delivery")
    assert monotonic() - started < 2


def test_a_service_that_does_not_answer_times_out(monkeypatch: pytest.MonkeyPatch) -> None:
    timeout = httpx.Timeout(0.05)
    with socket.create_server(("127.0.0.1", 0)) as server:
        url = f"http://127.0.0.1:{server.getsockname()[1]}"
        monkeypatch.setenv("CATALOG_URL", url)
        monkeypatch.setenv("DELIVERY_URL", url)

        assert_unavailable(catalog_calls(HttpCatalogClient(timeout=timeout)), "Catalog")
        assert_unavailable(delivery_calls(HttpDeliveryClient(timeout=timeout)), "Delivery")


def test_every_call_has_a_two_second_timeout() -> None:
    catalog = FakeService(500)
    delivery = FakeService(500)

    assert_unavailable(catalog_calls(HttpCatalogClient(catalog.client())), "Catalog")
    assert_unavailable(delivery_calls(HttpDeliveryClient(delivery.client())), "Delivery")
    for request in catalog.requests + delivery.requests:
        assert set(request.extensions["timeout"].values()) == {2.0}


def test_default_addresses(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("CATALOG_URL", raising=False)
    monkeypatch.delenv("DELIVERY_URL", raising=False)

    assert HttpCatalogClient()._client.base_url == "http://localhost:8001"
    assert HttpDeliveryClient()._client.base_url == "http://localhost:8003"
