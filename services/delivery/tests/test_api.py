import json
import logging
import os
import sqlite3
import subprocess
import sys
from collections.abc import Iterator
from contextlib import closing
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

import foodflow_delivery
from foodflow_delivery.api.routes import create_app
from foodflow_delivery.dal.courier_repository import SqliteCourierRepository
from foodflow_delivery.dal.district_repository import SqliteDistrictRepository
from foodflow_delivery.dal.unit_of_work import SqliteUnitOfWork
from foodflow_delivery.domain.clock import Clock
from foodflow_delivery.domain.delivery_desk import DeliveryDesk
from foodflow_delivery.domain.dispatcher import Dispatcher
from foodflow_delivery.domain.order_info import OrderInfo, OrderStatus

from .fakes import FakeOrderingGateway

PACKAGE = Path(foodflow_delivery.__file__).parent
ROOT = Path(__file__).parents[3]
NOW = "2026-11-20T21:30:00"
ORDER = 1001


def order(status: OrderStatus = OrderStatus.READY) -> OrderInfo:
    return OrderInfo("R01", "Kebapçı Mehmet", "Kadıköy", "Üsküdar", "Moda 1", status)


@pytest.fixture
def ordering() -> FakeOrderingGateway:
    return FakeOrderingGateway({ORDER: order()})


@pytest.fixture
def client(
    tmp_path: Path, fixed_clock: Clock, ordering: FakeOrderingGateway
) -> Iterator[TestClient]:
    database = tmp_path / "delivery.db"
    SqliteUnitOfWork(database).create_schema()
    with closing(sqlite3.connect(database)) as db, db:
        SqliteCourierRepository(db).seed(PACKAGE / "data" / "couriers.json")
        repository = SqliteDistrictRepository(db)
        repository.seed(PACKAGE / "data" / "districts.json")
        districts = repository.load_map()
    desk = DeliveryDesk(
        lambda: SqliteUnitOfWork(database),
        ordering,
        Dispatcher(districts),
        districts,
        fixed_clock,
    )
    app = create_app(desk, logging.getLogger("test_delivery"))
    with TestClient(app, raise_server_exceptions=False) as client:
        yield client


def assign(client: TestClient, order_id: int = ORDER) -> dict:
    response = client.post(
        "/assignments", json={"orderId": order_id, "restaurantDistrict": "Kadıköy"}
    )
    assert response.status_code == 200
    return response.json()


def with_job(client: TestClient) -> None:
    assert client.post("/couriers/C01/online").status_code == 200
    assert assign(client)["courierId"] == "C01"


def refusal(response) -> tuple[int, str]:
    assert list(response.json()) == ["detail"]
    return response.status_code, response.json()["detail"]


def test_logs_in_without_returning_the_pin(client: TestClient) -> None:
    response = client.post("/couriers/login", json={"courierId": "C01", "pin": "3217"})
    assert response.status_code == 200
    assert response.json() == {
        "courierId": "C01",
        "name": "Ahmet Kaya",
        "online": False,
        "district": "Kadıköy",
        "currentOrderId": None,
    }


@pytest.mark.parametrize(
    ("courier_id", "pin", "expected"),
    [
        ("C01", "0000", (400, "Wrong PIN.")),
        ("X1", "3217", (400, "Invalid courier ID: X1.")),
        ("C99", "3217", (404, "Courier C99 is unknown.")),
    ],
)
def test_refuses_a_login(
    client: TestClient, courier_id: str, pin: str, expected: tuple[int, str]
) -> None:
    body = {"courierId": courier_id, "pin": pin}
    assert refusal(client.post("/couriers/login", json=body)) == expected


@pytest.mark.parametrize(
    ("url", "body", "detail"),
    [
        ("/couriers/login", {"courierId": "C01"}, "pin is required."),
        ("/couriers/login", None, "The request body must be a JSON object."),
        ("/couriers/login", [], "The request body must be a JSON object."),
        ("/assignments", {"orderId": 1}, "restaurantDistrict is required."),
        (
            "/assignments",
            {"orderId": "1", "restaurantDistrict": "Kadıköy"},
            "orderId: Input should be a valid integer.",
        ),
        (
            "/assignments",
            {"orderId": 0, "restaurantDistrict": "Kadıköy"},
            "The order number must be positive.",
        ),
        (
            "/assignments",
            {"orderId": 2**63, "restaurantDistrict": "Kadıköy"},
            f"orderId: Input should be less than or equal to {2**63 - 1}.",
        ),
        (
            "/assignments",
            {"orderId": 1, "restaurantDistrict": "Ankara"},
            "Unknown district: Ankara.",
        ),
    ],
)
def test_answers_400_for_a_bad_body(
    client: TestClient, url: str, body: object, detail: str
) -> None:
    assert refusal(client.post(url, json=body)) == (400, detail)


@pytest.mark.parametrize(
    "body",
    [
        b"{",
        b'{"courierId": "\\ud800", "pin": "1"}',
    ],
)
def test_answers_400_for_unreadable_text(client: TestClient, body: bytes) -> None:
    response = client.post(
        "/couriers/login", content=body, headers={"Content-Type": "application/json"}
    )
    assert response.status_code == 400


@pytest.mark.parametrize("order_id", ["abc", "0", "-1", str(2**63)])
def test_answers_400_for_a_bad_order_number(client: TestClient, order_id: str) -> None:
    assert client.get(f"/assignments/{order_id}").status_code == 400
    assert client.post(f"/couriers/C01/pickup/{order_id}").status_code == 400
    assert client.post(f"/couriers/C01/deliver/{order_id}").status_code == 400


def test_goes_online_and_offline(client: TestClient) -> None:
    assert client.post("/couriers/C01/online").json()["online"] is True
    assert refusal(client.post("/couriers/C01/online"))[0] == 409
    assert client.post("/couriers/C01/offline").json()["online"] is False
    assert refusal(client.post("/couriers/C01/offline"))[0] == 409


@pytest.mark.parametrize(
    ("method", "path"),
    [("POST", "online"), ("POST", "offline"), ("GET", "job")],
)
def test_checks_the_courier_in_the_path(
    client: TestClient, method: str, path: str
) -> None:
    assert refusal(client.request(method, f"/couriers/X/{path}"))[0] == 400
    assert refusal(client.request(method, f"/couriers/C99/{path}"))[0] == 404


def test_queues_an_order_and_hands_it_over(client: TestClient) -> None:
    waiting = {"orderId": ORDER, "courierId": None}
    assert assign(client) == waiting
    assert client.get(f"/assignments/{ORDER}").json() == waiting
    assert client.post("/couriers/C01/online").json()["currentOrderId"] == ORDER
    assert client.get(f"/assignments/{ORDER}").json()["courierId"] == "C01"
    assert refusal(client.get("/assignments/9"))[0] == 404


def test_shows_no_job_without_calling_ordering(
    client: TestClient, ordering: FakeOrderingGateway
) -> None:
    ordering.down = True
    assert client.get("/couriers/C01/job").json() == {"job": None}
    assert ordering.calls == []


def test_shows_the_current_job(client: TestClient) -> None:
    with_job(client)
    assert client.get("/couriers/C01/job").json() == {
        "job": {
            "orderId": ORDER,
            "courierId": "C01",
            "restaurantDistrict": "Kadıköy",
            "status": "ASSIGNED",
            "assignedAt": NOW,
            "pickedUpAt": None,
            "deliveredAt": None,
            "order": {
                "restaurant": {
                    "restaurantId": "R01",
                    "name": "Kebapçı Mehmet",
                    "district": "Kadıköy",
                },
                "deliveryAddress": {"district": "Üsküdar", "street": "Moda 1"},
                "orderStatus": "READY",
            },
        }
    }


def test_picks_up_and_delivers_with_replays(
    client: TestClient, ordering: FakeOrderingGateway
) -> None:
    with_job(client)
    for action, status in (("pickup", "PICKED_UP"), ("deliver", "DELIVERED")):
        url = f"/couriers/C01/{action}/{ORDER}"
        first = client.post(url)
        calls = len(ordering.calls)
        again = client.post(url)
        assert (first.status_code, first.json()["status"]) == (200, status)
        assert (again.status_code, again.json()) == (200, first.json())
        assert len(ordering.calls) == calls
    courier = client.post("/couriers/C01/offline").json()
    assert (courier["district"], courier["currentOrderId"]) == ("Üsküdar", None)


def test_answers_503_and_changes_nothing_while_ordering_is_down(
    client: TestClient, ordering: FakeOrderingGateway
) -> None:
    with_job(client)
    ordering.down = True
    expected = (503, "Ordering is unavailable. Try again in a moment.")
    assert refusal(client.get("/couriers/C01/job")) == expected
    assert refusal(client.post(f"/couriers/C01/pickup/{ORDER}")) == expected
    ordering.down = False
    assert client.get("/couriers/C01/job").json()["job"]["status"] == "ASSIGNED"


def test_answers_409_when_ordering_refuses(
    client: TestClient, ordering: FakeOrderingGateway
) -> None:
    ordering.orders[ORDER] = order(OrderStatus.ACCEPTED)
    with_job(client)
    assert refusal(client.post(f"/couriers/C01/pickup/{ORDER}")) == (
        409,
        "Order is not READY.",
    )
    assert refusal(client.post(f"/couriers/C02/pickup/{ORDER}")) == (
        409,
        f"Order #{ORDER} is assigned to C01.",
    )


def test_removes_a_cancelled_job(
    client: TestClient, ordering: FakeOrderingGateway
) -> None:
    ordering.orders[ORDER] = order(OrderStatus.CANCELLED)
    with_job(client)
    assert refusal(client.post(f"/couriers/C01/pickup/{ORDER}")) == (
        409,
        f"Order #{ORDER} was cancelled. Its job was removed.",
    )
    assert client.get("/couriers/C01/job").json() == {"job": None}


def test_logs_requests_and_refusals_without_pins(
    client: TestClient, caplog: pytest.LogCaptureFixture
) -> None:
    with caplog.at_level(logging.INFO, "test_delivery"):
        client.post("/couriers/login", json={"courierId": "C01", "pin": "3217"})
        client.post("/couriers/login", json={"courierId": "C01", "pin": "9999"})
        client.post("/couriers/login", json={"courierId": "a\nb", "pin": "9999"})
        client.get("/nowhere")
    messages = [r.getMessage() for r in caplog.records if r.name == "test_delivery"]
    assert messages == [
        "POST /couriers/login 200",
        "POST /couriers/login 400 Wrong PIN.",
        "POST /couriers/login 400 Invalid courier ID: a\\nb.",
        "GET /nowhere 404 Not Found",
    ]


def test_openapi_export_is_current(client: TestClient) -> None:
    exported = json.loads(
        (ROOT / "docs" / "api" / "delivery.openapi.json").read_text(encoding="utf-8")
    )
    assert client.get("/openapi.json").json() == exported


def test_starts_from_main_and_writes_the_log_file(tmp_path: Path) -> None:
    (tmp_path / "pyproject.toml").touch()
    script = (
        "from fastapi.testclient import TestClient\n"
        "from foodflow_delivery.main import app\n"
        "assert TestClient(app).post('/couriers/C01/online').status_code == 200\n"
    )
    subprocess.run(
        [sys.executable, "-c", script],
        cwd=tmp_path,
        env={**os.environ, "PYTHONPATH": str(PACKAGE.parent)},
        check=True,
    )
    assert (tmp_path / "data" / "state" / "delivery.db").is_file()
    log = (tmp_path / "logs" / "delivery.log").read_text(encoding="utf-8")
    assert "POST /couriers/C01/online 200" in log
